package com.example.ytmlite.player

import com.example.ytmlite.data.LibraryJson
import com.example.ytmlite.data.TrackItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

class PlaybackLogicTest {
    private val data = ByteArray(2500) { (it % 251).toByte() }

    private fun url(tag: String = "a") = "https://x/videoplayback?t=$tag&clen=${data.size}"

    private fun serve(start: Long, end: Long, code: Int = 200) =
        HttpReply(code, data.copyOfRange(start.toInt(), minOf(end + 1, data.size.toLong()).toInt()).inputStream())

    private fun reader(resolve: () -> ResolvedStream = { ResolvedStream(url(), "ua", 0) }, t: StreamTransport) =
        ChunkedStreamReader(t, resolve, {}, chunkSize = 1000)

    private fun ChunkedStreamReader.readAll(): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(300)
        while (true) {
            val n = read(buf, 0, buf.size)
            if (n < 0) return out.toByteArray()
            out.write(buf, 0, n)
        }
    }

    @Test fun readsInBoundedChunks() {
        val ranges = mutableListOf<LongRange>()
        val r = reader { _, _, _, s, e -> ranges += s..e; serve(s, e) }
        assertEquals(2500L, r.open(0, null))
        assertArrayEquals(data, r.readAll())
        assertEquals(listOf(0L..999L, 1000L..1999L, 2000L..2499L), ranges)
    }

    @Test fun seekStartsAtPosition() {
        val r = reader { _, _, _, s, e -> serve(s, e) }
        assertEquals(500L, r.open(2000, null))
        assertArrayEquals(data.copyOfRange(2000, 2500), r.readAll())
    }

    @Test fun fallsBackToGetWhenPostIsRefused() {
        val r = reader { _, _, style, s, e ->
            if (style == RequestStyle.POST_RANGE_PARAM) HttpReply(403, null) else serve(s, e, 206)
        }
        r.open(0, null)
        assertArrayEquals(data, r.readAll())
        assertEquals(RequestStyle.GET_RANGE_HEADER, r.workingStyle)
    }

    @Test fun refreshesAStaleUrl() {
        var resolved = 0
        val r = reader({ ResolvedStream(url("v${++resolved}"), "ua", 0) }) { u, _, _, s, e ->
            if ("t=v1" in u) HttpReply(403, null) else serve(s, e)
        }
        r.open(0, null)
        assertArrayEquals(data, r.readAll())
        assertEquals(2, resolved)
    }

    @Test fun permanentRefusalFails() {
        var requests = 0
        val r = reader { _, _, _, _, _ -> requests++; HttpReply(403, null) }
        try { r.open(0, null); throw AssertionError("expected failure") } catch (e: IOException) {
            assertTrue("403" in e.message!!)
        }
        assertEquals(4, requests)
    }

    @Test fun picksHighestBitrate() {
        val streams = listOf(48 to "aac", 70 to "opus", 128 to "aac", 160 to "opus")
        assertEquals(160 to "opus", BestAudio.pick(streams, { it.first }, { it.second == "aac" }))
        assertEquals(128 to "aac", BestAudio.pick(streams.take(3), { it.first }, { false }))
        // On equal bitrates the preferred format wins; unknown bitrates come last
        assertEquals(128 to "aac", BestAudio.pick(listOf(128 to "opus", 128 to "aac"), { it.first }, { it.second == "aac" }))
        assertEquals(-1 to "aac", BestAudio.pick(listOf(-1 to "aac"), { it.first }, { false }))
    }

    @Test fun titleFilterDropsOtherVersions() {
        val f = TitleFilter("shape of you", "Shape of You")
        assertTrue(!f.allows("Shape Of You (Acoustic Cover)"))
        assertTrue(!f.allows("Shape of You - Remix"))
        assertTrue(f.allows("Perfect"))
        assertTrue(f.allows("Shape of My Heart"))
    }

    @Test fun titleFilterHandlesShortTitlesAndOtherScripts() {
        val love = TitleFilter("", "Love")
        assertTrue(!love.allows("Love (Remastered)"))
        assertTrue(love.allows("Love Story"))
        assertTrue(!TitleFilter("காதல்", "x").allows("காதல் பாடல்"))
        assertTrue(TitleFilter("art", "x").allows("Heart"))
    }

    @Test fun videoIsSwappedForItsSong() {
        fun track(title: String, artist: String) = TrackItem("u$title$artist", title, artist, "", 200)
        val video = track("Taylor Swift - Love Story (Official Video)", "TaylorSwiftVEVO")
        val song = track("Love Story", "Taylor Swift")
        val cover = track("Love Story", "Someone Else")
        assertEquals(song, SongMatcher.match(video, listOf(cover, song)))
        assertNull(SongMatcher.match(video, listOf(cover, track("Lover", "Taylor Swift"))))
        assertEquals("Taylor Swift - Love Story", SongMatcher.query(video))
    }

    @Test fun artistSearchKeepsThatArtistsVideos() {
        val f = TitleFilter("taylor swift", "Cruel Summer")
        assertTrue(f.allows("Taylor Swift - Love Story", "Taylor Swift"))
        assertTrue(!f.allows("Cruel Summer (Live)", "Taylor Swift"))
    }

    @Test fun artistPageKeepsOnlyThatArtistsSongs() {
        fun song(title: String, artist: String) = TrackItem("u$title$artist", title, artist, "", 100)
        val tracks = listOf(song("A", "Taylor Swift"), song("B", "Taylor Swift, Ed Sheeran"),
            song("C", "Swiftly Cover Band"), song("D", "Ed Sheeran"))
        assertEquals(listOf("A", "B"), ArtistFilter.byArtist(tracks, "Taylor Swift").map { it.title })
        assertEquals("Taylor Swift", ArtistFilter.primary("Taylor Swift, Ed Sheeran"))
        assertEquals("Drake", ArtistFilter.primary("Drake feat. Rihanna"))
    }

    @Test fun searchHistoryKeepsNewestFirstWithoutRepeats() {
        var h = listOf<String>()
        for (q in listOf("a", "b", "c", "B")) h = com.example.ytmlite.data.SearchHistory.add(h, q)
        assertEquals(listOf("B", "c", "a"), h)
        for (i in 1..30) h = com.example.ytmlite.data.SearchHistory.add(h, "q$i")
        assertEquals(15, h.size)
        assertEquals(listOf("abc"), com.example.ytmlite.data.SearchHistory.matching(listOf("abc", "xyz"), "ab"))
        assertEquals(listOf("abc", "abd"), com.example.ytmlite.data.SearchHistory.merge(listOf("abc"), listOf("ABC", "abd")))
    }

    @Test fun lruMapForgetsTheOldestEntry() {
        val m = com.example.ytmlite.data.LruMap<String, Int>(2)
        m["a"] = 1; m["b"] = 2; m["a"]; m["c"] = 3
        assertEquals(null, m["b"])
        assertEquals(1, m["a"])
    }

    @Test fun cacheKeysIgnoreOldQualities() {
        val key = CacheKeys.of("https://www.youtube.com/watch?v=abcdefghijk")
        assertEquals("abcdefghijk|BEST", key)
        assertTrue(CacheKeys.isCurrent(key))
        assertTrue(!CacheKeys.isCurrent("abcdefghijk|DATA_SAVER"))
    }

    @Test fun libraryExportImportAndMerge() {
        val a = TrackItem("https://www.youtube.com/watch?v=aaaaaaaaaaa", "A \"quoted\"", "x", "", 61)
        val b = a.copy(url = "https://www.youtube.com/watch?v=bbbbbbbbbbb", title = "B")
        assertEquals(listOf(a, b), LibraryJson.parseImport(LibraryJson.export(listOf(a, b))))
        assertEquals(listOf(a, b), LibraryJson.merge(listOf(a), listOf(b, a)))
        assertEquals(emptyList<TrackItem>(), LibraryJson.parseImport("""[{"url":"file:///etc/x","title":"t"}]"""))
        assertNull(LibraryJson.parseImport("not json"))
    }
}
