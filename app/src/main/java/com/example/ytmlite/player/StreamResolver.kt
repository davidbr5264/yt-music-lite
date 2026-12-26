package com.example.ytmlite.player

import com.example.ytmlite.data.LruMap
import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.network.OkHttpDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException

/** Glue between the YouTube extractor and the player's data source. */
object StreamResolver {

    /** Kept after the URL itself expires, so the label stays while a song is playing. */
    private val labels = LruMap<String, String>(64)

    private val cache = StreamUrlCache { trackUrl ->
        val choice = try {
            YtmRepository.chooseAudio(trackUrl)
        } catch (e: IOException) {
            throw e
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            // ExoPlayer only retries IOExceptions; extractor failures are usually transient
            throw IOException("${e.javaClass.simpleName}: ${e.message}", e)
        }
        labels[trackUrl] = choice.label
        ResolvedStream(
            url = choice.url,
            userAgent = userAgentFor(choice.url),
            expiresAtMs = StreamUrlCache.computeExpiry(choice.url, System.currentTimeMillis()),
            label = choice.label
        )
    }

    /** What is being streamed for [trackUrl], once it has been looked up; null before that. */
    fun label(trackUrl: String): String? = labels[trackUrl]

    fun resolve(trackUrl: String): ResolvedStream = cache.get(trackUrl)

    fun invalidate(trackUrl: String) = cache.invalidate(trackUrl)

    /**
     * googlevideo only serves a stream to the client type that created it (the `c=` query
     * parameter). With the current extractor that is the visionOS client, so the matching
     * User-Agent is mandatory; anything else gets the browser UA. Same logic as NewPipe.
     */
    private fun userAgentFor(streamUrl: String): String =
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(streamUrl)) {
            YoutubeParsingHelper.getVisionOsUserAgent(NewPipe.getPreferredLocalization())
        } else {
            OkHttpDownloader.WEB_USER_AGENT
        }
}
