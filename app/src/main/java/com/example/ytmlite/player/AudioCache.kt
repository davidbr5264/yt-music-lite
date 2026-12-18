package com.example.ytmlite.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** One [SimpleCache] per process (Media3 forbids two on the same folder). */
@OptIn(UnstableApi::class)
object AudioCache {
    const val MAX_BYTES = 512L * 1024 * 1024

    private var instance: SimpleCache? = null
    private var offlineInstance: SimpleCache? = null
    private var database: StandaloneDatabaseProvider? = null

    private fun database(context: Context) =
        database ?: StandaloneDatabaseProvider(context.applicationContext).also { database = it }

    /** Downloaded saved songs: never evicted, and not part of the cloud backup. */
    @Synchronized
    fun offline(context: Context): SimpleCache = offlineInstance ?: SimpleCache(
        File(context.applicationContext.noBackupFilesDir, "offline"),
        NoOpCacheEvictor(),
        database(context)
    ).also { offlineInstance = it }

    /**
     * Fully downloaded songs, as key prefix to cache key. Take one snapshot per batch:
     * looking songs up one at a time walks the whole cache for each of them.
     */
    fun offlineKeys(context: Context): Map<String, String> {
        val cache = offline(context)
        return cache.keys.toList()
            .filter { cache.isComplete(it) }
            .associateBy { it.substringBeforeLast('|') + "|" }
    }

    /** The cache key of a fully downloaded copy of [trackUrl] in any quality, or null. */
    fun offlineKey(context: Context, trackUrl: String): String? =
        offlineKeys(context)[CacheKeys.prefix(trackUrl)]

    @Synchronized
    fun get(context: Context): SimpleCache = instance ?: SimpleCache(
        File(context.applicationContext.cacheDir, "audio"),
        LeastRecentlyUsedCacheEvictor(MAX_BYTES),
        database(context)
    ).also { instance = it }

    /**
     * Blocking. Removes songs not played for [maxAgeMs]: Media3 refreshes a cached piece's
     * timestamp whenever it is read. Downloads in the offline cache are never touched.
     */
    @Synchronized
    fun clearUnusedSince(context: Context, maxAgeMs: Long, keepPrefix: String?) {
        val cache = get(context)
        val limit = System.currentTimeMillis() - maxAgeMs
        for (key in cache.keys.toList()) {
            if (keepPrefix != null && key.startsWith(keepPrefix)) continue
            val lastUsed = cache.getCachedSpans(key).maxOfOrNull { it.lastTouchTimestamp } ?: continue
            if (lastUsed < limit) cache.removeResource(key)
        }
    }

    /** Blocking. [keepKey] protects the song that is currently playing. */
    fun clear(context: Context, keepPrefix: String?) {
        val cache = get(context)
        cache.keys.toList()
            .filter { keepPrefix == null || !it.startsWith(keepPrefix) }
            .forEach { cache.removeResource(it) }
    }
}

@OptIn(UnstableApi::class)
fun Cache.isComplete(key: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    return length > 0 && isCached(key, 0, length)
}
