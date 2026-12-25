package com.example.ytmlite.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestionLogicTest {
    private fun t(id: String, title: String = "Song $id", artist: String = "A$id") =
        TrackItem("https://www.youtube.com/watch?v=$id", title, artist, "", 200)

    @Test fun seedsPreferDifferentArtists() {
        val history = listOf(t("1", artist = "X"), t("2", artist = "x"), t("3", artist = "Y"), t("4", artist = "Z"))
        assertEquals(listOf("1", "3", "4"), SuggestionLogic.pickSeeds(history, 3).map { it.url.takeLast(1) })
        // too few artists: fill up with the other recent plays
        assertEquals(listOf("1", "2"), SuggestionLogic.pickSeeds(listOf(t("1", artist = "X"), t("2", artist = "X")), 2).map { it.url.takeLast(1) })
    }

    @Test fun mixInterleavesAndSkipsHeardSongs() {
        val a = listOf(t("a1"), t("a2"), t("heard"))
        val b = listOf(t("b1"), t("a1"), t("b2", title = "Song a2 (Remastered)"), t("b3"))
        val mixed = SuggestionLogic.mix(listOf(a, b), setOf("https://www.youtube.com/watch?v=heard"), emptySet(), 10)
        assertEquals(listOf("a1", "b1", "a2", "b3"), mixed.map { it.url.substringAfter("v=") })
    }

    @Test fun mixSkipsOtherVersionsOfRecentPlaysAndHonoursLimit() {
        val recent = listOf(t("r", title = "Perfect"))
        val list = listOf(t("x", title = "Perfect (Live)"), t("y"), t("z"))
        val mixed = SuggestionLogic.mix(listOf(list), emptySet(), SuggestionLogic.titlesOf(recent), 1)
        assertEquals(listOf("y"), mixed.map { it.url.substringAfter("v=") })
    }
}
