package com.example.ytmlite.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class StreamUrlCacheTest {
    private val now = 1_800_000_000_000L

    @Test fun expiryUsesUrlExpireMinusMargin() {
        val exp = 1_800_003_600L
        val url = "https://r1.googlevideo.com/videoplayback?expire=$exp&id=x&c=VISIONOS"
        assertEquals(exp * 1000 - 300_000, StreamUrlCache.computeExpiry(url, now))
    }

    @Test fun expiryFallbackAndCap() {
        assertEquals(now + 20 * 60_000, StreamUrlCache.computeExpiry("https://x/videoplayback?id=1", now))
        assertEquals(now + 5 * 3_600_000L, StreamUrlCache.computeExpiry("https://x/?expire=9999999999", now))
    }

    @Test fun cachesInvalidatesAndExpires() {
        var clock = now
        val fetches = AtomicInteger()
        val cache = StreamUrlCache(maxEntries = 2, clock = { clock }) { t ->
            fetches.incrementAndGet(); ResolvedStream("u-$t", "ua", clock + 1000)
        }
        repeat(3) { cache.get("a") }
        assertEquals(1, fetches.get())
        cache.invalidate("a"); cache.get("a")
        assertEquals(2, fetches.get())
        clock += 2000; cache.get("a")
        assertEquals(3, fetches.get())
        cache.get("b"); cache.get("c"); cache.get("a") // "a" evicted by LRU
        assertEquals(6, fetches.get())
    }

    @Test fun concurrentRequestsShareOneExtraction() {
        val fetches = AtomicInteger()
        val cache = StreamUrlCache { _ ->
            fetches.incrementAndGet(); Thread.sleep(150)
            ResolvedStream("x", "ua", System.currentTimeMillis() + 60_000)
        }
        val pool = Executors.newFixedThreadPool(16)
        (1..16).map { pool.submit { cache.get("same") } }.forEach { it.get() }
        pool.shutdown()
        assertEquals(1, fetches.get())
    }

    @Test fun failuresAreNotCached() {
        val calls = AtomicInteger()
        val cache = StreamUrlCache { _ ->
            if (calls.incrementAndGet() == 1) throw IOException("boom")
            ResolvedStream("ok", "ua", System.currentTimeMillis() + 60_000)
        }
        try { cache.get("k"); throw AssertionError("expected IOException") } catch (_: IOException) {}
        assertTrue(cache.get("k").url == "ok")
    }

    @Test fun watchUrlDetection() {
        assertTrue(StreamResolverPatterns.isWatchUrl("https://www.youtube.com/watch?v=abc"))
        assertTrue(StreamResolverPatterns.isWatchUrl("https://music.youtube.com/watch?v=abc"))
        assertTrue(StreamResolverPatterns.isWatchUrl("https://youtu.be/abc"))
        assertTrue(!StreamResolverPatterns.isWatchUrl("https://rr1---sn.googlevideo.com/videoplayback?x=1"))
    }
}
