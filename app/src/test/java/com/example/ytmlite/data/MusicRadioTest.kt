package com.example.ytmlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRadioTest {
    private fun entry(id: String, type: String) = """{"playlistPanelVideoRenderer":{
        "videoId":"$id","title":{"runs":[{"text":"T $id"}]},
        "longBylineText":{"runs":[{"text":"Artist"},{"text":" • "},{"text":"Album"}]},
        "lengthText":{"runs":[{"text":"3:45"}]},
        "navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":
        {"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_$type"}}}}}}"""

    @Test fun keepsSongsAndSongCounterparts() {
        val json = """{"contents":[
            ${entry("song1", "ATV")},
            ${entry("video1", "OMV")},
            {"playlistPanelVideoWrapperRenderer":{
                "primaryRenderer":${entry("video2", "UGC")},
                "counterpart":[{"counterpartRenderer":${entry("song2", "ATV")}}]}}
        ]}"""
        val songs = MusicRadio.parseSongs(json)
        assertEquals(listOf("T song1", "T song2"), songs.map { it.title })
        assertEquals("Artist", songs[0].artist)
        assertEquals(225L, songs[0].durationSeconds)
    }

    @Test fun guessesVideosFromTitles() {
        assertTrue(MusicRadio.looksLikeVideo("Hello (Official Music Video)", "Adele"))
        assertFalse(MusicRadio.looksLikeVideo("Video Games", "Lana Del Rey"))
        assertFalse(MusicRadio.looksLikeVideo("Trailer", "x - Topic"))
    }
}
