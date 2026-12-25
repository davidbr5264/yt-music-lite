package com.example.ytmlite.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.LibraryJson
import com.example.ytmlite.data.PlaylistRules
import com.example.ytmlite.data.TrackItem
import com.example.ytmlite.data.db.PlaylistSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Saved songs, playlists and library backup. Playback lives in [MainViewModel]. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as YtmApplication).library

    /** Null until the database has answered, so the UI can tell "loading" from "empty". */
    val saved: StateFlow<List<TrackItem>?> = repo.saved.asState()
    val playlists: StateFlow<List<PlaylistSummary>?> = repo.playlists.asState()

    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private fun <T> Flow<T>.asState(): StateFlow<T?> =
        stateIn<T?>(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Make sure the old SharedPreferences library is in Room before anyone reads it
        viewModelScope.launch { repo.ensureMigrated() }
    }

    /** Cold flow of one playlist's songs, in playlist order. */
    fun playlistTracks(id: Long): Flow<List<TrackItem>> = repo.playlistTracks(id)

    // ---- Saved songs --------------------------------------------------------------------

    fun toggleSaved(track: TrackItem) {
        viewModelScope.launch { repo.toggleSaved(track) }
    }

    // ---- Playlists ----------------------------------------------------------------------

    /** Creates a playlist, optionally filled with [tracks]. */
    fun createPlaylist(name: String, tracks: List<TrackItem> = emptyList()) {
        viewModelScope.launch {
            val clean = PlaylistRules.cleanName(name)
            if (clean == null) {
                _messages.tryEmit("Give the playlist a name.")
                return@launch
            }
            repo.createPlaylist(clean, tracks)
            _messages.tryEmit(
                if (tracks.isEmpty()) "Created \u201C$clean\u201D." else "Created \u201C$clean\u201D with ${tracks.size} songs."
            )
        }
    }

    fun addToPlaylist(playlist: PlaylistSummary, tracks: List<TrackItem>) {
        viewModelScope.launch {
            val added = repo.addToPlaylist(playlist.id, tracks)
            _messages.tryEmit(
                when {
                    added == 0 && tracks.size == 1 -> "Already in \u201C${playlist.name}\u201D."
                    added == 0 -> "Those songs are already in \u201C${playlist.name}\u201D."
                    else -> "Added $added to \u201C${playlist.name}\u201D."
                }
            )
        }
    }

    fun renamePlaylist(id: Long, name: String) {
        viewModelScope.launch { repo.renamePlaylist(id, name) }
    }

    fun deletePlaylist(playlist: PlaylistSummary) {
        viewModelScope.launch {
            repo.deletePlaylist(playlist.id)
            _messages.tryEmit("Deleted \u201C${playlist.name}\u201D.")
        }
    }

    fun removeFromPlaylist(id: Long, url: String) {
        viewModelScope.launch { repo.removeFromPlaylist(id, url) }
    }

    /** Moves a song inside a playlist; [current] is the list as the screen shows it. */
    fun moveInPlaylist(id: Long, current: List<TrackItem>, from: Int, to: Int) {
        val reordered = PlaylistRules.moved(current, from, to)
        if (reordered === current) return
        viewModelScope.launch { repo.reorderPlaylist(id, reordered.map { it.url }) }
    }

    // ---- Backup -------------------------------------------------------------------------

    fun exportLibrary(uri: Uri) {
        viewModelScope.launch {
            val backup = repo.snapshot()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!
                        .use {
                            val playlists = backup.playlists
                            it.write(LibraryJson.export(backup.tracks, playlists).toByteArray())
                        }
                }.isSuccess
            }
            _messages.tryEmit(
                if (ok) "Exported ${backup.tracks.size} songs and ${backup.playlists.size} playlists."
                else "Export failed."
            )
        }
    }

    fun importLibrary(uri: Uri) {
        viewModelScope.launch {
            val backup = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
                        // Guard against picking a huge unrelated file
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            require(out.size() <= MAX_IMPORT_BYTES)
                        }
                        LibraryJson.parseBackup(out.toString("UTF-8"))
                    }
                }.getOrNull()
            }
            if (backup == null) {
                _messages.tryEmit("That file isn't a YTM Lite library.")
                return@launch
            }
            val result = repo.importBackup(backup)
            _messages.tryEmit(
                "Imported ${result.newSongs} new songs" +
                    when {
                        result.newPlaylists > 0 -> " and ${result.newPlaylists} playlists."
                        result.updatedPlaylists > 0 -> " and updated ${result.updatedPlaylists} playlists."
                        else -> "."
                    }
            )
        }
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    }
}
