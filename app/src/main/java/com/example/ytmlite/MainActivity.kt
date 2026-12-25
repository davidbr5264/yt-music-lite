package com.example.ytmlite

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import com.example.ytmlite.data.Settings as AppSettings
import androidx.media3.common.Player
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.MainViewModel
import com.example.ytmlite.ui.PlaybackProgress
import com.example.ytmlite.player.AudioCache
import com.example.ytmlite.player.AudioQuality
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipPrevious
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

private const val TAB_HOME = 4

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            YtmTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    YtmLiteApp()
                }
            }
        }
    }
}

@Composable
private fun YtmTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmLiteApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }

    val search by vm.search.collectAsStateWithLifecycle()
    val savedTracks by vm.savedTracks.collectAsStateWithLifecycle()
    val streamInfo by vm.streamInfo.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val savedUrls = remember(savedTracks) { savedTracks.mapTo(HashSet()) { it.url } }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbarHostState.showSnackbar(it) }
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

    Scaffold(
        topBar = { TopAppBar(title = { Text("YTM Lite") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                if (player.title != null) {
                    MiniPlayerBar(
                        title = player.title.orEmpty(),
                        artist = listOfNotNull(player.artist?.ifBlank { null }, streamInfo).joinToString(" • "),
                        artworkUri = player.artworkUri,
                        isPlaying = player.isPlaying,
                        isBuffering = player.isBuffering,
                        progress = vm.progress,
                        onSeek = vm::seekTo,
                        onSkipPrevious = vm::skipPrevious,
                        onPlayPause = vm::togglePlayPause,
                        onSkipNext = vm::skipNext
                    )
                }
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == TAB_HOME,
                        onClick = { selectedTab = TAB_HOME },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        label = { Text("Search") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Favorite, contentDescription = "Saved") },
                        label = { Text("Saved (${savedTracks.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                        label = { Text("Queue") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            if (selectedTab == TAB_HOME) {
                HomeScreen(vm, savedUrls) { tracks, index -> play(tracks, index) }
            } else if (selectedTab == 0) {
                OutlinedTextField(
                    value = vm.query,
                    onValueChange = { vm.query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search songs on YouTube Music...") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            vm.search()
                        }) {
                            Icon(Icons.Default.Search, contentDescription = "Run search")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        focusManager.clearFocus()
                        vm.search()
                    })
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (search.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(8.dp))
                }

                search.error?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (search.results.isEmpty() && !search.isLoading &&
                    search.error == null && search.lastQuery.isNotEmpty()
                ) {
                    EmptyHint("No songs found for \"${search.lastQuery}\".")
                } else {
                    TrackList(
                        tracks = search.results,
                        savedUrls = savedUrls,
                        hasMore = search.hasMore,
                        isLoadingMore = search.isLoadingMore,
                        onLoadMore = vm::loadMore,
                        onTrackClick = { index -> play(search.results, index, fromSearch = true) },
                        onToggleSave = vm::toggleSaved,
                        onPlayNext = vm::playNext,
                        onAddToQueue = vm::addToQueue
                    )
                }
            } else if (selectedTab == 3) {
                QueueScreen(vm)
            } else if (selectedTab == 2) {
                SettingsScreen(vm)
            } else {
                if (savedTracks.isEmpty()) {
                    EmptyHint("No saved songs yet. Tap the heart icon on any track.")
                } else {
                    TrackList(
                        tracks = savedTracks,
                        savedUrls = savedUrls,
                        hasMore = false,
                        isLoadingMore = false,
                        onLoadMore = {},
                        onTrackClick = { index -> play(savedTracks, index) },
                        onToggleSave = vm::toggleSaved,
                        onPlayNext = vm::playNext,
                        onAddToQueue = vm::addToQueue
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun TrackList(
    tracks: List<TrackItem>,
    savedUrls: Set<String>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onToggleSave: (TrackItem) -> Unit,
    onPlayNext: (TrackItem) -> Unit,
    onAddToQueue: (TrackItem) -> Unit
) {
    val listState = rememberLazyListState()

    // Infinite scroll: ask for the next page when the last few rows come into view
    val nearEnd by remember(tracks, hasMore) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            hasMore && tracks.isNotEmpty() && lastVisible >= tracks.size - 4
        }
    }
    LaunchedEffect(nearEnd, tracks.size) {
        if (nearEnd) onLoadMore()
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        itemsIndexed(tracks, key = { _, item -> item.url }) { index, track ->
            TrackRow(
                track = track,
                isSaved = track.url in savedUrls,
                onClick = { onTrackClick(index) },
                onToggleSave = { onToggleSave(track) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) }
            )
        }
        if (isLoadingMore) {
            item(key = "loading_more") {
                Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: TrackItem,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = track.thumbnailUrl.ifBlank { null },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatSubtitle(track.artist, track.durationSeconds),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = { onToggleSave() }) {
            Icon(
                imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (isSaved) "Remove from saved" else "Save track",
                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OverflowMenu(
            listOf(
                "Play next" to { onPlayNext() },
                "Add to queue" to { onAddToQueue() }
            )
        )
    }
}

@Composable
private fun SectionTitle(text: String, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
private fun HomeScreen(
    vm: MainViewModel,
    savedUrls: Set<String>,
    onPlay: (List<TrackItem>, Int) -> Unit
) {
    val recent by vm.recent.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshSuggestions() }

    if (recent.isEmpty()) {
        EmptyHint("Play a few songs and suggestions based on them will show up here.")
        return
    }
    val lastPlayed = remember(recent) { recent.take(5) }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item(key = "recent_title") { SectionTitle("Recently played") }
        itemsIndexed(lastPlayed, key = { _, t -> "r:" + t.url }) { index, track ->
            TrackRow(
                track = track,
                isSaved = track.url in savedUrls,
                onClick = { onPlay(lastPlayed, index) },
                onToggleSave = { vm.toggleSaved(track) },
                onPlayNext = { vm.playNext(track) },
                onAddToQueue = { vm.addToQueue(track) }
            )
        }
        item(key = "suggested_title") {
            SectionTitle("Suggested for you") {
                IconButton(onClick = { vm.refreshSuggestions(force = true) }, enabled = !home.isLoading) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh suggestions")
                }
            }
        }
        if (home.isLoading) {
            item(key = "suggested_loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        home.error?.let { err ->
            item(key = "suggested_error") {
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        itemsIndexed(home.suggestions, key = { _, t -> "s:" + t.url }) { index, track ->
            TrackRow(
                track = track,
                isSaved = track.url in savedUrls,
                onClick = { onPlay(home.suggestions, index) },
                onToggleSave = { vm.toggleSaved(track) },
                onPlayNext = { vm.playNext(track) },
                onAddToQueue = { vm.addToQueue(track) }
            )
        }
    }
}

@Composable
private fun MiniPlayerBar(
    title: String,
    artist: String,
    artworkUri: Uri?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    progress: StateFlow<PlaybackProgress>,
    onSeek: (Long) -> Unit,
    onSkipPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp
    ) {
        Column {
        SeekBar(progress, onSeek)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onSkipPrevious) {
                Icon(imageVector = Icons.Default.SkipPrevious, contentDescription = "Previous")
            }
            // Play/pause stays tappable while buffering (tap = pause); spinner shows progress
            IconButton(onClick = onPlayPause) {
                if (isBuffering) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play"
                    )
                }
            }
            IconButton(onClick = onSkipNext) {
                Icon(imageVector = Icons.Default.SkipNext, contentDescription = "Next")
            }
        }
        }
    }
}

@Composable
private fun SeekBar(progress: StateFlow<PlaybackProgress>, onSeek: (Long) -> Unit) {
    val state by progress.collectAsStateWithLifecycle()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)
    val position = dragging ?: state.positionMs.coerceIn(0, duration).toFloat()

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(formatTime(position.toLong() / 1000), style = MaterialTheme.typography.labelSmall)
        Slider(
            value = position,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek(it.toLong()) }
                dragging = null
            },
            valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
            enabled = duration > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
        )
        Text(formatTime(duration / 1000), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SettingsScreen(vm: MainViewModel) {
    val quality by vm.quality.collectAsStateWithLifecycle()
    val cacheBytes by vm.cacheBytes.collectAsStateWithLifecycle()
    val autoplay by vm.autoplay.collectAsStateWithLifecycle()
    val skipVideos by vm.skipVideos.collectAsStateWithLifecycle()
    val offlineSaved by vm.offlineSaved.collectAsStateWithLifecycle()
    val offlineStatus by vm.offlineStatus.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshCacheSize() }

    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(vm::exportLibrary) }
    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(vm::importLibrary) }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Audio quality", style = MaterialTheme.typography.titleMedium)
        AudioQuality.values().forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = option == quality, onClick = { vm.setQuality(option) })
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = option == quality, onClick = null)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(option.label)
                    Text(option.description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Applies from the next song.", style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(24.dp))
        Text("Playback", style = MaterialTheme.typography.titleMedium)
        SwitchRow("Autoplay related songs when the queue ends", autoplay, vm::setAutoplay)
        SwitchRow("Skip music videos in related songs", skipVideos, vm::setSkipVideos)
        Text(
            "Affects songs added from now on. Songs you pick yourself always play.",
            style = MaterialTheme.typography.bodySmall
        )
        SwitchRow("Keep saved songs offline", offlineSaved, vm::setOfflineSaved)
        Text(
            offlineStatus.ifEmpty { "Downloads use data and storage. Turning this off deletes them." },
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(Modifier.height(24.dp))
        Text("Audio cache", style = MaterialTheme.typography.titleMedium)
        Text(
            "${cacheBytes / (1024 * 1024)} MB of ${AudioCache.MAX_BYTES / (1024 * 1024)} MB used",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = vm::clearCache) { Text("Clear cache") }

        Spacer(Modifier.height(24.dp))
        Text("Listening history", style = MaterialTheme.typography.titleMedium)
        Text("Used for the suggestions on the home screen.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = vm::clearHistory) { Text("Clear history") }

        Spacer(Modifier.height(24.dp))
        Text("Library", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { exporter.launch("ytm-lite-library.json") }) { Text("Export") }
            OutlinedButton(onClick = {
                // Some file managers label .json files as plain text or binary
                importer.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            }) { Text("Import") }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun OverflowMenu(actions: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "More options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    action()
                })
            }
        }
    }
}

@Composable
private fun QueueScreen(vm: MainViewModel) {
    val queue by vm.queue.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val sleep by vm.sleepMinutes.collectAsStateWithLifecycle()

    if (queue.isEmpty()) {
        EmptyHint("The queue is empty. Play a song to start one.")
        return
    }

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = vm::shuffleUpcoming) { Text("Shuffle") }
        TextButton(onClick = vm::cycleRepeat) {
            Text(
                when (player.repeatMode) {
                    Player.REPEAT_MODE_ALL -> "Repeat: all"
                    Player.REPEAT_MODE_ONE -> "Repeat: one"
                    else -> "Repeat: off"
                }
            )
        }
        var sleepMenu by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { sleepMenu = true }) { Text(sleepLabel(sleep)) }
            DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                listOf(AppSettings.SLEEP_OFF, 15, 30, 45, 60, AppSettings.END_OF_SONG).forEach { option ->
                    DropdownMenuItem(text = { Text(sleepLabel(option)) }, onClick = {
                        sleepMenu = false
                        vm.setSleepTimer(option)
                    })
                }
            }
        }
    }

    val listState = rememberLazyListState()
    // Open the list at the song that is playing
    LaunchedEffect(Unit) { listState.scrollToItem(player.currentIndex.coerceAtLeast(0)) }

    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        // No keys: the same song may be queued twice
        itemsIndexed(queue) { index, track ->
            val current = index == player.currentIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { vm.playQueueItem(index) }
                    .padding(vertical = 4.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        formatSubtitle(track.artist, track.durationSeconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OverflowMenu(
                    listOf(
                        "Move up" to { vm.moveQueueItem(index, index - 1) },
                        "Move down" to { vm.moveQueueItem(index, index + 1) },
                        "Remove" to { vm.removeQueueItem(index) }
                    )
                )
            }
        }
    }
}

private fun sleepLabel(minutes: Int): String = when (minutes) {
    AppSettings.SLEEP_OFF -> "Sleep: off"
    AppSettings.END_OF_SONG -> "Sleep: end of song"
    else -> "Sleep: $minutes min"
}

private fun formatTime(totalSeconds: Long): String =
    String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60, totalSeconds % 60)

private fun formatSubtitle(artist: String, durationSeconds: Long): String {
    if (durationSeconds <= 0) return artist
    val mins = durationSeconds / 60
    val secs = durationSeconds % 60
    return String.format(Locale.ROOT, "%s • %d:%02d", artist, mins, secs)
}
