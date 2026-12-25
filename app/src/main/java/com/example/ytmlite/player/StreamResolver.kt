package com.example.ytmlite.player

import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.network.OkHttpDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/** Glue between the YouTube extractor and the player's data source. */
object StreamResolver {

    private val cache = StreamUrlCache { key ->
        val quality = AudioQuality.fromName(key.substringBefore(' '))
        val trackUrl = key.substringAfter(' ')
        val audio = try {
            YtmRepository.resolveAudio(trackUrl, quality)
        } catch (e: IOException) {
            throw e
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            // ExoPlayer only retries IOExceptions; extractor failures are usually transient
            throw IOException("${e.javaClass.simpleName}: ${e.message}", e)
        }
        rememberLabel(trackUrl, audio.label)
        ResolvedStream(
            url = audio.url,
            userAgent = userAgentFor(audio.url),
            expiresAtMs = StreamUrlCache.computeExpiry(audio.url, System.currentTimeMillis()),
            label = audio.label
        )
    }

    private val _labels = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Stream description per track URL, for the most recently resolved songs. */
    val labels: StateFlow<Map<String, String>> = _labels.asStateFlow()

    private fun rememberLabel(trackUrl: String, label: String) {
        _labels.update { (it - trackUrl + (trackUrl to label)).entries.toList().takeLast(32).associate { e -> e.key to e.value } }
    }

    fun resolve(trackUrl: String, quality: AudioQuality): ResolvedStream =
        cache.get("${quality.name} $trackUrl")

    fun invalidate(trackUrl: String, quality: AudioQuality) =
        cache.invalidate("${quality.name} $trackUrl")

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
