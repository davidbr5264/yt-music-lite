package com.example.ytmlite.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.formatTime

/** "Artist • 3:45", where tapping the artist opens their page. */
@Composable
internal fun TrackSubtitle(track: TrackItem, onArtistClick: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .clickable(enabled = track.artist.isNotBlank()) { onArtistClick(track.artist) }
                .padding(vertical = 3.dp)
        )
        if (track.durationSeconds > 0) {
            Text(
                text = " \u2022 ${formatTime(track.durationSeconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
