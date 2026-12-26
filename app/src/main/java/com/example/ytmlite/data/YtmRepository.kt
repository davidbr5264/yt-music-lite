package com.example.ytmlite.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import com.example.ytmlite.player.ArtistFilter
import com.example.ytmlite.player.AudioLabel
import com.example.ytmlite.player.BestAudio
import com.example.ytmlite.player.CacheKeys

/** One page of search results; [next] is null when there is nothing more to load. */
data class SearchPage(val tracks: List<TrackItem>, val next: Page?)

/** The stream chosen for playback and how to describe it to the user. */
class AudioChoice(val url: String, val label: String)

data class AlbumPage(val albums: List<AlbumItem>, val next: Page?)

object YtmRepository {

    private const val FIRST_PAGE_TTL_MS = 10 * 60 * 1000L

    private val SONG_FILTER = listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
    private val ALBUM_FILTER = listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS)
    private val albumPages = LruMap<String, Pair<Long, AlbumPage>>(20)
    private val albumSongs = LruMap<String, Pair<Long, List<TrackItem>>>(30)

    /** First pages stay valid for a few minutes: reopening an artist should cost no data. */
    private val firstPages = LruMap<String, Pair<Long, SearchPage>>(20)
    private val songLookups = LruMap<String, List<TrackItem>>(200)
    private val suggestionCache = LruMap<String, List<String>>(60)

    suspend fun searchSongs(query: String): SearchPage = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        firstPages[key]?.let { (time, page) ->
            if (System.currentTimeMillis() - time < FIRST_PAGE_TTL_MS) return@withContext page
        }
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), SONG_FILTER, "")
        extractor.fetchPage()
        toSearchPage(extractor.initialPage).also { firstPages[key] = System.currentTimeMillis() to it }
    }

    suspend fun searchAlbums(query: String): AlbumPage = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        albumPages[key]?.let { (time, page) ->
            if (System.currentTimeMillis() - time < FIRST_PAGE_TTL_MS) return@withContext page
        }
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), ALBUM_FILTER, "")
        extractor.fetchPage()
        toAlbumPage(extractor.initialPage).also { albumPages[key] = System.currentTimeMillis() to it }
    }

    suspend fun searchMoreAlbums(query: String, page: Page): AlbumPage = withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), ALBUM_FILTER, "")
        toAlbumPage(extractor.getPage(page))
    }

    /** The songs of an album, in album order. An album is a YouTube playlist. */
    suspend fun albumTracks(album: AlbumItem): List<TrackItem> = withContext(Dispatchers.IO) {
        albumSongs[album.url]?.let { (time, tracks) ->
            if (System.currentTimeMillis() - time < FIRST_PAGE_TTL_MS) return@withContext tracks
        }
        val extractor = ServiceList.YouTube.getPlaylistExtractor(album.url)
        extractor.fetchPage()
        var page = extractor.initialPage
        val items = ArrayList<StreamInfoItem>(page.items)
        var pages = 1
        while (page.hasNextPage() && pages < 4) {
            page = extractor.getPage(page.nextPage)
            items.addAll(page.items)
            pages++
        }
        items.map { item ->
            TrackItem(
                url = item.url,
                title = item.name.orEmpty(),
                artist = ArtistFilter.displayName(item.uploaderName, album.artist),
                // The cover is square and sharp; the playlist items only have video frames
                thumbnailUrl = album.thumbnailUrl.ifBlank { pickThumbnail(item.thumbnails) },
                durationSeconds = item.duration
            )
        }.distinctBy { it.url }.also { albumSongs[album.url] = System.currentTimeMillis() to it }
    }

    private fun toAlbumPage(page: org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage<InfoItem>): AlbumPage {
        val albums = page.items
            .filterIsInstance<PlaylistInfoItem>()
            .map { AlbumItem(it.url, it.name.orEmpty(), it.uploaderName.orEmpty(), pickThumbnail(it.thumbnails)) }
            .filter { it.url.isNotBlank() && it.title.isNotBlank() }
            // LazyColumn keys are the URL: duplicates would crash the list
            .distinctBy { it.url }
        return AlbumPage(albums, if (page.hasNextPage()) page.nextPage else null)
    }

    /** Search suggestions while typing. Failures just mean no suggestions. */
    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        suggestionCache[key]?.let { return@withContext it }
        try {
            ServiceList.YouTube.suggestionExtractor.suggestionList(query.trim())
                .filter { it.isNotBlank() }
                .take(8)
                .also { suggestionCache[key] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Next page of the same query (the official NewPipe approach: no fetchPage needed). */
    suspend fun searchMore(query: String, page: Page): SearchPage = withContext(Dispatchers.IO) {
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), SONG_FILTER, "")
        toSearchPage(extractor.getPage(page))
    }

    /** Blocking: first page of song results, for matching videos to songs. */
    fun findSongs(query: String): List<TrackItem> {
        val key = query.trim().lowercase()
        songLookups[key]?.let { return it } // autoplay keeps meeting the same videos
        val extractor = ServiceList.YouTube.getSearchExtractor(query.trim(), SONG_FILTER, "")
        extractor.fetchPage()
        return toSearchPage(extractor.initialPage).tracks.also { songLookups[key] = it }
    }

    /** Blocking: songs from YouTube's mix for [trackUrl], used by autoplay. */
    fun relatedSongs(trackUrl: String): List<TrackItem> {
        val id = CacheKeys.videoId(trackUrl)
        val extractor = ServiceList.YouTube
            .getPlaylistExtractor("https://www.youtube.com/watch?v=$id&list=RD$id")
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            // Skip shorts, live streams and hour-long compilations
            .filter { it.duration in 60..900 && CacheKeys.videoId(it.url) != id }
            .map(::toTrack)
            .distinctBy { it.url }
    }

    private fun codecName(format: MediaFormat?): String = when (format) {
        MediaFormat.WEBMA_OPUS, MediaFormat.OPUS -> "Opus"
        MediaFormat.M4A -> "AAC"
        MediaFormat.WEBMA -> "Vorbis"
        else -> format?.getName() ?: "Audio"
    }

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
     * Blocking: extracts the directly playable audio URL with the highest bitrate. Called from the
     * player's loader thread via [com.example.ytmlite.player.StreamResolver] (which caches it).
     */
    fun chooseAudio(trackUrl: String): AudioChoice {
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

        // Highest bitrate wins. At equal bitrate prefer Opus: it sounds better than AAC, and its
        // native 48 kHz needs no resampling on most phones (YouTube's AAC is 44.1 kHz).
        val best = BestAudio.pick(
            original,
            kbps = { it.averageBitrate },
            preferred = { it.format == MediaFormat.WEBMA_OPUS || it.format == MediaFormat.OPUS }
        )!!
        return AudioChoice(best.content, AudioLabel.of(codecName(best.format), best.averageBitrate))
    }
}
