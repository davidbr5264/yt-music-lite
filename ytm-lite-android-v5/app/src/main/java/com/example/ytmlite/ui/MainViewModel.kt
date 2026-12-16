package com.example.ytmlite.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.ytmlite.data.SavedTracksStore
import com.example.ytmlite.data.SearchPage
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.data.YtmRepository
import com.example.ytmlite.player.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class SearchUiState(
    val results: List<TrackItem> = emptyList(),
    val next: Page? = null,
    val lastQuery: String = "",
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
) {
    val hasMore: Boolean get() = next != null
}

data class PlayerUiState(
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: Uri? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false
)

/**
 * Owns everything that must survive rotation: query, results, library and the connection
 * to the playback service.
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SavedTracksStore(app)
    val savedTracks: StateFlow<List<TrackItem>> = store.tracks

    var query by mutableStateOf("")

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player.asStateFlow()

    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var searchJob: Job? = null
    private var moreJob: Job? = null

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = syncPlayerState(player)

        override fun onPlayerError(error: PlaybackException) {
            // The service often recovers by itself (refreshing an expired URL), so only
            // complain if the player is still in the error state a moment later.
            viewModelScope.launch {
                delay(2000)
                if (controller?.playerError != null) {
                    _messages.tryEmit(
                        if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                        ) {
                            "No connection. Playback will resume when you tap play."
                        } else {
                            "Couldn't play this track."
                        }
                    )
                }
            }
        }
    }

    init {
        viewModelScope.launch { store.load() }
        connectController()
    }

    private fun connectController() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val connected = try {
                future.get()
            } catch (e: Exception) {
                _messages.tryEmit("Couldn't connect to the player service.")
                return@addListener
            }
            controller = connected
            connected.addListener(playerListener)
            syncPlayerState(connected)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun syncPlayerState(p: Player) {
        val meta = p.mediaMetadata
        _player.value = PlayerUiState(
            title = meta.title?.toString(),
            artist = meta.artist?.toString(),
            artworkUri = meta.artworkUri,
            isPlaying = p.isPlaying,
            isBuffering = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
        )
    }

    // ---- Search -------------------------------------------------------------------------

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        // A newer search always wins; an older, slower one must never overwrite it
        searchJob?.cancel()
        moreJob?.cancel()
        searchJob = viewModelScope.launch {
            _search.update { it.copy(isLoading = true, isLoadingMore = false, error = null) }
            try {
                val page: SearchPage = YtmRepository.searchSongs(q)
                _search.value = SearchUiState(results = page.tracks, next = page.next, lastQuery = q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it.copy(isLoading = false, error = friendlyError(e)) }
            }
        }
    }

    fun loadMore() {
        val state = _search.value
        val page = state.next ?: return
        if (state.isLoading || state.isLoadingMore) return
        val q = state.lastQuery
        moreJob = viewModelScope.launch {
            _search.update { it.copy(isLoadingMore = true) }
            try {
                val more = YtmRepository.searchMore(q, page)
                _search.update { current ->
                    if (current.lastQuery != q) {
                        current
                    } else {
                        current.copy(
                            results = (current.results + more.tracks).distinctBy { it.url },
                            next = more.next,
                            isLoadingMore = false
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Stop paging on failure instead of retrying in a tight loop
                _search.update { it.copy(isLoadingMore = false, next = null) }
                _messages.tryEmit(friendlyError(e))
            }
        }
    }

    // ---- Library ------------------------------------------------------------------------

    fun toggleSaved(track: TrackItem) {
        viewModelScope.launch { store.toggle(track) }
    }

    // ---- Playback -----------------------------------------------------------------------

    fun play(tracks: List<TrackItem>, startIndex: Int) {
        val c = controller
        if (c == null) {
            _messages.tryEmit("Player is still starting, try again in a moment.")
            return
        }
        if (startIndex !in tracks.indices) return
        c.setMediaItems(tracks.map(::toMediaItem), startIndex, 0L)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare() // recover after an error
            c.play()
        }
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    private fun toMediaItem(track: TrackItem): MediaItem =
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

    private fun friendlyError(e: Throwable): String = when (e) {
        is UnknownHostException, is SocketTimeoutException, is ConnectException ->
            "No connection. Check your internet and try again."
        is ReCaptchaException ->
            "YouTube is rate-limiting requests. Try again in a few minutes."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong."
    }

    override fun onCleared() {
        // releaseFuture also cleans up when the connection was still pending (no leak)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}
