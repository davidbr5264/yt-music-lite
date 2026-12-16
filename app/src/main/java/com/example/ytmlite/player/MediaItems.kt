package com.example.ytmlite.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.ytmlite.data.TrackItem

private const val EXTRA_DURATION = "durationSeconds"

fun TrackItem.toMediaItem(quality: AudioQuality? = null): MediaItem =
    MediaItem.Builder()
        .setMediaId(url)
        .setUri(url)
        .setCustomCacheKey(quality?.let { CacheKeys.of(url, it) })
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .setExtras(Bundle().apply { putLong(EXTRA_DURATION, durationSeconds) })
                .build()
        )
        .build()

fun MediaItem.toTrackItem() = TrackItem(
    url = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
    thumbnailUrl = mediaMetadata.artworkUri?.toString().orEmpty(),
    durationSeconds = mediaMetadata.durationSeconds
)

val MediaMetadata.durationSeconds: Long get() = extras?.getLong(EXTRA_DURATION) ?: 0L
