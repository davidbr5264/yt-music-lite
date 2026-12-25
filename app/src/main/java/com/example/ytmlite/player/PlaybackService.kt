package com.example.ytmlite.player

import android.content.Intent
import java.util.concurrent.Executors
import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.data.TrackItem
import androidx.media3.session.MediaButtonReceiver
import android.os.SystemClock
import android.content.pm.PackageManager
import android.content.ComponentName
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
import com.example.ytmlite.data.RecentPlays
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
            checkSleepTimer() // the delayed callback can be late if the CPU slept
            recordPlayIfListened()
            handler.postDelayed(this, 5_000)
        }
    }

    /** A field, because SharedPreferences only holds listeners weakly. */
    private val settingsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                Settings.KEY_QUALITY -> applyQuality()
                Settings.KEY_SLEEP -> applySleepTimer()
                Settings.KEY_AUTOPLAY -> extendQueueIfNeeded()
            }
        }

    /** Slow network work: stream lookups ahead of time and autoplay suggestions. */
    private val background = Executors.newSingleThreadExecutor()
    private var extending = false
    private var released = false
    private var lastRecordedId: String? = null

    /** elapsedRealtime at which to pause, or 0. */
    private var sleepAtMs = 0L
    private val sleepRunnable = Runnable { checkSleepTimer() }

    override fun onCreate() {
        super.onCreate()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel_name)
                .build()
        )

        settings = Settings(this)
        stateStore = PlaybackStateStore(this)

        // Downloaded songs, then the disk cache, then YouTube
        val cache = AudioCache.get(this)
        val offline = AudioCache.offline(this)
        val cachedSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(
                YoutubeDataSource.Factory(YtmApplication.okHttpClient, listOf(cache, offline))
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val dataSourceFactory = CacheDataSource.Factory()
            .setCache(offline)
            .setUpstreamDataSourceFactory(cachedSource)
            .setCacheWriteDataSinkFactory(null) // only OfflineDownloads writes here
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

        settings.sleepMinutes = Settings.SLEEP_OFF // a timer does not survive a restart
        player.repeatMode = settings.repeatMode
        restoreQueue() // before the listeners, so restoring is not saved back
        player.addListener(ErrorRecoveryListener())
        player.addListener(PersistenceListener())
        settings.observe(settingsListener)
        setResumable(player.mediaItemCount > 0)

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .build()
    }

    /** Loads the last queue without preparing it: no network until the user presses play. */
    private fun restoreQueue() {
        val saved = stateStore.load() ?: return
        player.setMediaItems(saved.queue.map { playable(it) }, saved.index, saved.positionMs)
    }

    /** A queue entry with its cache key: the downloaded copy if there is one. */
    private fun playable(track: TrackItem): MediaItem = track.toMediaItem(
        AudioCache.offlineKey(this, track.url) ?: CacheKeys.of(track.url, settings.quality)
    )

    /** Headset "play" may only start the app when there is a queue to resume. */
    private fun setResumable(resumable: Boolean) {
        val state = if (resumable) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        val receiver = ComponentName(this, MediaButtonReceiver::class.java)
        if (packageManager.getComponentEnabledSetting(receiver) != state) {
            packageManager.setComponentEnabledSetting(receiver, state, PackageManager.DONT_KILL_APP)
        }
    }

    private fun applySleepTimer() {
        val minutes = settings.sleepMinutes
        handler.removeCallbacks(sleepRunnable)
        player.pauseAtEndOfMediaItems = minutes == Settings.END_OF_SONG
        sleepAtMs = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else 0L
        if (minutes > 0) handler.postDelayed(sleepRunnable, minutes * 60_000L)
    }

    private fun checkSleepTimer() {
        if (sleepAtMs == 0L || SystemClock.elapsedRealtime() < sleepAtMs) return
        sleepAtMs = 0L
        player.pause()
        settings.sleepMinutes = Settings.SLEEP_OFF
    }

    /** Looks up the next song's stream address early, so skipping to it is quicker. */
    private fun prefetchNext() {
        if (!player.isPlaying) return
        val index = player.nextMediaItemIndex
        if (index == C.INDEX_UNSET) return
        val item = player.getMediaItemAt(index)
        val key = item.localConfiguration?.customCacheKey ?: return
        if (AudioCache.offline(this).isComplete(key) || AudioCache.get(this).isComplete(key)) return
        val url = item.mediaId
        background.execute {
            // A failure here is harmless: playback resolves again and reports it
            runCatching { StreamResolver.resolve(url, CacheKeys.qualityOf(key)) }
        }
    }

    /**
     * Adds related songs: once for a queue started from search, and with autoplay on,
     * again whenever the last song is reached.
     */
    private fun extendQueueIfNeeded() {
        if (extending || !player.playWhenReady || player.mediaItemCount == 0) return
        val seed = player.currentMediaItem?.mediaId ?: return
        val radio = stateStore.radio
        val startingRadio = radio != null && radio.pending && radio.seedUrl == seed
        if (!startingRadio) {
            if (!settings.autoplay || player.repeatMode != Player.REPEAT_MODE_OFF) return
            if (player.currentMediaItemIndex != player.mediaItemCount - 1) return
        }
        val filter = radio?.let { TitleFilter(it.query, it.seedTitle) }
        extending = true
        val songsOnly = settings.skipVideos
        background.execute {
            val related = runCatching { YtmRepository.relatedSongs(seed, songsOnly) }
                .onFailure { Log.w("PlaybackService", "Related songs lookup failed", it) }
                .getOrDefault(emptyList())
            handler.post {
                extending = false
                if (released) return@post
                // The user may have started something else while we were waiting
                if (player.currentMediaItem?.mediaId != seed) {
                    extendQueueIfNeeded()
                    return@post
                }
                val queued = List(player.mediaItemCount) { player.getMediaItemAt(it).toTrackItem() }
                val urls = queued.map { it.url }.toSet()
                var fresh = related.filter { it.url !in urls }
                if (filter != null) {
                    val titles = queued.map { TitleFilter.core(it.title) }.toSet()
                    fresh = fresh
                        .filter { filter.allows(it.title) && TitleFilter.core(it.title) !in titles }
                        .distinctBy { TitleFilter.core(it.title) }
                }
                fresh = fresh.take(if (startingRadio) 20 else 10)
                if (fresh.isEmpty()) return@post
                if (startingRadio) stateStore.radio = radio?.copy(pending = false)
                val ended = player.playbackState == Player.STATE_ENDED
                player.addMediaItems(fresh.map { playable(it) })
                if (ended) player.seekToNextMediaItem()
            }
        }
    }

    /** A song joins the history once it has really been listened to, not on a quick skip. */
    private fun recordPlayIfListened() {
        val item = player.currentMediaItem ?: return
        if (item.mediaId == lastRecordedId || player.currentPosition < 20_000) return
        lastRecordedId = item.mediaId
        RecentPlays.record(this, item.toTrackItem())
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0) return
        val position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        stateStore.savePosition(player.currentMediaItemIndex, position)
    }

    private fun saveQueue() {
        setResumable(player.mediaItemCount > 0)
        stateStore.saveQueue(List(player.mediaItemCount) { player.getMediaItemAt(it).toTrackItem() })
        savePosition()
    }

    /** New quality applies to every song except the one playing (switching it mid-way would break it). */
    private fun applyQuality() {
        val count = player.mediaItemCount
        if (count == 0) return
        val current = player.currentMediaItemIndex
        fun rekey(from: Int, to: Int) {
            if (from >= to) return
            val items = (from until to).map { playable(player.getMediaItemAt(it).toTrackItem()) }
            player.replaceMediaItems(from, to, items)
        }
        rekey(current + 1, count)
        rekey(0, current)
    }

    private inner class PersistenceListener : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                saveQueue()
                prefetchNext()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            savePosition()
            prefetchNext()
            extendQueueIfNeeded()
        }

        /** The last song ends the queue without a "paused at end of item" event. */
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && settings.sleepMinutes == Settings.END_OF_SONG) {
                settings.sleepMinutes = Settings.SLEEP_OFF
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            settings.repeatMode = repeatMode
            extendQueueIfNeeded()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) extendQueueIfNeeded()
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                settings.sleepMinutes = Settings.SLEEP_OFF
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) = savePosition()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            handler.removeCallbacks(positionSaver)
            if (isPlaying) {
                handler.post(positionSaver)
                prefetchNext()
                extendQueueIfNeeded()
            } else {
                savePosition()
            }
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
                player.currentMediaItem?.localConfiguration?.customCacheKey?.let {
                    AudioCache.get(this@PlaybackService).removeResource(it)
                    AudioCache.offline(this@PlaybackService).removeResource(it)
                }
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
            return Futures.immediateFuture(mediaItems.map { playable(it.toTrackItem()) })
        }

        /** Play pressed on a headset or in system controls after the app was closed. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = stateStore.load()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException())
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.queue.map(::playable), saved.index, saved.positionMs
                )
            )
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
        released = true
        handler.removeCallbacksAndMessages(null)
        background.shutdownNow()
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
