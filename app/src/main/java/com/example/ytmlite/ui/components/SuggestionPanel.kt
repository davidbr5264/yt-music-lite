package com.example.ytmlite.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ytmlite.data.SearchHistory

/** Shown while the search box is focused: recent searches, or suggestions while typing. */
@Composable
internal fun SuggestionPanel(
    query: String,
    history: List<String>,
    suggestions: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit
) {
    val typed = query.trim()
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        if (typed.isEmpty()) {
            if (history.isEmpty()) {
                item {
                    Text(
                        "Your recent searches will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent searches", style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = onClear) { Text("Clear") }
                    }
                }
                items(history) { SuggestionRow(it, true, onPick, onRemove) }
            }
        } else {
            val rows = SearchHistory.merge(SearchHistory.matching(history, typed), suggestions)
            items(rows) { text ->
                SuggestionRow(text, history.any { it.equals(text, ignoreCase = true) }, onPick, onRemove)
            }
        }
    }
}

@Composable
private fun SuggestionRow(
    text: String,
    fromHistory: Boolean,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(text) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (fromHistory) Icons.Default.History else Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
        )
        if (fromHistory) {
            IconButton(onClick = { onRemove(text) }) {
                Icon(Icons.Default.Close, contentDescription = "Remove from history")
            }
        }
    }
}
