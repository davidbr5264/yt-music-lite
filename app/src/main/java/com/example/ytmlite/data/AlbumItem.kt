package com.example.ytmlite.data

/** An album from a YouTube Music search. Its songs are fetched when the album is opened. */
data class AlbumItem(
    /** The album's playlist link. */
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String
)
