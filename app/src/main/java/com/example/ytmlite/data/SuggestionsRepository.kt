package com.example.ytmlite.data

import android.content.Context
import com.example.ytmlite.player.CacheKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

/**
 * "Suggested for you": songs similar to a few recent plays. The result is kept for a few
 * hours, as long as the plays it was based on are the same, so opening the app costs nothing.
 */
class SuggestionsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ytm_suggestions", Context.MODE_PRIVATE)

    suspend fun load(
        history: List<TrackItem>,
        savedUrls: Set<String>,
        songsOnly: Boolean,
        force: Boolean
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        val seeds = SuggestionLogic.pickSeeds(history)
        val signature = seeds.joinToString(",") { CacheKeys.videoId(it.url) } +
            if (songsOnly) "|songs" else ""
        val excludeUrls = history.mapTo(HashSet()) { it.url } + savedUrls
        val excludeTitles = SuggestionLogic.titlesOf(history)
        fun filtered(list: List<TrackItem>) =
            SuggestionLogic.mix(listOf(list), excludeUrls, excludeTitles, LIMIT)

        val cached = if (prefs.getString("signature", null) == signature) readCache() else emptyList()
        val age = System.currentTimeMillis() - prefs.getLong("at", 0L)
        if (!force && cached.isNotEmpty() && age in 0 until MAX_AGE_MS) return@withContext filtered(cached)

        val results = coroutineScope {
            seeds.map { seed ->
                async { runCatching { YtmRepository.relatedSongs(seed.url, songsOnly) } }
            }.awaitAll()
        }
        val lists = results.mapNotNull { it.getOrNull() }
        if (lists.isEmpty()) {
            // Offline or blocked: an older list is better than an error
            if (cached.isEmpty()) results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
            return@withContext filtered(cached)
        }
        val mixed = SuggestionLogic.mix(lists, excludeUrls, excludeTitles, LIMIT)
        prefs.edit()
            .putString("signature", signature)
            .putLong("at", System.currentTimeMillis())
            .putString("tracks", LibraryJson.toArray(mixed).toString())
            .apply()
        mixed
    }

    fun clear() = prefs.edit().clear().apply()

    private fun readCache(): List<TrackItem> {
        val raw = prefs.getString("tracks", null) ?: return emptyList()
        return try {
            LibraryJson.fromArray(JSONArray(raw))
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private companion object {
        const val LIMIT = 30
        const val MAX_AGE_MS = 6 * 60 * 60_000L
    }
}
