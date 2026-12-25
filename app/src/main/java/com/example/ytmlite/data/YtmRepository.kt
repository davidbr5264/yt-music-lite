package com.example.ytmlite.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import com.example.ytmlite.player.AudioQuality
import com.example.ytmlite.player.CacheKeys

data class TrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)

/** A playable audio URL and a short description of the stream behind it. */
data class ResolvedAudio(val url: String, val label: String)

/** One page of search results; [next] is null when there is nothing more to load. */
data class SearchPage(val tracks: List<TrackItem>, val next: Page?)

object YtmRepository {

    private val SONG_FILTER = listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)

    suspend fun searchSongs(query: String): SearchPage = withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), SONG_FILTER, "")
        extractor.fetchPage()
        toSearchPage(extractor.initialPage)
    }

    /** Next page of the same query (the official NewPipe approach: no fetchPage needed). */
    suspend fun searchMore(query: String, page: Page): SearchPage = withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), SONG_FILTER, "")
        toSearchPage(extractor.getPage(page))
    }

    /**
     * Blocking: songs related to [trackUrl], used by autoplay. With [songsOnly], music videos
     * are left out: YouTube Music says which entries are songs; if that lookup fails, the
     * ordinary mix is filtered by title instead.
     */
    fun relatedSongs(trackUrl: String, songsOnly: Boolean): List<TrackItem> {
        val id = CacheKeys.videoId(trackUrl)
        if (songsOnly) {
            val songs = runCatching { MusicRadio.songs(id) }
                .onFailure { Log.w("YtmRepository", "YouTube Music lookup failed", it) }
                .getOrDefault(emptyList())
                .filter { isSongLength(it.durationSeconds) && CacheKeys.videoId(it.url) != id }
            if (songs.isNotEmpty()) return songs
        }
        val extractor = ServiceList.YouTube
            .getPlaylistExtractor("https://www.youtube.com/watch?v=$id&list=RD$id")
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            // Skip shorts, live streams and hour-long compilations
            .filter { isSongLength(it.duration) && CacheKeys.videoId(it.url) != id }
            .map(::toTrack)
            .filter { !songsOnly || !MusicRadio.looksLikeVideo(it.title, it.artist) }
            .distinctBy { it.url }
    }

    private fun isSongLength(seconds: Long) = seconds in 60..900

    private fun toTrack(item: StreamInfoItem) = TrackItem(
        url = item.url,
        title = item.name.orEmpty(),
        artist = item.uploaderName.orEmpty(),
        thumbnailUrl = pickThumbnail(item.thumbnails),
        durationSeconds = item.duration
    )

    private fun toSearchPage(page: org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage<InfoItem>): SearchPage {
        val tracks = page.items
            .filterIsInstance<StreamInfoItem>()
            .map(::toTrack)
            // LazyColumn keys are the URL: duplicates would crash the list
            .distinctBy { it.url }
        return SearchPage(tracks, if (page.hasNextPage()) page.nextPage else null)
    }

    /**
     * Smallest thumbnail that is still sharp enough for the list row and notification art
     * (>= 300px), otherwise the largest available. Avoids downloading 1920px images.
     */
    private fun pickThumbnail(images: List<Image>): String {
        val sorted = images.filter { it.url.isNotBlank() }.sortedBy { it.width }
        return (sorted.firstOrNull { it.width >= 300 } ?: sorted.lastOrNull())?.url.orEmpty()
    }

    /**
     * Blocking: extracts a directly playable audio URL for [quality]. Called from the
     * player's loader thread via [com.example.ytmlite.player.StreamResolver] (which caches it).
     */
    fun resolveAudio(trackUrl: String, quality: AudioQuality): ResolvedAudio {
        val extractor = ServiceList.YouTube.getStreamExtractor(trackUrl)
        extractor.fetchPage()

        val candidates = extractor.audioStreams.filter {
            it.isUrl &&
                it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                !it.content.isNullOrBlank()
        }
        if (candidates.isEmpty()) throw IOException("No playable audio stream for $trackUrl")

        // Avoid auto-dubbed / descriptive tracks: prefer the original language track
        val original = candidates
            .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
            .ifEmpty { candidates }

        val picked = quality.pick(
            original,
            kbps = ::kbpsOf,
            preferred = {
                if (quality == AudioQuality.NORMAL) it.format == MediaFormat.M4A else isOpus(it)
            }
        )!!
        return ResolvedAudio(picked.content, describe(picked))
    }

    private fun isOpus(s: AudioStream) =
        s.format == MediaFormat.WEBMA_OPUS || s.format == MediaFormat.OPUS

    /** The average bitrate, or the stream's own bitrate (bits/s) when YouTube omits the average. */
    private fun kbpsOf(s: AudioStream): Int =
        if (s.averageBitrate > 0) s.averageBitrate else s.bitrate / 1000

    /** For the player screen, e.g. "Opus 160 kbps". */
    private fun describe(s: AudioStream): String {
        val codec = when {
            isOpus(s) -> "Opus"
            s.format == MediaFormat.M4A -> "AAC"
            else -> s.format?.getName().orEmpty()
        }
        val kbps = kbpsOf(s).takeIf { it > 0 }?.let { "$it kbps" }.orEmpty()
        return "$codec $kbps".trim()
    }
}
