package com.example.ytmlite.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytmlite.ui.PlaybackProgress
import com.example.ytmlite.ui.formatTime
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun SeekBar(
    progress: StateFlow<PlaybackProgress>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp)
) {
    val state by progress.collectAsStateWithLifecycle()
    var dragging by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.coerceAtLeast(0)
    val position = dragging ?: state.positionMs.coerceIn(0, duration).toFloat()

    Row(
        modifier = modifier.fillMaxWidth(),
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
