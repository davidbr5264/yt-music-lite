package com.example.ytmlite.data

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

data class TrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)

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

    private fun toSearchPage(page: org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage<InfoItem>): SearchPage {
        val tracks = page.items
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                TrackItem(
                    url = item.url,
                    title = item.name.orEmpty(),
                    artist = item.uploaderName.orEmpty(),
                    thumbnailUrl = pickThumbnail(item.thumbnails),
                    durationSeconds = item.duration
                )
            }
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
     * Blocking: extracts the best directly playable audio URL. Called from the player's
     * loader thread via [com.example.ytmlite.player.StreamResolver] (which caches it).
     */
    fun resolveBestAudioUrl(trackUrl: String): String {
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

        return original
            .maxWith(
                compareBy<AudioStream> { it.averageBitrate }
                    .thenBy { if (it.format == MediaFormat.M4A) 1 else 0 }
            )
            .content
    }
}
