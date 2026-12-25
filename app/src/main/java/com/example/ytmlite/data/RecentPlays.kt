package com.example.ytmlite.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException

/**
 * Listening history, newest first. One instance per process, because the player service
 * writes it and the screen reads it.
 */
object RecentPlays {
    private const val MAX = 50

    private val _tracks = MutableStateFlow<List<TrackItem>>(emptyList())
    val tracks: StateFlow<List<TrackItem>> = _tracks.asStateFlow()

    private var loaded = false

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("ytm_history", Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        _tracks.value = try {
            LibraryJson.fromArray(JSONArray(prefs(context).getString("tracks", null) ?: return))
        } catch (e: JSONException) {
            emptyList()
        }
    }

    @Synchronized
    fun record(context: Context, track: TrackItem) {
        load(context)
        val next = (listOf(track) + _tracks.value.filter { it.url != track.url }).take(MAX)
        _tracks.value = next
        prefs(context).edit().putString("tracks", LibraryJson.toArray(next).toString()).apply()
    }

    @Synchronized
    fun clear(context: Context) {
        loaded = true
        _tracks.value = emptyList()
        prefs(context).edit().clear().apply()
    }
}
