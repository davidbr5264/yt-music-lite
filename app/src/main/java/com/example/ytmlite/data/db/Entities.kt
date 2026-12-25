package com.example.ytmlite.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.ytmlite.data.TrackItem

/** A saved ("liked") song. Newest [addedAt] is listed first. */
@Entity(tableName = "saved_tracks")
data class SavedTrackEntity(
    @PrimaryKey val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long,
    val addedAt: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

/**
 * A song inside a playlist. The song's details are copied in, so a playlist keeps working
 * when the song is un-saved. A song can appear in a playlist once.
 */
@Entity(
    tableName = "playlist_entries",
    primaryKeys = ["playlistId", "url"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["playlistId", "position"])]
)
data class PlaylistEntryEntity(
    val playlistId: Long,
    val url: String,
    val position: Int,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)

/** One row of the playlist overview. */
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val trackCount: Int,
    val coverUrl: String?
)

fun SavedTrackEntity.toTrack() = TrackItem(url, title, artist, thumbnailUrl, durationSeconds)

fun TrackItem.toSavedEntity(addedAt: Long) =
    SavedTrackEntity(url, title, artist, thumbnailUrl, durationSeconds, addedAt)

fun PlaylistEntryEntity.toTrack() = TrackItem(url, title, artist, thumbnailUrl, durationSeconds)

fun TrackItem.toEntry(playlistId: Long, position: Int) =
    PlaylistEntryEntity(playlistId, url, position, title, artist, thumbnailUrl, durationSeconds)
