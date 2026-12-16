package com.example.ytmlite.player

import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.network.OkHttpDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException

/** Glue between the YouTube extractor and the player's data source. */
object StreamResolver {

    private val cache = StreamUrlCache { trackUrl ->
        val streamUrl = try {
            YtmRepository.resolveBestAudioUrl(trackUrl)
        } catch (e: IOException) {
            throw e
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            // ExoPlayer only retries IOExceptions; extractor failures are usually transient
            throw IOException("Could not resolve audio stream: ${e.message}", e)
        }
        ResolvedStream(
            url = streamUrl,
            userAgent = userAgentFor(streamUrl),
            expiresAtMs = StreamUrlCache.computeExpiry(streamUrl, System.currentTimeMillis())
        )
    }

    fun isWatchUrl(url: String): Boolean = StreamResolverPatterns.isWatchUrl(url)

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
