package com.example.ytmlite.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONException

data class SavedPlayback(val queue: List<TrackItem>, val index: Int, val positionMs: Long)

/** Queue and position. The queue is written only when it changes, the position often. */
class PlaybackStateStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ytm_playback", Context.MODE_PRIVATE)

    fun saveQueue(queue: List<TrackItem>) {
        prefs.edit().putString("queue", LibraryJson.toArray(queue).toString()).apply()
    }

    fun savePosition(index: Int, positionMs: Long) {
        prefs.edit().putInt("index", index).putLong("position", positionMs).apply()
    }

    fun load(): SavedPlayback? {
        val queue = try {
            LibraryJson.fromArray(JSONArray(prefs.getString("queue", null) ?: return null))
        } catch (e: JSONException) {
            return null
        }
        if (queue.isEmpty()) return null
        val index = prefs.getInt("index", 0)
        return if (index in queue.indices) {
            SavedPlayback(queue, index, prefs.getLong("position", 0L).coerceAtLeast(0L))
        } else {
            SavedPlayback(queue, 0, 0L)
        }
    }
}
