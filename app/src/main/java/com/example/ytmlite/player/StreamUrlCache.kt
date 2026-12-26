package com.example.ytmlite.player

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** A resolved, directly playable googlevideo URL plus the User-Agent it must be fetched with. */
class ResolvedStream(
    val url: String,
    val userAgent: String,
    val expiresAtMs: Long,
    /** What was picked, for display: "Opus \u2022 160 kbps". */
    val label: String = ""
)

/**
 * Pure-JVM cache (no Android/NewPipe types) for resolved stream URLs.
 *
 * Why it exists: ExoPlayer calls the ResolvingDataSource resolver for EVERY new connection
 * (initial open, every seek, every retry). Without a cache each of those costs several
 * YouTube round trips (~1-3 s) and risks rate limiting.
 *
 * - Entries are valid until just before the URL's own `expire=` timestamp.
 * - Concurrent requests for the same track share one extraction (per-key lock).
 * - Bounded LRU so memory stays flat in long sessions.
 */
class StreamUrlCache(
    private val maxEntries: Int = 32,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fetch: (trackUrl: String) -> ResolvedStream
) {
    private val cache = Collections.synchronizedMap(
        object : LinkedHashMap<String, ResolvedStream>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ResolvedStream>?) =
                size > maxEntries
        }
    )
    private val locks = ConcurrentHashMap<String, Any>()

    fun get(trackUrl: String): ResolvedStream {
        cached(trackUrl)?.let { return it }
        val lock = locks.computeIfAbsent(trackUrl) { Any() }
        try {
            synchronized(lock) {
                cached(trackUrl)?.let { return it } // another thread may have finished meanwhile
                val fresh = fetch(trackUrl)
                cache[trackUrl] = fresh
                return fresh
            }
        } finally {
            locks.remove(trackUrl, lock) // or one lock per song ever played stays in memory
        }
    }

    /** Drop a (probably stale / rejected with 403) entry so the next [get] re-extracts. */
    fun invalidate(trackUrl: String) {
        cache.remove(trackUrl)
    }

    private fun cached(trackUrl: String): ResolvedStream? =
        cache[trackUrl]?.takeIf { it.expiresAtMs > clock() }

    companion object {
        private const val SAFETY_MARGIN_MS = 5 * 60_000L
        private const val DEFAULT_TTL_MS = 20 * 60_000L
        private const val MAX_TTL_MS = 5 * 60 * 60_000L
        private val EXPIRE_REGEX = Regex("[?&]expire=(\\d{9,11})")

        /** Epoch-ms at which a cache entry for [url] should be treated as expired. */
        fun computeExpiry(url: String, nowMs: Long): Long {
            val expireSeconds = EXPIRE_REGEX.find(url)?.groupValues?.get(1)?.toLongOrNull()
            val end = if (expireSeconds != null) {
                expireSeconds * 1000L - SAFETY_MARGIN_MS
            } else {
                nowMs + DEFAULT_TTL_MS
            }
            return minOf(end, nowMs + MAX_TTL_MS)
        }
    }
}

/** Pure helpers shared by the resolver and unit tests. */
object StreamResolverPatterns {
    private val WATCH_URL = Regex(
        "^https?://([a-z0-9-]+\\.)?(youtube\\.com/watch|youtu\\.be/)",
        RegexOption.IGNORE_CASE
    )

    /** True for the page URLs the extractor hands out (they still need resolving). */
    fun isWatchUrl(url: String): Boolean = WATCH_URL.containsMatchIn(url)
}
