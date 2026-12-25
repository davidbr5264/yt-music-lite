package com.example.ytmlite.data

/** List handling for recent searches and the suggestions shown while typing. */
object SearchHistory {
    const val MAX = 15

    /** Newest first, without duplicates (ignoring case). */
    fun add(history: List<String>, query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return history
        return (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
    }

    fun remove(history: List<String>, query: String): List<String> =
        history.filterNot { it.equals(query, ignoreCase = true) }

    /** Earlier searches that contain what is being typed, excluding an exact repeat. */
    fun matching(history: List<String>, typed: String, limit: Int = 3): List<String> {
        val t = typed.trim()
        return history.filter { it.contains(t, ignoreCase = true) && !it.equals(t, ignoreCase = true) }
            .take(limit)
    }

    /** Own history first, then YouTube's suggestions, without repeats. */
    fun merge(own: List<String>, suggestions: List<String>, limit: Int = 8): List<String> =
        (own + suggestions).distinctBy { it.lowercase() }.take(limit)
}
