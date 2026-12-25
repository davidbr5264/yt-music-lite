package com.example.ytmlite.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.components.TrackList

/** [saved] is null while the library is still loading. */
@Composable
internal fun SavedScreen(
    saved: List<TrackItem>?,
    savedUrls: Set<String>,
    actions: TrackActions,
    onPlay: (tracks: List<TrackItem>, index: Int) -> Unit
) {
    when {
        saved == null -> Unit
        saved.isEmpty() -> EmptyHint("No saved songs yet. Tap the heart icon on any track.")
        else -> TrackList(
            tracks = saved,
            savedUrls = savedUrls,
            actions = actions,
            onTrackClick = { index -> onPlay(saved, index) },
            header = {
                PlayShuffleRow(
                    onPlay = { onPlay(saved, 0) },
                    onShuffle = { onPlay(saved.shuffled(), 0) }
                )
            }
        )
    }
}

@Composable
internal fun PlayShuffleRow(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(onClick = onPlay) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Text("Play")
        }
        OutlinedButton(onClick = onShuffle) {
            Icon(Icons.Default.Shuffle, contentDescription = null)
            Text("Shuffle")
        }
    }
}
