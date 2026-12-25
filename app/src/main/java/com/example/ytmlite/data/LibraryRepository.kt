package com.example.ytmlite.data

import android.content.Context
import androidx.room.withTransaction
import com.example.ytmlite.data.db.AppDatabase
import com.example.ytmlite.data.db.PlaylistSummary
import com.example.ytmlite.data.db.toSavedEntity
import com.example.ytmlite.data.db.toTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

data class ImportResult(val newSongs: Int, val newPlaylists: Int, val updatedPlaylists: Int)

/** The local library: saved songs and playlists, stored in Room. */
class LibraryRepository(private val context: Context) {

    private val db: AppDatabase by lazy { AppDatabase.create(context) }
    private val dao get() = db.library()
    private val migrationLock = Mutex()

    val saved: Flow<List<TrackItem>> get() = dao.observeSaved().map { rows -> rows.map { it.toTrack() } }

    val playlists: Flow<List<PlaylistSummary>> get() = dao.observePlaylists()

    fun playlistTracks(id: Long): Flow<List<TrackItem>> =
        dao.observeEntries(id).map { rows -> rows.map { it.toTrack() } }

    /** Returns true if the song is saved afterwards. */
    suspend fun toggleSaved(track: TrackItem): Boolean =
        dao.toggleSaved(track, System.currentTimeMillis())

    /** Returns the new playlist's id, or null if [name] is empty. */
    suspend fun createPlaylist(name: String, tracks: List<TrackItem> = emptyList()): Long? {
        val clean = PlaylistRules.cleanName(name) ?: return null
        return dao.createPlaylist(clean, tracks, System.currentTimeMillis())
    }

    suspend fun renamePlaylist(id: Long, name: String) {
        PlaylistRules.cleanName(name)?.let { dao.renamePlaylist(id, it) }
    }

    suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)

    /** Returns how many songs were new to the playlist. */
    suspend fun addToPlaylist(id: Long, tracks: List<TrackItem>): Int = dao.addToPlaylist(id, tracks)

    suspend fun removeFromPlaylist(id: Long, url: String) = dao.removeEntry(id, url)

    suspend fun reorderPlaylist(id: Long, urls: List<String>) = dao.reorder(id, urls)

    suspend fun snapshot(): LibraryBackup = db.withTransaction {
        val entries = dao.allEntries().groupBy { it.playlistId }
        LibraryBackup(
            tracks = dao.allSaved().map { it.toTrack() },
            playlists = dao.allPlaylists().map { playlist ->
                PlaylistBackup(playlist.name, entries[playlist.id].orEmpty().map { it.toTrack() })
            }
        )
    }

    /** Adds what is new: saved songs after the existing ones, playlists merged by name. */
    suspend fun importBackup(backup: LibraryBackup): ImportResult = db.withTransaction {
        val now = System.currentTimeMillis()
        val newSongs = dao.mergeSaved(backup.tracks, now)
        var created = 0
        var updated = 0
        for (playlist in backup.playlists) {
            val existing = dao.findPlaylist(playlist.name)
            if (existing == null) {
                dao.createPlaylist(playlist.name, playlist.tracks, now)
                created++
            } else if (dao.addToPlaylist(existing.id, playlist.tracks) > 0) {
                updated++
            }
        }
        ImportResult(newSongs, created, updated)
    }

    /**
     * One-time move of the library from SharedPreferences (versions before 1.9) into Room.
     * The old JSON is left in place as a safety copy; the flag keeps it from running twice.
     */
    suspend fun ensureMigrated() = migrationLock.withLock {
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_MIGRATED, false)) return@withContext
            val legacy = try {
                prefs.getString(LEGACY_KEY, null)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { LibraryJson.fromArray(JSONArray(it)) }
                    .orEmpty()
            } catch (e: JSONException) {
                emptyList()
            }
            // The old list was newest first: keep that order
            val now = System.currentTimeMillis()
            dao.insertSavedAll(legacy.mapIndexed { i, t -> t.toSavedEntity(now - i) })
            prefs.edit().putBoolean(KEY_MIGRATED, true).commit()
        }
    }

    private companion object {
        const val LEGACY_PREFS = "ytm_lite_library"
        const val LEGACY_KEY = "saved_tracks"
        const val KEY_MIGRATED = "migrated_to_room"
    }
}
