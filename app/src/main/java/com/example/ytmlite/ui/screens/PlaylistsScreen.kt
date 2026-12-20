package com.example.ytmlite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.data.db.PlaylistSummary
import com.example.ytmlite.ui.LibraryViewModel
import com.example.ytmlite.ui.components.Artwork
import com.example.ytmlite.ui.components.ConfirmDialog
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.NameDialog
import com.example.ytmlite.ui.components.OverflowMenu
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.components.TrackList

private fun songs(count: Int) = if (count == 1) "1 song" else "$count songs"

/** All playlists. [playlists] is null while the library is still loading. */
@Composable
internal fun PlaylistsScreen(
    playlists: List<PlaylistSummary>?,
    library: LibraryViewModel,
    onOpen: (PlaylistSummary) -> Unit,
    onPlay: (tracks: List<TrackItem>) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PlaylistSummary?>(null) }
    var deleting by remember { mutableStateOf<PlaylistSummary?>(null) }

    Column {
        FilledTonalButton(onClick = { creating = true }, modifier = Modifier.padding(vertical = 4.dp)) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("New playlist")
        }
        when {
            playlists == null -> Unit
            playlists.isEmpty() -> EmptyHint("No playlists yet. Create one, or use \u201CAdd to playlist\u201D on a song.")
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpen(playlist) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(playlist.coverUrl, Modifier.size(52.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                playlist.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                songs(playlist.trackCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OverflowMenu(
                            listOf(
                                "Rename" to { renaming = playlist },
                                "Delete" to { deleting = playlist }
                            )
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onConfirm = { name ->
                library.createPlaylist(name)
                creating = false
            },
            onDismiss = { creating = false }
        )
    }
    renaming?.let { playlist ->
        NameDialog(
            title = "Rename playlist",
            confirmLabel = "Rename",
            initial = playlist.name,
            onConfirm = { name ->
                library.renamePlaylist(playlist.id, name)
                renaming = null
            },
            onDismiss = { renaming = null }
        )
    }
    deleting?.let { playlist ->
        ConfirmDialog(
            title = "Delete playlist?",
            message = "\u201C${playlist.name}\u201D will be deleted. The songs stay in your library.",
            confirmLabel = "Delete",
            onConfirm = {
                library.deletePlaylist(playlist)
                deleting = null
            },
            onDismiss = { deleting = null }
        )
    }
}

/** One playlist: play, shuffle, reorder and remove songs. */
@Composable
internal fun PlaylistDetailScreen(
    playlist: PlaylistSummary?,
    playlistId: Long,
    library: LibraryViewModel,
    savedUrls: Set<String>,
    actions: TrackActions,
    onBack: () -> Unit,
    onPlay: (tracks: List<TrackItem>, index: Int) -> Unit
) {
    val tracksFlow = remember(playlistId) { library.playlistTracks(playlistId) }
    val tracks by tracksFlow.collectAsStateWithLifecycle(initialValue = null)
    var renaming by remember { mutableStateOf(false) }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to playlists")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    playlist?.name.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    songs(tracks?.size ?: playlist?.trackCount ?: 0),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (playlist != null) OverflowMenu(listOf("Rename" to { renaming = true }))
        }

        val current = tracks
        when {
            current == null -> Unit
            current.isEmpty() -> EmptyHint("This playlist is empty. Use \u201CAdd to playlist\u201D on a song.")
            else -> TrackList(
                tracks = current,
                savedUrls = savedUrls,
                actions = actions,
                onTrackClick = { index -> onPlay(current, index) },
                header = {
                    PlayShuffleRow(
                        onPlay = { onPlay(current, 0) },
                        onShuffle = { onPlay(current.shuffled(), 0) }
                    )
                },
                extraMenu = { index, track ->
                    buildList {
                        if (index > 0) add("Move up" to { library.moveInPlaylist(playlistId, current, index, index - 1) })
                        if (index < current.lastIndex) {
                            add("Move down" to { library.moveInPlaylist(playlistId, current, index, index + 1) })
                        }
                        add("Remove from playlist" to { library.removeFromPlaylist(playlistId, track.url) })
                    }
                }
            )
        }
    }

    if (renaming && playlist != null) {
        NameDialog(
            title = "Rename playlist",
            confirmLabel = "Rename",
            initial = playlist.name,
            onConfirm = { name ->
                library.renamePlaylist(playlist.id, name)
                renaming = false
            },
            onDismiss = { renaming = false }
        )
    }
}
