package com.example.ytmlite.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** One [SimpleCache] per process (Media3 forbids two on the same folder). */
@OptIn(UnstableApi::class)
object AudioCache {
    const val MAX_BYTES = 512L * 1024 * 1024

    private var instance: SimpleCache? = null

    @Synchronized
    fun get(context: Context): SimpleCache = instance ?: SimpleCache(
        File(context.applicationContext.cacheDir, "audio"),
        LeastRecentlyUsedCacheEvictor(MAX_BYTES),
        StandaloneDatabaseProvider(context.applicationContext)
    ).also { instance = it }

    /** Blocking. [keepKey] protects the song that is currently playing. */
    fun clear(context: Context, keepPrefix: String?) {
        val cache = get(context)
        cache.keys.toList()
            .filter { keepPrefix == null || !it.startsWith(keepPrefix) }
            .forEach { cache.removeResource(it) }
    }
}
