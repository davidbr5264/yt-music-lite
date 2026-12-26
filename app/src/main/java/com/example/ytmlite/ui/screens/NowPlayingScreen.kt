package com.example.ytmlite.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.ytmlite.data.Settings
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.PlaybackProgress
import com.example.ytmlite.ui.PlayerUiState
import com.example.ytmlite.ui.SLEEP_OPTIONS
import com.example.ytmlite.ui.components.Artwork
import com.example.ytmlite.ui.components.SeekBar
import com.example.ytmlite.ui.sleepLabel
import kotlinx.coroutines.flow.StateFlow

/** Everything the screen can do, so the call site stays readable. */
internal class NowPlayingActions(
    val onClose: () -> Unit,
    val onToggleSave: (TrackItem) -> Unit,
    val onAddToPlaylist: (TrackItem) -> Unit,
    val onSeek: (Long) -> Unit,
    val onPrevious: () -> Unit,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onShuffleUpcoming: () -> Unit,
    val onCycleRepeat: () -> Unit,
    val onSleepTimer: (Int) -> Unit,
    val onOpenQueue: () -> Unit,
    val onOpenArtist: (String) -> Unit = {}
)

/** Full-screen player. Drawn over the rest of the app; the back button or arrow closes it. */
@Composable
internal fun NowPlayingScreen(
    player: PlayerUiState,
    progress: StateFlow<PlaybackProgress>,
    isSaved: Boolean,
    sleepMinutes: Int,
    upNext: TrackItem?,
    actions: NowPlayingActions
) {
    // The queue was cleared while this was open
    LaunchedEffect(player.title) { if (player.title == null) actions.onClose() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = actions.onClose) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Close now playing")
                }
                Text(
                    "Now playing",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                // Keeps the title centred: same width as the close button
                Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.height(16.dp))
            Artwork(
                url = player.artworkUri?.toString(),
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f),
                corner = 20.dp
            )

            Spacer(Modifier.height(24.dp))
            Text(
                player.title.orEmpty(),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                player.artist.orEmpty(),
                modifier = Modifier
                    .clickable(enabled = !player.artist.isNullOrBlank()) {
                        actions.onOpenArtist(player.artist.orEmpty())
                    }
                    .padding(vertical = 4.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (player.qualityLabel.isNotEmpty()) {
                Text(
                    player.qualityLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(16.dp))
            SeekBar(progress, actions.onSeek, modifier = Modifier)

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = actions.onShuffleUpcoming) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Shuffle up next")
                }
                IconButton(onClick = actions.onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(36.dp))
                }
                // Stays tappable while buffering (tap = pause); the spinner shows progress
                FilledIconButton(onClick = actions.onPlayPause, modifier = Modifier.size(72.dp)) {
                    if (player.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (player.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                IconButton(onClick = actions.onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = actions.onCycleRepeat) {
                    val (icon, label) = when (player.repeatMode) {
                        Player.REPEAT_MODE_ALL -> Icons.Default.Repeat to "Repeat all"
                        Player.REPEAT_MODE_ONE -> Icons.Default.RepeatOne to "Repeat one"
                        else -> Icons.Default.Repeat to "Repeat off"
                    }
                    Icon(
                        icon,
                        contentDescription = label,
                        tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val track = player.track
                IconButton(onClick = { track?.let(actions.onToggleSave) }, enabled = track != null) {
                    Icon(
                        imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isSaved) "Remove from saved" else "Save track",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { track?.let(actions.onAddToPlaylist) }, enabled = track != null) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to playlist")
                }
                SleepTimerButton(sleepMinutes, actions.onSleepTimer)
                IconButton(onClick = actions.onOpenQueue) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Open queue")
                }
            }

            if (sleepMinutes != Settings.SLEEP_OFF) {
                Text(
                    sleepLabel(sleepMinutes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (upNext != null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Up next: ${upNext.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SleepTimerButton(sleepMinutes: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Default.Bedtime,
                contentDescription = sleepLabel(sleepMinutes),
                tint = if (sleepMinutes == Settings.SLEEP_OFF) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SLEEP_OPTIONS.forEach { option ->
                DropdownMenuItem(text = { Text(sleepLabel(option)) }, onClick = {
                    open = false
                    onSelect(option)
                })
            }
        }
    }
}
