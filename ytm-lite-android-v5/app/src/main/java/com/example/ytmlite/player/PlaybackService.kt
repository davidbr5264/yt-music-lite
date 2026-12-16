package com.example.ytmlite.player

import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.ytmlite.R
import com.example.ytmlite.YtmApplication
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    /** `rn` ("request number") query parameter googlevideo expects to see counting up. */
    private val requestNumber = AtomicInteger(0)

    /** Track we already refreshed the URL for once; prevents endless 403 retry loops. */
    private var refreshedUrlFor: String? = null

    override fun onCreate() {
        super.onCreate()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_name)
                .build()
        )

        // NOTE: deliberately no setUserAgent(): the User-Agent is chosen per stream below.
        val upstreamFactory = OkHttpDataSource.Factory(YtmApplication.okHttpClient)

        // Resolves a fresh googlevideo.com URL right before ExoPlayer opens the stream.
        // Called for every connection (open/seek/retry), so StreamResolver caches results.
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val rawUrl = dataSpec.uri.toString()
            if (!StreamResolver.isWatchUrl(rawUrl)) {
                dataSpec
            } else {
                val resolved = try {
                    StreamResolver.resolve(rawUrl)
                } catch (e: IOException) {
                    throw e
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Stream resolution interrupted")
                } catch (e: Exception) {
                    throw IOException("Stream resolution failed", e)
                }
                toPlaybackSpec(dataSpec, resolved)
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            // Keeps CPU + Wi-Fi awake while streaming with the screen off
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(ErrorRecoveryListener(player))

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .build()
    }

    /**
     * googlevideo streams created by the visionOS client are fetched like NewPipe does it:
     * POST with a tiny body, matching User-Agent and an incrementing `rn` parameter.
     * Plain GETs with ExoPlayer's default okhttp User-Agent are rejected (HTTP 403).
     */
    private fun toPlaybackSpec(spec: DataSpec, resolved: ResolvedStream): DataSpec {
        var url = resolved.url
        if (url.contains("/videoplayback") && !url.contains("&rn=")) {
            url += "&rn=${requestNumber.getAndIncrement()}"
        }
        val headers = HashMap(spec.httpRequestHeaders)
        headers["User-Agent"] = resolved.userAgent
        headers["TE"] = "trailers"
        return spec.buildUpon()
            .setUri(Uri.parse(url))
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(POST_BODY)
            .setHttpRequestHeaders(headers)
            .build()
    }

    /**
     * Cached URLs can go stale (403/410). Refresh once and retry; otherwise skip a broken
     * track, but never burn through the queue while the network itself is down.
     */
    private inner class ErrorRecoveryListener(private val player: ExoPlayer) : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) refreshedUrlFor = null
        }

        override fun onPlayerError(error: PlaybackException) {
            val item: MediaItem? = player.currentMediaItem
            val key = item?.localConfiguration?.uri?.toString() ?: item?.mediaId

            val httpError = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
            val staleUrl = httpError != null && (httpError.responseCode == 403 || httpError.responseCode == 410)

            if (staleUrl && key != null && refreshedUrlFor != key) {
                refreshedUrlFor = key
                StreamResolver.invalidate(key)
                player.prepare()
                return
            }

            val networkDown = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            if (!networkDown && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }

    /** Only this app and the system (notification, lock screen, headset keys) may control playback. */
    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult =
            if (controller.packageName == packageName || controller.isTrusted) {
                MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
            } else {
                MediaSession.ConnectionResult.reject()
            }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Swiping the app away while nothing is playing should not leave the service lingering. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private companion object {
        val POST_BODY = byteArrayOf(0x78, 0)
    }
}
