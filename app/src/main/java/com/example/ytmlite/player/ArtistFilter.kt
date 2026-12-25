package com.example.ytmlite.player

import com.example.ytmlite.data.TrackItem

/** Helps build an artist page out of song search results. */
object ArtistFilter {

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

    private fun compact(text: String) = TitleFilter.normalize(text).replace(" ", "")
}
