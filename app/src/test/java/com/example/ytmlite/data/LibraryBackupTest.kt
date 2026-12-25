package com.example.ytmlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryBackupTest {
    private fun track(id: String, title: String = "Song $id") =
        TrackItem("https://www.youtube.com/watch?v=$id", title, "Artist", "https://img/$id.jpg", 200)

    @Test fun exportAndParseKeepSongsAndPlaylists() {
        val saved = listOf(track("a"), track("b"))
        val lists = listOf(PlaylistBackup("Gym", listOf(track("b"), track("c"))), PlaylistBackup("Empty", emptyList()))
        val backup = LibraryJson.parseBackup(LibraryJson.export(saved, lists))!!
        assertEquals(saved, backup.tracks)
        assertEquals(lists, backup.playlists)
    }

    @Test fun oldExportWithoutPlaylistsStillImports() {
        val old = """{"app":"ytm-lite","version":1,"tracks":[{"url":"https://www.youtube.com/watch?v=a","title":"A"}]}"""
        val backup = LibraryJson.parseBackup(old)!!
        assertEquals(1, backup.tracks.size)
        assertEquals(emptyList<PlaylistBackup>(), backup.playlists)
    }

    @Test fun bareArrayImports() {
        val backup = LibraryJson.parseBackup(LibraryJson.toArray(listOf(track("a"))).toString())!!
        assertEquals(listOf(track("a")), backup.tracks)
    }

    @Test fun otherJsonAndGarbageAreRejected() {
        assertNull(LibraryJson.parseBackup("""{"hello":"world"}"""))
        assertNull(LibraryJson.parseBackup("not json"))
    }

    @Test fun playlistWithoutNameAndForeignSongsAreSkipped() {
        val text = """{"playlists":[{"name":"  ","tracks":[]},{"name":"Mix","tracks":[
            {"url":"https://example.com/x","title":"Not YouTube"},
            {"url":"https://www.youtube.com/watch?v=z","title":"Z"}]}]}"""
        val backup = LibraryJson.parseBackup(text)!!
        assertEquals(1, backup.playlists.size)
        assertEquals("Mix", backup.playlists[0].name)
        assertEquals(listOf("Z"), backup.playlists[0].tracks.map { it.title })
    }
}
