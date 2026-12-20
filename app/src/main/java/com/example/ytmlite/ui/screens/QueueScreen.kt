package com.example.ytmlite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.media3.common.Player
import com.example.ytmlite.ui.LibraryViewModel
import com.example.ytmlite.ui.MainViewModel
import com.example.ytmlite.ui.SLEEP_OPTIONS
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.NameDialog
import com.example.ytmlite.ui.components.OverflowMenu
import com.example.ytmlite.ui.formatSubtitle
import com.example.ytmlite.ui.sleepLabel

@Composable
internal fun QueueScreen(vm: MainViewModel, library: LibraryViewModel) {
    val queue by vm.queue.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val sleep by vm.sleepMinutes.collectAsStateWithLifecycle()
    var savingAsPlaylist by remember { mutableStateOf(false) }

    if (queue.isEmpty()) {
        EmptyHint("The queue is empty. Play a song to start one.")
        return
    }

    Column {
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
                    SLEEP_OPTIONS.forEach { option ->
                        DropdownMenuItem(text = { Text(sleepLabel(option)) }, onClick = {
                            sleepMenu = false
                            vm.setSleepTimer(option)
                        })
                    }
                }
            }
        }
        TextButton(onClick = { savingAsPlaylist = true }) { Text("Save queue as playlist") }

        val listState = rememberLazyListState()
        // Open the list at the song that is playing
        LaunchedEffect(Unit) { listState.scrollToItem(player.currentIndex.coerceAtLeast(0)) }

        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            // No keys: the same song may be queued twice
            itemsIndexed(queue, contentType = { _, _ -> "track" }) { index, track ->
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

    if (savingAsPlaylist) {
        NameDialog(
            title = "Save queue as playlist",
            confirmLabel = "Save",
            onConfirm = { name ->
                library.createPlaylist(name, queue)
                savingAsPlaylist = false
            },
            onDismiss = { savingAsPlaylist = false }
        )
    }
}
