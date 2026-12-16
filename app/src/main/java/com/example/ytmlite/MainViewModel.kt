package com.example.ytmlite

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.player.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

data class SearchState(
    val results: List<TrackItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

data class NowPlaying(
    val title: String? = null,
    val artist: String? = null,
    val artwork: Uri? = null,
    /** True when the user intends playback (shows the Pause icon), even while buffering. */
    val active: Boolean = false,
    val buffering: Boolean = false
)

/**
 * Owns search results, the saved library and the MediaController, so they survive
 * rotation and other configuration changes.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val _saved = MutableStateFlow<List<TrackItem>>(emptyList())
    val saved: StateFlow<List<TrackItem>> = _saved.asStateFlow()
    val savedUrls: StateFlow<Set<String>> = _saved
        .map { list -> list.mapTo(HashSet()) { it.url } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val playbackIssue: StateFlow<String?> = YtmRepository.playbackIssue

    private val _nowPlaying = MutableStateFlow(NowPlaying())
    val nowPlaying: StateFlow<NowPlaying> = _nowPlaying.asStateFlow()

    private var searchJob: Job? = null
    private var controller: MediaController? = null
    private val controllerFuture: ListenableFuture<MediaController>

    init {
        viewModelScope.launch {
            _saved.value = withContext(Dispatchers.IO) { YtmRepository.getSavedTracks(app) }
        }

        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync()
        viewModelScope.launch {
            val c = try {
                controllerFuture.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.containsAny(
                            Player.EVENT_PLAYBACK_STATE_CHANGED,
                            Player.EVENT_PLAY_WHEN_READY_CHANGED,
                            Player.EVENT_MEDIA_METADATA_CHANGED,
                            Player.EVENT_IS_PLAYING_CHANGED
                        )
                    ) syncPlayback(player)
                }
            })
            syncPlayback(c)
        }
    }

    private fun syncPlayback(p: Player) {
        val state = p.playbackState
        val active = p.playWhenReady && state != Player.STATE_IDLE && state != Player.STATE_ENDED
        val meta = p.mediaMetadata
        _nowPlaying.value = NowPlaying(
            title = meta.title?.toString(),
            artist = meta.artist?.toString(),
            artwork = meta.artworkUri,
            active = active,
            buffering = active && state == Player.STATE_BUFFERING
        )
    }

    // ---------------------------------------------------------------- search

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel() // a slow older request must not overwrite newer results
        searchJob = viewModelScope.launch {
            _search.update { it.copy(loading = true, error = null) }
            try {
                val results = YtmRepository.searchSongs(q)
                _search.update { it.copy(results = results, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it.copy(loading = false, error = describe(e)) }
            }
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is ReCaptchaException -> "YouTube is rate-limiting requests. Try again in a minute."
        is IOException -> "Network error. Check your connection and try again."
        else -> e.message ?: "Search failed"
    }

    // --------------------------------------------------------------- library

    fun toggleSaved(track: TrackItem) {
        _saved.value = YtmRepository.toggleSavedTrack(getApplication(), track)
    }

    // -------------------------------------------------------------- playback

    fun playQueue(tracks: List<TrackItem>, startIndex: Int) {
        val c = controller ?: return
        val items = tracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.url)
                .setUri(track.url)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setArtworkUri(track.thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                        .build()
                )
                .build()
        }
        c.setMediaItems(items, startIndex, 0L)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        when {
            c.playbackState == Player.STATE_IDLE -> { c.prepare(); c.play() } // recover after error
            c.playbackState == Player.STATE_ENDED -> { c.seekToDefaultPosition(0); c.play() }
            c.playWhenReady -> c.pause() // also works while buffering
            else -> c.play()
        }
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    override fun onCleared() {
        searchJob?.cancel()
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }
}
