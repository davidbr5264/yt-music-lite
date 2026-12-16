package com.example.ytmlite.player

import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.ytmlite.R
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.PlaybackStateStore
import com.example.ytmlite.data.Settings
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var settings: Settings
    private lateinit var stateStore: PlaybackStateStore

    private val handler = Handler(Looper.getMainLooper())
    private val positionSaver = object : Runnable {
        override fun run() {
            savePosition()
            handler.postDelayed(this, 5_000)
        }
    }

    /** A field, because SharedPreferences only holds listeners weakly. */
    private val settingsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> applyQuality() }

    override fun onCreate() {
        super.onCreate()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_name)
                .build()
        )

        settings = Settings(this)
        stateStore = PlaybackStateStore(this)

        // Disk cache first; YouTube is only contacted for bytes that are not cached yet
        val cache = AudioCache.get(this)
        val dataSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(YoutubeDataSource.Factory(YtmApplication.okHttpClient, cache))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            // Keeps CPU + Wi-Fi awake while streaming with the screen off
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        restoreQueue() // before the listeners, so restoring is not saved back
        player.addListener(ErrorRecoveryListener())
        player.addListener(PersistenceListener())
        settings.observe(settingsListener)

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .build()
    }

    /** Loads the last queue without preparing it: no network until the user presses play. */
    private fun restoreQueue() {
        val saved = stateStore.load() ?: return
        val quality = settings.quality
        player.setMediaItems(saved.queue.map { it.toMediaItem(quality) }, saved.index, saved.positionMs)
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0) return
        val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        stateStore.savePosition(player.currentMediaItemIndex, position)
    }

    private fun saveQueue() {
        if (player.mediaItemCount == 0) return
        stateStore.saveQueue(List(player.mediaItemCount) { player.getMediaItemAt(it).toTrackItem() })
        savePosition()
    }

    /** New quality applies to every song except the one playing (switching it mid-way would break it). */
    private fun applyQuality() {
        val count = player.mediaItemCount
        if (count == 0) return
        val quality = settings.quality
        val current = player.currentMediaItemIndex
        fun rekey(from: Int, to: Int) {
            if (from >= to) return
            val items = (from until to).map { player.getMediaItemAt(it).toTrackItem().toMediaItem(quality) }
            player.replaceMediaItems(from, to, items)
        }
        rekey(current + 1, count)
        rekey(0, current)
    }

    private inner class PersistenceListener : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePosition()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) = savePosition()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            handler.removeCallbacks(positionSaver)
            if (isPlaying) handler.post(positionSaver) else savePosition()
        }
    }

    /**
     * URL refreshing happens in [ChunkedStreamReader]. Here: skip a broken track, but stop
     * after a few failures in a row so an outage does not race through the whole queue.
     */
    private inner class ErrorRecoveryListener : Player.Listener {
        private var failuresInARow = 0

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) failuresInARow = 0
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) failuresInARow = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w("PlaybackService", "Playback failed", error)
            // Unreadable data may come from a damaged cache entry
            val unreadable = error.errorCode in 3000..3999
            if (unreadable) {
                player.currentMediaItem?.localConfiguration?.customCacheKey
                    ?.let { AudioCache.get(this@PlaybackService).removeResource(it) }
            }

            val networkDown = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            failuresInARow++
            if (!networkDown && failuresInARow < 3 && player.hasNextMediaItem()) {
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

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            val quality = settings.quality
            return Futures.immediateFuture(mediaItems.map { it.toTrackItem().toMediaItem(quality) })
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    /** Swiping the app away while nothing is playing should not leave the service lingering. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        savePosition()
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(positionSaver)
        settings.stopObserving(settingsListener)
        savePosition()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
