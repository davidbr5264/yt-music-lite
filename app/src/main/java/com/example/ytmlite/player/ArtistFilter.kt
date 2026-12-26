package com.example.ytmlite.player

import com.example.ytmlite.data.AlbumItem
import com.example.ytmlite.data.TrackItem

/** Helps build an artist page out of song search results. */
object ArtistFilter {
    private val TOPIC_SUFFIX = Regex("\\s*-\\s*Topic\\s*$", RegexOption.IGNORE_CASE)


    /** The first credited artist: "A, B" and "A feat. B" both give "A". */
    fun primary(credit: String): String =
        credit.substringBefore(", ").substringBefore(" feat").substringBefore(" ft.").trim()

    /**
     * Songs credited to [name]. A search for an artist also returns songs that merely
     * mention the name, and songs of other artists.
     */
    fun byArtist(tracks: List<TrackItem>, name: String): List<TrackItem> {
        val wanted = compact(name)
        if (wanted.length < 2) return tracks
        return tracks.filter { compact(it.artist).contains(wanted) }
    }

    /** Albums credited to [name], from an album search that also returns unrelated ones. */
    fun albumsBy(albums: List<AlbumItem>, name: String): List<AlbumItem> {
        val wanted = compact(name)
        if (wanted.length < 2) return albums
        return albums.filter { compact(it.artist).contains(wanted) }
    }

    /** YouTube names generated artist channels "Artist - Topic"; [fallback] if nothing is left. */
    fun displayName(raw: String?, fallback: String): String =
        raw.orEmpty().replace(TOPIC_SUFFIX, "").trim().ifBlank { fallback }

    private fun compact(text: String) = TitleFilter.normalize(text).replace(" ", "")
}
