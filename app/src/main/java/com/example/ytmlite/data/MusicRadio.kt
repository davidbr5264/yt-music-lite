package com.example.ytmlite.data

import com.example.ytmlite.YtmApplication
import com.example.ytmlite.network.OkHttpDownloader
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * YouTube Music's own "up next" list. Unlike the youtube.com mix, it labels every entry as a
 * song or a video, and often carries the song version of a video as its "counterpart".
 */
object MusicRadio {

    private const val ENDPOINT = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val CLIENT_VERSION = "1.20261201.01.00"
    private const val TYPE_SONG = "MUSIC_VIDEO_TYPE_ATV"

    private val IMAGE_SIZE = Regex("=w\\d+-h\\d+")
    private val VIDEO_TITLE = Regex(
        "\\b(official\\s+(music\\s+|lyric\\s+)?video|music\\s+video|lyrics?\\s+video|" +
            "video\\s+song|full\\s+video|official\\s+mv|teaser|trailer)\\b",
        RegexOption.IGNORE_CASE
    )

    private val client by lazy {
        YtmApplication.okHttpClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
    }

    /** Title-based guess, for when YouTube Music can't be asked. "Topic" uploads are songs. */
    fun looksLikeVideo(title: String, uploader: String): Boolean =
        !uploader.endsWith(" - Topic") && VIDEO_TITLE.containsMatchIn(title)

    /** Blocking. */
    fun songs(videoId: String): List<TrackItem> {
        val context = JSONObject().put(
            "client",
            JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", CLIENT_VERSION)
                .put("hl", "en")
        )
        val body = JSONObject()
            .put("context", context)
            .put("videoId", videoId)
            .put("playlistId", "RDAMVM$videoId")
            .put("isAudioOnly", true)
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("User-Agent", OkHttpDownloader.WEB_USER_AGENT)
            .header("Origin", "https://music.youtube.com")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return parseSongs(response.body?.string().orEmpty())
        }
    }

    /** Every entry marked as a song, in list order. Videos are dropped. */
    fun parseSongs(json: String): List<TrackItem> {
        val songs = mutableListOf<TrackItem>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("playlistPanelVideoRenderer")
                    if (renderer != null) toSong(renderer)?.let(songs::add)
                    node.keys().forEach { walk(node.opt(it)) }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(JSONObject(json))
        return songs.distinctBy { it.url }
    }

    private fun toSong(item: JSONObject): TrackItem? {
        val type = item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optJSONObject("watchEndpointMusicSupportedConfigs")
            ?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")
        val id = item.optString("videoId")
        val title = runs(item, "title").joinToString("")
        if (type != TYPE_SONG || id.isEmpty() || title.isEmpty()) return null
        return TrackItem(
            url = "https://www.youtube.com/watch?v=$id",
            title = title,
            // The byline reads "Artist • Album • Year"
            artist = runs(item, "longBylineText").joinToString("").substringBefore(" • "),
            thumbnailUrl = thumbnail(item),
            durationSeconds = seconds(runs(item, "lengthText").joinToString(""))
        )
    }

    private fun runs(item: JSONObject, field: String): List<String> {
        val runs = item.optJSONObject(field)?.optJSONArray("runs") ?: return emptyList()
        return List(runs.length()) { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    /** The largest offered, asking the image server for a sharper one where the URL allows. */
    private fun thumbnail(item: JSONObject): String {
        val list = item.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return ""
        val url = list.optJSONObject(list.length() - 1)?.optString("url").orEmpty()
        return url.replace(IMAGE_SIZE, "=w544-h544")
    }

    /** "3:45" or "1:02:03"; 0 if unreadable. */
    private fun seconds(text: String): Long =
        text.split(':').fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: return 0L) }
}
