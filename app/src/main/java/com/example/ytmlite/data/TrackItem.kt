package com.example.ytmlite.data

/** A song as the app stores and shows it. Plain Kotlin: no Android or extractor types. */
data class TrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)
