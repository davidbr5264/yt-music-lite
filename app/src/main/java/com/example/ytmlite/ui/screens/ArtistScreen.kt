package com.example.ytmlite.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.ArtistUiState
import com.example.ytmlite.ui.MainViewModel
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.components.TrackList

/** An artist's songs, found by searching for the name and keeping songs credited to them. */
@Composable
internal fun ArtistScreen(
    state: ArtistUiState,
    savedUrls: Set<String>,
    actions: TrackActions,
    vm: MainViewModel,
    onBack: () -> Unit,
    onPlay: (tracks: List<TrackItem>, index: Int) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = state.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (state.tracks.isEmpty() && !state.isLoading && state.error == null) {
            EmptyHint("No songs found for ${state.name}.")
        } else {
            TrackList(
                tracks = state.tracks,
                savedUrls = savedUrls,
                actions = actions,
                onTrackClick = { index -> onPlay(state.tracks, index) },
                hasMore = state.next != null,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = vm::loadMoreArtist,
                header = {
                    if (state.tracks.isNotEmpty()) {
                        PlayShuffleRow(
                            onPlay = { onPlay(state.tracks, 0) },
                            onShuffle = { onPlay(state.tracks.shuffled(), 0) }
                        )
                    }
                }
            )
        }
    }
}
