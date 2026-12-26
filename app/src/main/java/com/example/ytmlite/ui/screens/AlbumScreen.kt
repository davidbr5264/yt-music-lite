package com.example.ytmlite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.AlbumUiState
import com.example.ytmlite.ui.components.Artwork
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.components.TrackList

/** One album: its songs in order, with Play, Shuffle and Save as playlist. */
@Composable
internal fun AlbumScreen(
    state: AlbumUiState,
    savedUrls: Set<String>,
    actions: TrackActions,
    onBack: () -> Unit,
    onPlay: (tracks: List<TrackItem>, index: Int) -> Unit,
    onSaveAsPlaylist: () -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = state.album.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (state.tracks.isEmpty() && !state.isLoading && state.error == null) {
            EmptyHint("No songs found in this album.")
        } else {
            TrackList(
                tracks = state.tracks,
                savedUrls = savedUrls,
                actions = actions,
                onTrackClick = { index -> onPlay(state.tracks, index) },
                header = { AlbumHeader(state, actions.onArtistClick, onPlay, onSaveAsPlaylist) }
            )
        }
    }
}

@Composable
private fun AlbumHeader(
    state: AlbumUiState,
    onArtistClick: (String) -> Unit,
    onPlay: (List<TrackItem>, Int) -> Unit,
    onSaveAsPlaylist: () -> Unit
) {
    val album = state.album
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(album.thumbnailUrl, Modifier.size(96.dp), corner = 12.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(enabled = album.artist.isNotBlank()) { onArtistClick(album.artist) }
                        .padding(vertical = 3.dp)
                )
                if (state.tracks.isNotEmpty()) {
                    val minutes = state.tracks.sumOf { it.durationSeconds } / 60
                    Text(
                        text = "${state.tracks.size} songs \u2022 $minutes min",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (state.tracks.isNotEmpty()) {
            PlayShuffleRow(
                onPlay = { onPlay(state.tracks, 0) },
                onShuffle = { onPlay(state.tracks.shuffled(), 0) }
            )
            TextButton(onClick = onSaveAsPlaylist) { Text("Save as playlist") }
        }
    }
}
