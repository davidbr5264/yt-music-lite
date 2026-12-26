package com.example.ytmlite.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.components.AddToPlaylistDialog
import com.example.ytmlite.ui.components.MiniPlayerBar
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.screens.AlbumScreen
import com.example.ytmlite.ui.screens.ArtistScreen
import com.example.ytmlite.ui.screens.NowPlayingActions
import com.example.ytmlite.ui.screens.NowPlayingScreen
import com.example.ytmlite.ui.screens.PlaylistDetailScreen
import com.example.ytmlite.ui.screens.PlaylistsScreen
import com.example.ytmlite.ui.screens.QueueScreen
import com.example.ytmlite.ui.screens.SavedScreen
import com.example.ytmlite.ui.screens.SearchScreen
import com.example.ytmlite.ui.screens.SettingsScreen

private enum class Tab { Search, Saved, Playlists, Queue, Settings }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmLiteApp(
    vm: MainViewModel = viewModel(),
    library: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableIntStateOf(Tab.Search.ordinal) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var openPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    /** Songs waiting for the "add to playlist" dialog; null when it is closed. */
    var playlistTarget by remember { mutableStateOf<List<TrackItem>?>(null) }
    val tab = Tab.entries[selectedTab]

    val player by vm.player.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val sleepMinutes by vm.sleepMinutes.collectAsStateWithLifecycle()
    val artist by vm.artist.collectAsStateWithLifecycle()
    val album by vm.album.collectAsStateWithLifecycle()
    val saved by library.saved.collectAsStateWithLifecycle()
    val playlists by library.playlists.collectAsStateWithLifecycle()
    val savedUrls = remember(saved) { saved.orEmpty().mapTo(HashSet()) { it.url } }

    LaunchedEffect(Unit) { vm.messages.collect { snackbarHostState.showSnackbar(it) } }
    LaunchedEffect(Unit) { library.messages.collect { snackbarHostState.showSnackbar(it) } }

    // A playlist deleted while it was open
    LaunchedEffect(playlists, openPlaylistId) {
        val id = openPlaylistId
        val all = playlists
        if (id != null && all != null && all.none { it.id == id }) openPlaylistId = null
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun play(tracks: List<TrackItem>, index: Int, fromSearch: Boolean = false) {
        // Ask for the notification permission in context (first play), not at app start
        if (!askedForNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (fromSearch) vm.playSearchResult(tracks[index]) else vm.play(tracks, index)
    }

    val trackActions = remember(vm, library) {
        TrackActions(
            onToggleSave = library::toggleSaved,
            onPlayNext = vm::playNext,
            onAddToQueue = vm::addToQueue,
            onAddToPlaylist = { playlistTarget = listOf(it) },
            onArtistClick = vm::openArtist
        )
    }

    BackHandler(enabled = nowPlayingOpen) { nowPlayingOpen = false }
    BackHandler(enabled = !nowPlayingOpen && tab == Tab.Playlists && openPlaylistId != null) {
        openPlaylistId = null
    }

    // Registered last, so it wins over the playlist's back handler; Now Playing sits above both
    BackHandler(enabled = artist != null && !nowPlayingOpen) { vm.closeArtist() }
    BackHandler(enabled = album != null && !nowPlayingOpen) { vm.closeAlbum() }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = { TopAppBar(title = { Text("YTM Lite") }) },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column {
                    if (player.title != null) {
                        MiniPlayerBar(
                            title = player.title.orEmpty(),
                            artist = player.artist.orEmpty(),
                            artworkUri = player.artworkUri,
                            isPlaying = player.isPlaying,
                            isBuffering = player.isBuffering,
                            progress = vm.progress,
                            onOpen = { nowPlayingOpen = true },
                            onSeek = vm::seekTo,
                            onSkipPrevious = vm::skipPrevious,
                            onPlayPause = vm::togglePlayPause,
                            onSkipNext = vm::skipNext
                        )
                    }
                    NavigationBar {
                        NavItem(tab == Tab.Search, { selectedTab = Tab.Search.ordinal; vm.closeArtist() }, Icons.Default.Search, "Search")
                        NavItem(tab == Tab.Saved, { selectedTab = Tab.Saved.ordinal; vm.closeArtist() }, Icons.Default.Favorite, "Saved")
                        NavItem(tab == Tab.Playlists, { selectedTab = Tab.Playlists.ordinal; vm.closeArtist() }, Icons.Default.LibraryMusic, "Playlists")
                        NavItem(tab == Tab.Queue, { selectedTab = Tab.Queue.ordinal; vm.closeArtist() }, Icons.AutoMirrored.Filled.QueueMusic, "Queue")
                        NavItem(tab == Tab.Settings, { selectedTab = Tab.Settings.ordinal; vm.closeArtist() }, Icons.Default.Settings, "Settings")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
            ) {
                val openArtist = artist
                val openAlbum = album
                if (openAlbum != null) {
                    AlbumScreen(
                        state = openAlbum,
                        savedUrls = savedUrls,
                        actions = trackActions,
                        onBack = vm::closeAlbum,
                        onPlay = { tracks, index -> play(tracks, index) },
                        onSaveAsPlaylist = { library.createPlaylist(openAlbum.album.title, openAlbum.tracks) }
                    )
                } else if (openArtist != null) {
                    ArtistScreen(
                        state = openArtist,
                        savedUrls = savedUrls,
                        actions = trackActions,
                        vm = vm,
                        onBack = vm::closeArtist,
                        onPlay = { tracks, index -> play(tracks, index) }
                    )
                } else when (tab) {
                    Tab.Search -> SearchScreen(
                        vm = vm,
                        savedUrls = savedUrls,
                        actions = trackActions,
                        onPlay = { index -> play(vm.search.value.results, index, fromSearch = true) }
                    )

                    Tab.Saved -> SavedScreen(
                        saved = saved,
                        savedUrls = savedUrls,
                        actions = trackActions,
                        onPlay = { tracks, index -> play(tracks, index) }
                    )

                    Tab.Playlists -> {
                        val openId = openPlaylistId
                        if (openId == null) {
                            PlaylistsScreen(
                                playlists = playlists,
                                library = library,
                                onOpen = { openPlaylistId = it.id },
                                onPlay = { tracks -> play(tracks, 0) }
                            )
                        } else {
                            PlaylistDetailScreen(
                                playlist = playlists?.firstOrNull { it.id == openId },
                                playlistId = openId,
                                library = library,
                                savedUrls = savedUrls,
                                actions = trackActions,
                                onBack = { openPlaylistId = null },
                                onPlay = { tracks, index -> play(tracks, index) }
                            )
                        }
                    }

                    Tab.Queue -> QueueScreen(vm, library)
                    Tab.Settings -> SettingsScreen(vm, library)
                }
            }
        }

        AnimatedVisibility(
            visible = nowPlayingOpen && player.title != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            NowPlayingScreen(
                player = player,
                progress = vm.progress,
                isSaved = player.track?.url in savedUrls,
                sleepMinutes = sleepMinutes,
                upNext = queue.getOrNull(player.currentIndex + 1),
                actions = NowPlayingActions(
                    onClose = { nowPlayingOpen = false },
                    onToggleSave = library::toggleSaved,
                    onAddToPlaylist = { playlistTarget = listOf(it) },
                    onSeek = vm::seekTo,
                    onPrevious = vm::skipPrevious,
                    onPlayPause = vm::togglePlayPause,
                    onNext = vm::skipNext,
                    onShuffleUpcoming = vm::shuffleUpcoming,
                    onCycleRepeat = vm::cycleRepeat,
                    onSleepTimer = vm::setSleepTimer,
                    onOpenQueue = {
                        selectedTab = Tab.Queue.ordinal
                        nowPlayingOpen = false
                    },
                    onOpenArtist = {
                        nowPlayingOpen = false
                        vm.openArtist(it)
                    }
                )
            )
        }
    }

    playlistTarget?.let { songs ->
        AddToPlaylistDialog(
            songCount = songs.size,
            playlists = playlists.orEmpty(),
            onPick = {
                library.addToPlaylist(it, songs)
                playlistTarget = null
            },
            onCreate = { name ->
                library.createPlaylist(name, songs)
                playlistTarget = null
            },
            onDismiss = { playlistTarget = null }
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label) }
    )
}
