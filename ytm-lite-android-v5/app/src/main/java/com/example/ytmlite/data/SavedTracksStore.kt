package com.example.ytmlite.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Local library. Disk I/O happens off the main thread, the list lives in memory as a
 * StateFlow, and a damaged entry can never crash the app at startup again.
 */
class SavedTracksStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _tracks = MutableStateFlow<List<TrackItem>>(emptyList())
    val tracks: StateFlow<List<TrackItem>> = _tracks.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock { _tracks.value = parse(prefs.getString(KEY_SAVED_TRACKS, null)) }
    }

    suspend fun toggle(track: TrackItem) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _tracks.value
            val next = if (current.any { it.url == track.url }) {
                current.filterNot { it.url == track.url }
            } else {
                listOf(track) + current
            }
            _tracks.value = next
            prefs.edit().putString(KEY_SAVED_TRACKS, serialize(next)).apply()
        }
    }

    private fun parse(raw: String?): List<TrackItem> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = try {
            JSONArray(raw)
        } catch (e: JSONException) {
            return emptyList()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                val title = obj.optString("title")
                if (url.isBlank() || title.isBlank()) continue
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
    }

    private fun serialize(tracks: List<TrackItem>): String {
        val array = JSONArray()
        tracks.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("url", item.url)
                    put("title", item.title)
                    put("artist", item.artist)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("durationSeconds", item.durationSeconds)
                }
            )
        }
        return array.toString()
    }

    private companion object {
        const val PREFS_NAME = "ytm_lite_library" // unchanged: existing saved tracks keep working
        const val KEY_SAVED_TRACKS = "saved_tracks"
    }
}
