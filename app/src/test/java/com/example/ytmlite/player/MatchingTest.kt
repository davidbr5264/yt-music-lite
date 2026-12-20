package com.example.ytmlite.player

import com.example.ytmlite.data.TrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {
    private fun track(title: String, artist: String) =
        TrackItem("https://www.youtube.com/watch?v=x", title, artist, "", 200)

    @Test fun coreDropsVersionNoise() {
        assertEquals("song", TitleFilter.core("Song (Remastered 2011)"))
        assertEquals("song", TitleFilter.core("Song - Live at Wembley"))
        assertEquals("dont stop", TitleFilter.normalize("Don't Stop"))
    }

    @Test fun filterBlocksOtherVersionsOfTheSearchedSong() {
        val filter = TitleFilter("blinding lights", "Blinding Lights")
        assertFalse(filter.allows("Blinding Lights (Remix)"))
        assertTrue(filter.allows("Save Your Tears"))
    }

    @Test fun oneWordTitleOnlyBlocksExactTitle() {
        val filter = TitleFilter("", "Love")
        assertTrue(filter.allows("Love Story"))
        assertFalse(filter.allows("Love"))
    }

    @Test fun queryDropsBracketsAndAddsTheChannel() {
        val video = track("Blinding Lights (Official Video)", "The Weeknd VEVO")
        assertEquals("Blinding Lights The Weeknd", SongMatcher.query(video))
    }

    @Test fun matchNeedsTitleAndArtist() {
        val video = track("The Weeknd - Blinding Lights (Official Video)", "TheWeekndVEVO")
        val right = track("Blinding Lights", "The Weeknd")
        assertEquals(right, SongMatcher.match(video, listOf(track("Save Your Tears", "The Weeknd"), right)))
        assertNull(SongMatcher.match(video, listOf(track("Blinding Lights", "Someone Else"))))
    }
}
