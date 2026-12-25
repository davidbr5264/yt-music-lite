package com.example.ytmlite.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONException

class SearchHistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("ytm_history", Context.MODE_PRIVATE)

    fun load(): List<String> = try {
        val array = JSONArray(prefs.getString("searches", null) ?: "[]")
        List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }.take(SearchHistory.MAX)
    } catch (e: JSONException) {
        emptyList()
    }

    fun save(history: List<String>) {
        prefs.edit().putString("searches", JSONArray(history).toString()).apply()
    }
}
