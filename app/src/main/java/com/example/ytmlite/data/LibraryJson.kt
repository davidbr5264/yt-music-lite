package com.example.ytmlite.data

import com.example.ytmlite.player.StreamResolverPatterns
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class PlaylistBackup(val name: String, val tracks: List<TrackItem>)

/** Everything an export file holds. Files from before playlists existed have none. */
data class LibraryBackup(val tracks: List<TrackItem>, val playlists: List<PlaylistBackup>)

/** JSON form of track lists: saved library, persisted queue and export files. */
object LibraryJson {

    fun toArray(tracks: List<TrackItem>): JSONArray {
        val array = JSONArray()
        tracks.forEach {
            array.put(
                JSONObject()
                    .put("url", it.url)
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("thumbnailUrl", it.thumbnailUrl)
                    .put("durationSeconds", it.durationSeconds)
            )
        }
        return array
    }

    /** Damaged or non-YouTube entries are skipped. */
    fun fromArray(array: JSONArray): List<TrackItem> = buildList {
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url")
            val title = obj.optString("title")
            if (title.isBlank() || !StreamResolverPatterns.isWatchUrl(url)) continue
            add(
                TrackItem(
                    url = url,
                    title = title,
                    artist = obj.optString("artist"),
                    thumbnailUrl = obj.optString("thumbnailUrl"),
                    durationSeconds = obj.optLong("durationSeconds", 0L)
                )
            )
        }
    }.distinctBy { it.url }

    /** Version 2 adds playlists; version 1 readers ignore the extra key. */
    fun export(tracks: List<TrackItem>, playlists: List<PlaylistBackup> = emptyList()): String {
        val lists = JSONArray()
        playlists.forEach {
            lists.put(JSONObject().put("name", it.name).put("tracks", toArray(it.tracks)))
        }
        return JSONObject()
            .put("app", "ytm-lite")
            .put("version", 2)
            .put("tracks", toArray(tracks))
            .put("playlists", lists)
            .toString(2)
    }

    /** Accepts an export file or a bare array. Returns null if it is neither. */
    fun parseImport(text: String): List<TrackItem>? = try {
        val trimmed = text.trim().removePrefix("\uFEFF")
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).getJSONArray("tracks")
        }
        fromArray(array)
    } catch (e: JSONException) {
        null
    }

    /** Like [parseImport], and also reads playlists. Null if the text is not a library file. */
    fun parseBackup(text: String): LibraryBackup? = try {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.startsWith("[")) {
            LibraryBackup(fromArray(JSONArray(trimmed)), emptyList())
        } else {
            val root = JSONObject(trimmed)
            val tracks = root.optJSONArray("tracks")
            val lists = root.optJSONArray("playlists")
            if (tracks == null && lists == null) {
                null
            } else {
                LibraryBackup(
                    tracks = tracks?.let(::fromArray).orEmpty(),
                    playlists = lists?.let(::playlistsFrom).orEmpty()
                )
            }
        }
    } catch (e: JSONException) {
        null
    }

    private fun playlistsFrom(array: JSONArray): List<PlaylistBackup> = buildList {
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = PlaylistRules.cleanName(obj.optString("name")) ?: continue
            add(PlaylistBackup(name, obj.optJSONArray("tracks")?.let(::fromArray).orEmpty()))
        }
    }

    /** Existing entries keep their order; new ones are added after them. */
    fun merge(current: List<TrackItem>, imported: List<TrackItem>): List<TrackItem> =
        (current + imported).distinctBy { it.url }
}
