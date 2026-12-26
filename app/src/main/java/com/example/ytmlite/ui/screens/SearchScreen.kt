package com.example.ytmlite.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytmlite.ui.AlbumSearchUiState
import com.example.ytmlite.ui.MainViewModel
import com.example.ytmlite.ui.SearchKind
import com.example.ytmlite.ui.components.AlbumList
import com.example.ytmlite.ui.components.EmptyHint
import com.example.ytmlite.ui.components.SuggestionPanel
import com.example.ytmlite.ui.components.TrackActions
import com.example.ytmlite.ui.components.TrackList

@Composable
internal fun SearchScreen(
    vm: MainViewModel,
    savedUrls: Set<String>,
    actions: TrackActions,
    onPlay: (index: Int) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val search by vm.search.collectAsStateWithLifecycle()
    val albumSearch by vm.albumSearch.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    var focused by remember { mutableStateOf(false) }

    Column {
        OutlinedTextField(
            value = vm.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            placeholder = {
                Text(if (vm.searchKind == SearchKind.Albums) "Search albums on YouTube Music..." else "Search songs on YouTube Music...")
            },
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = {
                    focusManager.clearFocus()
                    vm.search()
                }) {
                    Icon(Icons.Default.Search, contentDescription = "Run search")
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focusManager.clearFocus()
                vm.search()
            })
        )

        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = vm.searchKind == SearchKind.Songs,
                onClick = { vm.selectSearchKind(SearchKind.Songs) },
                label = { Text("Songs") }
            )
            FilterChip(
                selected = vm.searchKind == SearchKind.Albums,
                onClick = { vm.selectSearchKind(SearchKind.Albums) },
                label = { Text("Albums") }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (focused) {
            SuggestionPanel(
                query = vm.query,
                history = history,
                suggestions = suggestions,
                onPick = {
                    focusManager.clearFocus()
                    vm.searchFor(it)
                },
                onRemove = vm::removeHistory,
                onClear = vm::clearHistory
            )
        } else if (vm.searchKind == SearchKind.Albums) {
            AlbumResults(albumSearch, vm)
        } else {
        if (search.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
        }

        search.error?.let { err ->
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (search.results.isEmpty() && !search.isLoading &&
            search.error == null && search.lastQuery.isNotEmpty()
        ) {
            EmptyHint("No songs found for \"${search.lastQuery}\".")
        } else {
            TrackList(
                tracks = search.results,
                savedUrls = savedUrls,
                actions = actions,
                hasMore = search.hasMore,
                isLoadingMore = search.isLoadingMore,
                onLoadMore = vm::loadMore,
                onTrackClick = onPlay
            )
        }
        }
    }
}

@Composable
private fun AlbumResults(state: AlbumSearchUiState, vm: MainViewModel) {
    if (state.isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
    }
    state.error?.let { err ->
        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(8.dp))
    }
    if (state.albums.isEmpty() && !state.isLoading && state.error == null && state.lastQuery.isNotEmpty()) {
        EmptyHint("No albums found for \"${state.lastQuery}\".")
    } else {
        AlbumList(
            albums = state.albums,
            onAlbumClick = vm::openAlbum,
            hasMore = state.next != null,
            isLoadingMore = state.isLoadingMore,
            onLoadMore = vm::loadMoreAlbums
        )
    }
}
