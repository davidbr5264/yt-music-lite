package com.example.ytmlite.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeMusicSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem

data class TrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)

object YtmRepository {

    private const val PREFS_NAME = "ytm_lite_library"
    private const val KEY_SAVED_TRACKS = "saved_tracks"

    suspend fun searchSongs(query: String): List<TrackItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val extractor = ServiceList.YouTube.getSearchExtractor(
            trimmed,
            listOf(YoutubeMusicSearchQueryHandlerFactory.MUSIC_SONGS),
            ""
        )
        extractor.fetchPage()

        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                val bestThumb = item.thumbnails
                    .maxByOrNull { it.width }
                    ?.url
                    .orEmpty()
                TrackItem(
                    url = item.url,
                    title = item.name.orEmpty(),
                    artist = item.uploaderName.orEmpty(),
                    thumbnailUrl = bestThumb,
                    durationSeconds = item.duration
                )
            }
    }

    /**
     * Resolves a fresh googlevideo.com audio stream URL on demand.
     */
    fun resolveAudioStreamUrlBlocking(trackUrl: String): String {
        val extractor = ServiceList.YouTube.getStreamExtractor(trackUrl)
        extractor.fetchPage()

        val bestAudio = extractor.audioStreams
            .maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("No audio streams found for $trackUrl")

        return bestAudio.content
    }

    fun getSavedTracks(context: Context): List<TrackItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_TRACKS, "[]") ?: "[]"
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    TrackItem(
                        url = obj.getString("url"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        thumbnailUrl = obj.optString("thumbnailUrl", ""),
                        durationSeconds = obj.optLong("durationSeconds", 0L)
                    )
                )
            }
        }
    }

    fun toggleSavedTrack(context: Context, track: TrackItem): List<TrackItem> {
        val current = getSavedTracks(context).toMutableList()
        val existingIndex = current.indexOfFirst { it.url == track.url }
        if (existingIndex >= 0) {
            current.removeAt(existingIndex)
        } else {
            current.add(0, track)
        }

        val array = JSONArray()
        current.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("url", item.url)
                    put("title", item.title)
                    put("artist", item.artist)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("durationSeconds", item.durationSeconds)
                }
            )
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_TRACKS, array.toString())
            .apply()

        return current
    }
}
