package com.example.ytmlite.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.Radio
import com.example.ytmlite.data.PlaybackStateStore
import kotlinx.coroutines.flow.combine
import com.example.ytmlite.player.toTrackItem
import com.example.ytmlite.player.OfflineDownloads
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.example.ytmlite.data.AlbumItem
import com.example.ytmlite.data.SearchHistory
import com.example.ytmlite.data.SearchHistoryStore
import com.example.ytmlite.data.Settings
import com.example.ytmlite.player.ArtistFilter
import kotlinx.coroutines.withContext
import com.example.ytmlite.player.AudioCache
import com.example.ytmlite.player.StreamResolver
import com.example.ytmlite.player.CacheKeys
import com.example.ytmlite.player.durationSeconds
import com.example.ytmlite.player.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.ytmlite.data.SearchPage
import com.example.ytmlite.data.TrackItem
import kotlinx.coroutines.flow.distinctUntilChanged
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

enum class SearchKind { Songs, Albums }

data class AlbumSearchUiState(
    val lastQuery: String = "",
    val albums: List<AlbumItem> = emptyList(),
    val next: Page? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

data class AlbumUiState(
    val album: AlbumItem,
    val tracks: List<TrackItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class ArtistUiState(
    val name: String,
    val tracks: List<TrackItem> = emptyList(),
    val next: Page? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    /** Loaded only when the Albums tab is opened. */
    val albums: List<AlbumItem> = emptyList(),
    val albumsLoaded: Boolean = false,
    val albumsLoading: Boolean = false,
    val albumsError: String? = null
)

data class PlayerUiState(
    /** The song being played; null when the queue is empty. */
    val track: TrackItem? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: Uri? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentIndex: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** The stream being played, such as "Opus \u2022 160 kbps"; empty when not known. */
    val qualityLabel: String = ""
)

data class PlaybackProgress(val positionMs: Long = 0, val durationMs: Long = 0)

/**
 * Owns everything that must survive rotation: query, results, library and the connection
 * to the playback service.
 */
@OptIn(UnstableApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val library = (app as YtmApplication).library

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

    private val settings = Settings(app)
    private val stateStore = PlaybackStateStore(app)
    /** Polls only while the UI is collecting, and half as often while paused. */
    val progress: StateFlow<PlaybackProgress> = flow {
        while (true) {
            emit(currentProgress())
            delay(if (controller?.isPlaying == true) 500 else 1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), PlaybackProgress())

    private val _queue = MutableStateFlow<List<TrackItem>>(emptyList())
    val queue: StateFlow<List<TrackItem>> = _queue.asStateFlow()

    private val _autoplay = MutableStateFlow(settings.autoplay)
    val autoplay: StateFlow<Boolean> = _autoplay.asStateFlow()

    private val _skipVideos = MutableStateFlow(settings.skipVideos)
    val skipVideos: StateFlow<Boolean> = _skipVideos.asStateFlow()

    private val _offline = MutableStateFlow(settings.offlineSaved)
    val offlineSaved: StateFlow<Boolean> = _offline.asStateFlow()
    val offlineStatus: StateFlow<String> = OfflineDownloads.status

    private val _sleepMinutes = MutableStateFlow(settings.sleepMinutes)
    val sleepMinutes: StateFlow<Int> = _sleepMinutes.asStateFlow()

    /** The service resets the timer when it fires. A field: prefs hold listeners weakly. */
    private val settingsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Settings.KEY_SLEEP) _sleepMinutes.value = settings.sleepMinutes
        }

    private val historyStore = SearchHistoryStore(app)
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()
    private var suggestJob: Job? = null

    private val _artist = MutableStateFlow<ArtistUiState?>(null)
    val artist: StateFlow<ArtistUiState?> = _artist.asStateFlow()
    private var artistJob: Job? = null

    var searchKind by mutableStateOf(SearchKind.Songs)
        private set
    private val _albumSearch = MutableStateFlow(AlbumSearchUiState())
    val albumSearch: StateFlow<AlbumSearchUiState> = _albumSearch.asStateFlow()
    private var albumSearchJob: Job? = null
    private var albumMoreJob: Job? = null

    private val _album = MutableStateFlow<AlbumUiState?>(null)
    val album: StateFlow<AlbumUiState?> = _album.asStateFlow()
    private var albumJob: Job? = null

    private var searchJob: Job? = null
    private var moreJob: Job? = null

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) syncQueue(player)
            syncPlayerState(player)
        }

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
                            "Couldn't play: ${error.cause?.message ?: error.errorCodeName}"
                        }
                    )
                }
            }
        }
    }

    init {
        settings.observe(settingsListener)
        viewModelScope.launch { _history.value = withContext(Dispatchers.IO) { historyStore.load() } }
        viewModelScope.launch {
            library.ensureMigrated() // first, or the empty list would delete every download
            combine(library.saved, _offline) { tracks, enabled -> tracks to enabled }
                .distinctUntilChanged()
                .collect { (tracks, enabled) ->
                    OfflineDownloads.sync(getApplication(), tracks, enabled)
                }
        }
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
            syncQueue(connected)
            syncPlayerState(connected)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun syncQueue(p: Player) {
        _queue.value = List(p.mediaItemCount) { p.getMediaItemAt(it).toTrackItem() }
    }

    private fun syncPlayerState(p: Player) {
        val meta = p.mediaMetadata
        _player.value = PlayerUiState(
            track = p.currentMediaItem?.toTrackItem(),
            title = meta.title?.toString(),
            artist = meta.artist?.toString(),
            artworkUri = meta.artworkUri,
            isPlaying = p.isPlaying,
            isBuffering = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING,
            currentIndex = p.currentMediaItemIndex,
            repeatMode = p.repeatMode,
            qualityLabel = p.currentMediaItem?.mediaId?.let(StreamResolver::label).orEmpty()
        )
    }

    // ---- Search -------------------------------------------------------------------------

    /** Typing: show suggestions once the user pauses for a moment. */
    fun onQueryChange(text: String) {
        query = text
        suggestJob?.cancel()
        val q = text.trim()
        if (q.isEmpty()) {
            _suggestions.value = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(250)
            _suggestions.value = YtmRepository.suggestions(q)
        }
    }

    /** Runs a search for a history entry or suggestion the user picked. */
    fun searchFor(text: String) {
        query = text
        search()
    }

    fun removeHistory(entry: String) = updateHistory(SearchHistory.remove(_history.value, entry))

    fun clearHistory() = updateHistory(emptyList())

    private fun updateHistory(list: List<String>) {
        _history.value = list
        viewModelScope.launch(Dispatchers.IO) { historyStore.save(list) }
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        suggestJob?.cancel()
        _suggestions.value = emptyList()
        updateHistory(SearchHistory.add(_history.value, q))
        if (searchKind == SearchKind.Albums) {
            searchAlbums(q)
            return
        }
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

    /** Switches between song and album results, searching again if they are out of date. */
    fun selectSearchKind(kind: SearchKind) {
        if (kind == searchKind) return
        searchKind = kind
        val q = query.trim()
        val loaded = if (kind == SearchKind.Songs) _search.value.lastQuery else _albumSearch.value.lastQuery
        if (q.isNotEmpty() && loaded != q) search()
    }

    private fun searchAlbums(q: String) {
        albumSearchJob?.cancel()
        albumMoreJob?.cancel()
        albumSearchJob = viewModelScope.launch {
            _albumSearch.update { it.copy(isLoading = true, isLoadingMore = false, error = null) }
            try {
                val page = YtmRepository.searchAlbums(q)
                _albumSearch.value = AlbumSearchUiState(lastQuery = q, albums = page.albums, next = page.next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _albumSearch.update { it.copy(isLoading = false, error = friendlyError(e)) }
            }
        }
    }

    fun loadMoreAlbums() {
        val state = _albumSearch.value
        val page = state.next ?: return
        if (state.isLoading || state.isLoadingMore) return
        val q = state.lastQuery
        albumMoreJob = viewModelScope.launch {
            _albumSearch.update { it.copy(isLoadingMore = true) }
            try {
                val more = YtmRepository.searchMoreAlbums(q, page)
                _albumSearch.update { current ->
                    if (current.lastQuery != q) {
                        current
                    } else {
                        current.copy(
                            albums = (current.albums + more.albums).distinctBy { it.url },
                            next = more.next,
                            isLoadingMore = false
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _albumSearch.update { it.copy(isLoadingMore = false, next = null) }
                _messages.tryEmit(friendlyError(e))
            }
        }
    }

    // ---- Album pages ----------------------------------------------------------------------

    fun openAlbum(album: AlbumItem) {
        albumJob?.cancel()
        _album.value = AlbumUiState(album)
        albumJob = viewModelScope.launch {
            try {
                val tracks = YtmRepository.albumTracks(album)
                updateAlbum(album.url) { it.copy(tracks = tracks, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateAlbum(album.url) { it.copy(isLoading = false, error = friendlyError(e)) }
            }
        }
    }

    private fun updateAlbum(url: String, change: (AlbumUiState) -> AlbumUiState) {
        _album.update { cur -> if (cur != null && cur.album.url == url) change(cur) else cur }
    }

    fun closeAlbum() {
        albumJob?.cancel()
        _album.value = null
    }

    // ---- Artist pages ---------------------------------------------------------------------

    fun openArtist(credit: String) {
        val name = ArtistFilter.primary(credit)
        if (name.isBlank()) return
        closeAlbum()
        artistJob?.cancel()
        _artist.value = ArtistUiState(name)
        artistJob = viewModelScope.launch {
            try {
                var page = YtmRepository.searchSongs(name)
                var songs = ArtistFilter.byArtist(page.tracks, name)
                var pages = 1
                // Results mix in other artists, so look a little deeper for enough songs
                while (songs.size < 15 && pages < 3) {
                    val next = page.next ?: break
                    // Show what is there already; the flag also holds back scroll paging meanwhile
                    if (songs.isNotEmpty()) {
                        updateArtist(name) { it.copy(tracks = songs, isLoading = false, isLoadingMore = true) }
                    }
                    page = YtmRepository.searchMore(name, next)
                    songs = (songs + ArtistFilter.byArtist(page.tracks, name)).distinctBy { it.url }
                    pages++
                }
                updateArtist(name) {
                    it.copy(tracks = songs, next = page.next, isLoading = false, isLoadingMore = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed deeper look keeps the songs already on screen
                updateArtist(name) {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = if (it.tracks.isEmpty()) friendlyError(e) else null
                    )
                }
            }
        }
    }

    fun loadMoreArtist() {
        val state = _artist.value ?: return
        val page = state.next ?: return
        if (state.isLoading || state.isLoadingMore) return
        val name = state.name
        artistJob = viewModelScope.launch {
            updateArtist(name) { it.copy(isLoadingMore = true) }
            try {
                val more = YtmRepository.searchMore(name, page)
                val songs = ArtistFilter.byArtist(more.tracks, name)
                updateArtist(name) {
                    it.copy(
                        tracks = (it.tracks + songs).distinctBy { t -> t.url },
                        next = more.next,
                        isLoadingMore = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateArtist(name) { it.copy(isLoadingMore = false, next = null) }
                _messages.tryEmit(friendlyError(e))
            }
        }
    }

    /** Called when the artist page's Albums tab is first shown. */
    fun loadArtistAlbums() {
        val state = _artist.value ?: return
        if (state.albumsLoaded || state.albumsLoading) return
        val name = state.name
        viewModelScope.launch {
            updateArtist(name) { it.copy(albumsLoading = true, albumsError = null) }
            try {
                val page = YtmRepository.searchAlbums(name)
                val albums = ArtistFilter.albumsBy(page.albums, name)
                updateArtist(name) { it.copy(albums = albums, albumsLoaded = true, albumsLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateArtist(name) { it.copy(albumsLoading = false, albumsError = friendlyError(e)) }
            }
        }
    }

    /** Changes the open artist page, unless the user has moved on to another one. */
    private fun updateArtist(name: String, change: (ArtistUiState) -> ArtistUiState) {
        _artist.update { current -> if (current != null && current.name == name) change(current) else current }
    }

    fun closeArtist() {
        closeAlbum()
        artistJob?.cancel()
        _artist.value = null
    }

    // ---- Settings and cache -------------------------------------------------------------

    fun setAutoplay(value: Boolean) {
        settings.autoplay = value
        _autoplay.value = value
    }

    fun setSkipVideos(value: Boolean) {
        settings.skipVideos = value
        _skipVideos.value = value
    }

    fun setOfflineSaved(value: Boolean) {
        settings.offlineSaved = value
        _offline.value = value
    }

    fun setSleepTimer(minutes: Int) {
        settings.sleepMinutes = minutes
        _sleepMinutes.value = minutes
    }

    // ---- Queue --------------------------------------------------------------------------

    fun playNext(track: TrackItem) = enqueue(track, next = true)

    fun addToQueue(track: TrackItem) = enqueue(track, next = false)

    private fun enqueue(track: TrackItem, next: Boolean) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            play(listOf(track), 0)
            return
        }
        val index = if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount
        c.addMediaItem(index, track.toMediaItem())
        _messages.tryEmit(if (next) "Playing next." else "Added to queue.")
    }

    fun playQueueItem(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekToDefaultPosition(index)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    fun moveQueueItem(from: Int, to: Int) {
        val c = controller ?: return
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) {
            c.moveMediaItem(from, to)
        }
    }

    fun removeQueueItem(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    /** Reorders the songs after the current one, so the queue screen shows the real order. */
    fun shuffleUpcoming() {
        val c = controller ?: return
        val from = c.currentMediaItemIndex + 1
        val count = c.mediaItemCount
        if (count - from < 2) return
        val shuffled = (from until count).map { c.getMediaItemAt(it).toTrackItem() }.shuffled()
        c.replaceMediaItems(from, count, shuffled.map { it.toMediaItem() })
    }

    /** Off, then repeat all, then repeat one. */
    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // ---- Playback -----------------------------------------------------------------------

    /** Plays one search result; the service then queues similar songs behind it. */
    fun playSearchResult(track: TrackItem) =
        play(listOf(track), 0, Radio(_search.value.lastQuery, track.url, track.title, pending = true))

    fun play(tracks: List<TrackItem>, startIndex: Int, radio: Radio? = null) {
        val c = controller
        if (c == null) {
            _messages.tryEmit("Player is still starting, try again in a moment.")
            return
        }
        if (startIndex !in tracks.indices) return
        stateStore.radio = radio // before the items reach the service
        // Start looking up the stream now: the player would only begin once its queue is set
        val first = tracks[startIndex].url
        viewModelScope.launch(Dispatchers.IO) {
            if (AudioCache.offlineKey(getApplication(), first) == null) {
                runCatching { StreamResolver.resolve(first) }
            }
        }
        c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare() // recover after an error
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
            c.play()
        }
    }

    /** Restarts the song, or goes to the previous one when pressed near the start. */
    fun skipPrevious() {
        controller?.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    private fun currentProgress(): PlaybackProgress {
        val c = controller ?: return PlaybackProgress()
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: (c.mediaMetadata.durationSeconds * 1000)
        return PlaybackProgress(c.currentPosition.coerceAtLeast(0), duration)
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    private fun friendlyError(e: Throwable): String = when (e) {
        is UnknownHostException, is SocketTimeoutException, is ConnectException ->
            "No connection. Check your internet and try again."
        is ReCaptchaException ->
            "YouTube is rate-limiting requests. Try again in a few minutes."
        else -> e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong."
    }

    override fun onCleared() {
        settings.stopObserving(settingsListener)
        // releaseFuture also cleans up when the connection was still pending (no leak)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}
