package com.example.ytmlite.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.ytmlite.data.TrackItem
import kotlinx.coroutines.flow.Flow

/** An abstract class rather than an interface, so the @Transaction methods can have bodies. */
@Dao
abstract class LibraryDao {

    // ---- Saved songs --------------------------------------------------------------------

    @Query("SELECT * FROM saved_tracks ORDER BY addedAt DESC")
    abstract fun observeSaved(): Flow<List<SavedTrackEntity>>

    @Query("SELECT * FROM saved_tracks ORDER BY addedAt DESC")
    abstract suspend fun allSaved(): List<SavedTrackEntity>

    @Query("SELECT MIN(addedAt) FROM saved_tracks")
    abstract suspend fun oldestSavedAt(): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertSaved(track: SavedTrackEntity): Long

    /** Row id per song, or -1 for one that was already saved. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertSavedAll(tracks: List<SavedTrackEntity>): List<Long>

    @Query("DELETE FROM saved_tracks WHERE url = :url")
    abstract suspend fun deleteSaved(url: String): Int

    /** Returns true if the song is saved afterwards. */
    @Transaction
    open suspend fun toggleSaved(track: TrackItem, now: Long): Boolean =
        if (deleteSaved(track.url) > 0) {
            false
        } else {
            insertSaved(track.toSavedEntity(now))
            true
        }

    /** New songs go after the existing ones, in the order given. Returns how many were new. */
    @Transaction
    open suspend fun mergeSaved(tracks: List<TrackItem>, now: Long): Int {
        if (tracks.isEmpty()) return 0
        val base = oldestSavedAt() ?: now
        val rows = insertSavedAll(tracks.mapIndexed { i, t -> t.toSavedEntity(base - 1 - i) })
        return rows.count { it != -1L }
    }

    // ---- Playlists ----------------------------------------------------------------------

    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt,
               (SELECT COUNT(*) FROM playlist_entries e WHERE e.playlistId = p.id) AS trackCount,
               (SELECT e.thumbnailUrl FROM playlist_entries e
                 WHERE e.playlistId = p.id ORDER BY e.position LIMIT 1) AS coverUrl
        FROM playlists p
        ORDER BY p.createdAt DESC
        """
    )
    abstract fun observePlaylists(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlist_entries WHERE playlistId = :id ORDER BY position")
    abstract fun observeEntries(id: Long): Flow<List<PlaylistEntryEntity>>

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    abstract suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_entries ORDER BY playlistId, position")
    abstract suspend fun allEntries(): List<PlaylistEntryEntity>

    @Query("SELECT * FROM playlists WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun findPlaylist(name: String): PlaylistEntity?

    @Insert
    abstract suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertEntry(entry: PlaylistEntryEntity): Long

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_entries WHERE playlistId = :id")
    abstract suspend fun lastPosition(id: Long): Int

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    abstract suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :id AND url = :url")
    abstract suspend fun removeEntry(id: Long, url: String)

    @Query("UPDATE playlist_entries SET position = :position WHERE playlistId = :id AND url = :url")
    abstract suspend fun setPosition(id: Long, url: String, position: Int)

    /** Appends the songs that are not in the playlist yet. Returns how many were added. */
    @Transaction
    open suspend fun addToPlaylist(id: Long, tracks: List<TrackItem>): Int {
        var position = lastPosition(id) + 1
        var added = 0
        for (track in tracks.distinctBy { it.url }) {
            if (insertEntry(track.toEntry(id, position)) != -1L) {
                position++
                added++
            }
        }
        return added
    }

    @Transaction
    open suspend fun createPlaylist(name: String, tracks: List<TrackItem>, now: Long): Long {
        val id = insertPlaylist(PlaylistEntity(name = name, createdAt = now))
        addToPlaylist(id, tracks)
        return id
    }

    /** Writes the order given by [urls] (the playlist's songs in their new order). */
    @Transaction
    open suspend fun reorder(id: Long, urls: List<String>) {
        urls.forEachIndexed { index, url -> setPosition(id, url, index) }
    }
}
