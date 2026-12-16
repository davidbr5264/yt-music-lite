package com.example.ytmlite.player

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.StreamResolveException
import com.example.ytmlite.data.YtmRepository
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private companion object {
        const val TAG = "PlaybackService"
        const val MAX_CONSECUTIVE_FAILURES = 3
    }

    private var mediaSession: MediaSession? = null
    private val prefetchExecutor = Executors.newSingleThreadExecutor()

    private var retriedMediaId: String? = null
    private var consecutiveFailures = 0

    override fun onCreate() {
        super.onCreate()

        val upstreamFactory = OkHttpDataSource.Factory(YtmApplication.okHttpClient)

        // Resolves fresh googlevideo.com URLs right before ExoPlayer opens the stream.
        // Results are cached in YtmRepository, so seeks/retries don't re-run extraction.
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            if (YtmRepository.isYoutubeWatchUri(dataSpec.uri)) {
                val resolved = YtmRepository.resolveAudioStreamUrlBlocking(dataSpec.uri.toString())
                val spec = dataSpec.withUri(Uri.parse(resolved))
                // googlevideo can answer a plain GET with 403 but the same request with a Range
                // header with 206, so always send one (ExoPlayer omits it for "0-to-end").
                if (spec.position == 0L && spec.length == C.LENGTH_UNSET.toLong()) {
                    spec.withRequestHeaders(spec.httpRequestHeaders + ("Range" to "bytes=0-"))
                } else {
                    spec
                }
            } else {
                dataSpec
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
            // Keep CPU + Wi-Fi awake while streaming with the screen off
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(PlayerListener(player))
        mediaSession = MediaSession.Builder(this, player).build()
    }

    private inner class PlayerListener(private val player: Player) : Player.Listener {

        override fun onPlayerError(error: PlaybackException) {
            val mediaId = player.currentMediaItem?.mediaId
            Log.e(TAG, "Player error ${error.errorCodeName}", error)

            // Bot check: every track fails identically, so stop instead of skipping the queue.
            val resolveFailure = error.cause as? StreamResolveException
            if (resolveFailure?.botCheck == true) return

            // Expired / IP-bound URL (e.g. network switch): refresh once and resume in place.
            val status = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            if ((status == 403 || status == 410) && mediaId != null && retriedMediaId != mediaId) {
                retriedMediaId = mediaId
                YtmRepository.invalidateStream(mediaId)
                player.prepare()
                return
            }

            if (status != null) {
                YtmRepository.reportIssue("YouTube's stream server refused playback (HTTP $status).")
            } else if (resolveFailure == null) {
                YtmRepository.reportIssue("Playback error: ${error.errorCodeName}")
            }

            // Unplayable track (removed, geo-blocked, extractor failure): skip, but give up after
            // a few in a row so being offline doesn't churn through the whole queue.
            consecutiveFailures++
            if (consecutiveFailures < MAX_CONSECUTIVE_FAILURES && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                consecutiveFailures = 0
                YtmRepository.reportIssue(null)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            retriedMediaId = null
            // Warm the URL cache for the next track so the transition has no resolve delay.
            if (player.hasNextMediaItem()) {
                val nextId = player.getMediaItemAt(player.nextMediaItemIndex).mediaId
                prefetchExecutor.execute {
                    runCatching { YtmRepository.resolveAudioStreamUrlBlocking(nextId, report = false) }
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Stop the service when the user swipes the app away and nothing is playing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        prefetchExecutor.shutdownNow()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
