package com.example.ytmlite.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.ui.formatSubtitle

/** What a row can do. Grouped so screens pass one object instead of six lambdas. */
internal class TrackActions(
    val onToggleSave: (TrackItem) -> Unit,
    val onPlayNext: (TrackItem) -> Unit,
    val onAddToQueue: (TrackItem) -> Unit,
    val onAddToPlaylist: (TrackItem) -> Unit
)

@Composable
internal fun TrackList(
    tracks: List<TrackItem>,
    savedUrls: Set<String>,
    actions: TrackActions,
    onTrackClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    /** Extra menu entries for one row, such as "Remove from playlist". */
    extraMenu: (index: Int, track: TrackItem) -> MenuItems = { _, _ -> emptyList() },
    header: (@Composable () -> Unit)? = null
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
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        if (header != null) item(key = "header", contentType = "header") { header() }
        itemsIndexed(tracks, key = { _, item -> item.url }, contentType = { _, _ -> "track" }) { index, track ->
            TrackRow(
                track = track,
                isSaved = track.url in savedUrls,
                actions = actions,
                extraMenu = extraMenu(index, track),
                onClick = { onTrackClick(index) }
            )
        }
        if (isLoadingMore) {
            item(key = "loading_more", contentType = "loading") {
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
    actions: TrackActions,
    extraMenu: MenuItems,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(track.thumbnailUrl, Modifier.size(52.dp), corner = 8.dp)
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
        IconButton(onClick = { actions.onToggleSave(track) }) {
            Icon(
                imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (isSaved) "Remove from saved" else "Save track",
                tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OverflowMenu(
            listOf(
                "Play next" to { actions.onPlayNext(track) },
                "Add to queue" to { actions.onAddToQueue(track) },
                "Add to playlist\u2026" to { actions.onAddToPlaylist(track) }
            ) + extraMenu
        )
    }
}

/** Album art with a neutral placeholder; [url] may be blank. */
@Composable
internal fun Artwork(url: String?, modifier: Modifier, corner: androidx.compose.ui.unit.Dp = 8.dp) {
    AsyncImage(
        model = url?.ifBlank { null },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}
