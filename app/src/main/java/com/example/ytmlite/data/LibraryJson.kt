package com.example.ytmlite.data

import com.example.ytmlite.player.StreamResolverPatterns
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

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

    fun export(tracks: List<TrackItem>): String =
        JSONObject().put("app", "ytm-lite").put("version", 1).put("tracks", toArray(tracks))
            .toString(2)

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

    /** Existing entries keep their order; new ones are added after them. */
    fun merge(current: List<TrackItem>, imported: List<TrackItem>): List<TrackItem> =
        (current + imported).distinctBy { it.url }
}
