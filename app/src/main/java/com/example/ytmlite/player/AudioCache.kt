package com.example.ytmlite.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Downloaded saved songs. The only audio kept on disk: nothing is cached while streaming. */
@OptIn(UnstableApi::class)
object AudioCache {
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
            .filter { CacheKeys.isCurrent(it) && cache.isComplete(it) }
            .associateBy { it.substringBeforeLast('|') + "|" }
    }

    /**
     * The cache key of a fully downloaded copy of [trackUrl] or null. A direct lookup of the one
     * possible key: the earlier version walked the whole cache for every call.
     */
    fun offlineKey(context: Context, trackUrl: String): String? =
        CacheKeys.of(trackUrl).takeIf { offline(context).isComplete(it) }
}

@OptIn(UnstableApi::class)
fun Cache.isComplete(key: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    return length > 0 && isCached(key, 0, length)
}
