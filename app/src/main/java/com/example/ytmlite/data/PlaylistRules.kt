package com.example.ytmlite.data

/** Pure helpers for playlists, kept free of Android so they can be unit tested. */
object PlaylistRules {
    const val MAX_NAME_LENGTH = 60

    /** Trimmed and shortened name, or null if nothing is left. */
    fun cleanName(raw: String): String? =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH).trim().ifEmpty { null }

    /** [list] with the item at [from] moved to [to]; unchanged if either index is invalid. */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
}
