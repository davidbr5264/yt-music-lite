package com.example.ytmlite.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import com.example.ytmlite.YtmApplication
import com.example.ytmlite.data.TrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Makes the offline cache match the saved library, one song at a time. Runs while the app
 * process is alive; an interrupted download continues where it stopped next time.
 */
@OptIn(UnstableApi::class)
object OfflineDownloads {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var writer: CacheWriter? = null

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    /** Call from the main thread whenever the library or the setting changes. */
    fun sync(context: Context, saved: List<TrackItem>, enabled: Boolean) {
        val app = context.applicationContext
        val previous = job
        previous?.cancel()
        writer?.cancel()
        job = scope.launch {
            previous?.cancelAndJoin()
            val offline = AudioCache.offline(app)
            val wanted = if (enabled) saved.map { CacheKeys.prefix(it.url) }.toSet() else emptySet()
            offline.keys.toList()
                // Also drops lower-quality copies from older versions: they are fetched again as best
                .filter { key -> key.substringBeforeLast('|') + "|" !in wanted || !CacheKeys.isCurrent(key) }
                .forEach { offline.removeResource(it) }
            if (!enabled) {
                _status.value = ""
                return@launch
            }

            // One snapshot of the cache instead of a cache walk per song
            val ready = AudioCache.offlineKeys(app).keys.toMutableSet()
            var done = saved.count { CacheKeys.prefix(it.url) in ready }
            var failuresInARow = 0
            for (track in saved) {
                ensureActive()
                val prefix = CacheKeys.prefix(track.url)
                if (prefix in ready) continue
                _status.value = "Downloading: $done of ${saved.size} saved songs ready"
                try {
                    download(app, track.url, CacheKeys.of(track.url))
                    ready += prefix
                    done++
                    failuresInARow = 0
                } catch (e: Exception) {
                    ensureActive() // cancelled, not failed
                    Log.w("OfflineDownloads", "Download failed for ${track.url}", e)
                    if (++failuresInARow == 3) break
                }
            }
            _status.value = "$done of ${saved.size} saved songs available offline"
        }
    }

    private fun CoroutineScope.download(context: Context, url: String, key: String) {
        val offline = AudioCache.offline(context)
        val source = CacheDataSource.Factory()
            .setCache(offline)
            .setUpstreamDataSourceFactory(
                YoutubeDataSource.Factory(YtmApplication.okHttpClient, listOf(offline))
            )
            .createDataSourceForDownloading()
        val spec = DataSpec.Builder().setUri(Uri.parse(url)).setKey(key).build()
        val current = CacheWriter(source, spec, null, null)
        writer = current
        ensureActive() // sync() may have cancelled before the writer was visible to it
        current.cache()
    }
}
