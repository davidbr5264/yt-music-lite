package com.example.ytmlite.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class TrackItem(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val durationSeconds: Long
)

/**
 * Thrown (as an [IOException], so ExoPlayer's retry/error handling understands it)
 * when a stream URL cannot be resolved.
 */
class StreamResolveException(
    message: String,
    cause: Throwable? = null,
    /** YouTube answered "Sign in to confirm you're not a bot" (every track will fail the same way). */
    val botCheck: Boolean = false
) : IOException(message, cause)

object YtmRepository {

    private const val TAG = "YtmRepository"
    private const val PREFS_NAME = "ytm_lite_library"
    private const val KEY_SAVED_TRACKS = "saved_tracks"

    // ---------------------------------------------------------------- search

    suspend fun searchSongs(query: String): List<TrackItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val extractor = ServiceList.YouTube.getSearchExtractor(
            trimmed,
            listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
            ""
        )
        extractor.fetchPage()

        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .filter { it.url.isNotBlank() }
            .map { item ->
                TrackItem(
                    url = item.url,
                    title = item.name.orEmpty(),
                    artist = item.uploaderName.orEmpty(),
                    thumbnailUrl = pickThumbnail(item.thumbnails),
                    durationSeconds = item.duration
                )
            }
            // LazyColumn uses url as key; duplicates would crash it.
            .distinctBy { it.url }
    }

    /** Smallest image that is still sharp at 52dp; falls back to the largest available. */
    private fun pickThumbnail(images: List<Image>): String {
        val target = 200
        val best = images.filter { it.width >= target }.minByOrNull { it.width }
            ?: images.maxByOrNull { it.width }
        return best?.url.orEmpty()
    }

    // ------------------------------------------------------ stream resolving

    private val _playbackIssue = MutableStateFlow<String?>(null)

    /** Human-readable reason playback is failing, shown in the UI; null when healthy. */
    val playbackIssue: StateFlow<String?> = _playbackIssue.asStateFlow()

    fun reportIssue(message: String?) {
        _playbackIssue.value = message
    }

    private fun looksLikeBotCheck(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.take(6).any {
            it.javaClass.simpleName.contains("NotBot", ignoreCase = true) ||
                it.message?.contains("not a bot", ignoreCase = true) == true
        }

    private class CachedStream(val url: String, val expiresAtMs: Long)

    private const val MAX_CACHED = 32
    private const val DEFAULT_TTL_MS = 20 * 60_000L
    private const val EXPIRY_MARGIN_MS = 5 * 60_000L

    private val streamCache = object : LinkedHashMap<String, CachedStream>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStream>?) =
            size > MAX_CACHED
    }
    private val locks = ConcurrentHashMap<String, Any>()

    fun isYoutubeWatchUri(uri: Uri): Boolean {
        val host = uri.host?.lowercase() ?: return false
        return when (host) {
            "youtu.be" -> true
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" ->
                uri.path?.startsWith("/watch") == true
            else -> false
        }
    }

    private fun cached(trackUrl: String): String? = synchronized(streamCache) {
        val hit = streamCache[trackUrl] ?: return null
        if (System.currentTimeMillis() < hit.expiresAtMs) hit.url else {
            streamCache.remove(trackUrl); null
        }
    }

    /** Drop a cached URL, e.g. after a 403/410 from googlevideo.com. */
    fun invalidateStream(trackUrl: String) {
        synchronized(streamCache) { streamCache.remove(trackUrl) }
    }

    /**
     * Resolves (and caches) a googlevideo.com audio URL. Blocking; call from a worker thread.
     * ExoPlayer re-opens the data source on every seek/retry, so without the cache each of
     * those would redo a full multi-request extraction.
     *
     * @throws IOException ([StreamResolveException] for extractor failures)
     */
    @Throws(IOException::class)
    fun resolveAudioStreamUrlBlocking(trackUrl: String, report: Boolean = true): String {
        cached(trackUrl)?.let { return it }

        val lock = locks.computeIfAbsent(trackUrl) { Any() }
        synchronized(lock) {
            cached(trackUrl)?.let { return it } // another thread may have finished meanwhile

            val url = try {
                val extractor = ServiceList.YouTube.getStreamExtractor(trackUrl)
                extractor.fetchPage()
                pickAudioStream(extractor.audioStreams)?.content
                    ?: throw StreamResolveException("No playable audio stream for $trackUrl")
            } catch (e: Exception) {
                Log.e(TAG, "Stream resolve failed for $trackUrl", e)
                val bot = looksLikeBotCheck(e)
                val ex = e as? StreamResolveException ?: StreamResolveException(
                    if (bot) {
                        "YouTube wants to confirm you're not a bot on this network. " +
                            "Try switching between Wi-Fi and mobile data, or wait a while."
                    } else {
                        "Couldn't get stream (${e.javaClass.simpleName}: ${e.message})"
                    },
                    e,
                    bot
                )
                if (report) reportIssue(ex.message)
                throw ex // always an IOException, so ExoPlayer's retry logic applies
            }
            if (report) reportIssue(null)

            val expiresAt = Uri.parse(url).getQueryParameter("expire")
                ?.toLongOrNull()
                ?.let { it * 1000L - EXPIRY_MARGIN_MS }
                ?: (System.currentTimeMillis() + DEFAULT_TTL_MS)

            synchronized(streamCache) { streamCache[trackUrl] = CachedStream(url, expiresAt) }
            return url
        }
    }

    private fun pickAudioStream(streams: List<AudioStream>): AudioStream? {
        // Progressive HTTP only: ExoPlayer is configured with a progressive source, so HLS/DASH
        // manifests (e.g. live streams) would fail to parse.
        val usable = streams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .ifEmpty { streams.filter { it.isUrl } }
        return usable.maxByOrNull { it.averageBitrate }
    }

    // ------------------------------------------------------- saved library

    @Volatile
    private var savedCache: List<TrackItem>? = null

    @Synchronized
    fun getSavedTracks(context: Context): List<TrackItem> =
        savedCache ?: loadSaved(context).also { savedCache = it }

    @Synchronized
    fun toggleSavedTrack(context: Context, track: TrackItem): List<TrackItem> {
        val current = getSavedTracks(context)
        val updated = if (current.any { it.url == track.url }) {
            current.filterNot { it.url == track.url }
        } else {
            listOf(track) + current
        }
        savedCache = updated
        persistSaved(context, updated)
        return updated
    }

    private fun loadSaved(context: Context): List<TrackItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_TRACKS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    if (url.isBlank()) continue
                    add(
                        TrackItem(
                            url = url,
                            title = obj.optString("title"),
                            artist = obj.optString("artist"),
                            thumbnailUrl = obj.optString("thumbnailUrl"),
                            durationSeconds = obj.optLong("durationSeconds", 0L)
                        )
                    )
                }
            }
        } catch (e: JSONException) {
            emptyList() // corrupted prefs must not crash-loop the app on startup
        }
    }

    private fun persistSaved(context: Context, tracks: List<TrackItem>) {
        val array = JSONArray()
        tracks.forEach { item ->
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
    }
}
