package com.example.ytmlite.data

import com.example.ytmlite.player.ArtistFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchFeaturesTest {
    private fun song(title: String, artist: String) = TrackItem("u$title$artist", title, artist, "", 100)

    @Test fun artistPageKeepsOnlyThatArtistsSongs() {
        val tracks = listOf(
            song("A", "Taylor Swift"), song("B", "Taylor Swift, Ed Sheeran"),
            song("C", "Swiftly Cover Band"), song("D", "Ed Sheeran")
        )
        assertEquals(listOf("A", "B"), ArtistFilter.byArtist(tracks, "Taylor Swift").map { it.title })
        assertEquals("Taylor Swift", ArtistFilter.primary("Taylor Swift, Ed Sheeran"))
        assertEquals("Drake", ArtistFilter.primary("Drake feat. Rihanna"))
    }

    @Test fun historyKeepsNewestFirstWithoutRepeats() {
        var h = listOf<String>()
        for (q in listOf("a", "b", "c", "B")) h = SearchHistory.add(h, q)
        assertEquals(listOf("B", "c", "a"), h)
        for (i in 1..30) h = SearchHistory.add(h, "q$i")
        assertEquals(SearchHistory.MAX, h.size)
        assertEquals(listOf("abc"), SearchHistory.matching(listOf("abc", "xyz"), "ab"))
        assertEquals(listOf("abc", "abd"), SearchHistory.merge(listOf("abc"), listOf("ABC", "abd")))
        assertEquals(emptyList<String>(), SearchHistory.remove(listOf("A", "a"), "A"))
    }

    @Test fun lruMapForgetsTheOldestEntry() {
        val m = LruMap<String, Int>(2)
        m["a"] = 1; m["b"] = 2; m["a"]; m["c"] = 3
        assertNull(m["b"])
        assertEquals(1, m["a"])
    }

    @Test fun artistAlbumsAreFilteredByArtist() {
        val albums = listOf(
            AlbumItem("u1", "Lover", "Taylor Swift", ""),
            AlbumItem("u2", "Tribute to Swift", "Cover Stars", ""),
            AlbumItem("u3", "Duets", "Taylor Swift & Friends", "")
        )
        assertEquals(listOf("Lover", "Duets"), ArtistFilter.albumsBy(albums, "Taylor Swift").map { it.title })
    }

    @Test fun topicChannelsLoseTheirSuffix() {
        assertEquals("Taylor Swift", ArtistFilter.displayName("Taylor Swift - Topic", "x"))
        assertEquals("Fallback", ArtistFilter.displayName(" - Topic", "Fallback"))
        assertEquals("Fallback", ArtistFilter.displayName(null, "Fallback"))
        assertEquals("Drake", ArtistFilter.displayName("Drake", "x"))
    }
}
