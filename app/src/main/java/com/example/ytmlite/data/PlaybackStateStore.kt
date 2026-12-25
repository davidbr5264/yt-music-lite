package com.example.ytmlite.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONException

data class SavedPlayback(val queue: List<TrackItem>, val index: Int, val positionMs: Long)

/** A queue started from search. [pending] until similar songs have been added. */
data class Radio(val query: String, val seedUrl: String, val seedTitle: String, val pending: Boolean)

/** Queue and position, in separate files because the position is written every few seconds. */
class PlaybackStateStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ytm_playback", Context.MODE_PRIVATE)

    // A separate small file: every write rewrites the whole file, queue included
    private val positionPrefs = context.applicationContext
        .getSharedPreferences("ytm_position", Context.MODE_PRIVATE)

    fun saveQueue(queue: List<TrackItem>) {
        prefs.edit().putString("queue", LibraryJson.toArray(queue).toString()).apply()
    }

    fun savePosition(index: Int, positionMs: Long) {
        positionPrefs.edit().putInt("index", index).putLong("position", positionMs).apply()
    }

    var radio: Radio?
        get() {
            val seed = prefs.getString("radio_seed", null) ?: return null
            return Radio(
                query = prefs.getString("radio_query", "").orEmpty(),
                seedUrl = seed,
                seedTitle = prefs.getString("radio_title", "").orEmpty(),
                pending = prefs.getBoolean("radio_pending", false)
            )
        }
        set(value) {
            prefs.edit()
                .putString("radio_query", value?.query)
                .putString("radio_seed", value?.seedUrl)
                .putString("radio_title", value?.seedTitle)
                .putBoolean("radio_pending", value?.pending == true)
                .apply()
        }

    fun load(): SavedPlayback? {
        val queue = try {
            LibraryJson.fromArray(JSONArray(prefs.getString("queue", null) ?: return null))
        } catch (e: JSONException) {
            return null
        }
        if (queue.isEmpty()) return null
        // Before 1.5 the position was stored next to the queue
        val source = if (positionPrefs.contains("index")) positionPrefs else prefs
        val index = source.getInt("index", 0)
        return if (index in queue.indices) {
            SavedPlayback(queue, index, source.getLong("position", 0L).coerceAtLeast(0L))
        } else {
            SavedPlayback(queue, 0, 0L)
        }
    }
}
