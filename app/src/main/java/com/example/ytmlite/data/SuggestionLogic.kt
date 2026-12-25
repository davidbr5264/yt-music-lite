package com.example.ytmlite.data

import com.example.ytmlite.player.TitleFilter

/** Pure rules for the home screen's suggestions (no Android or network types). */
object SuggestionLogic {

    /**
     * The songs to ask YouTube for similar music: from the latest plays, one per artist first
     * so a long run of one artist doesn't make every suggestion sound the same.
     */
    fun pickSeeds(history: List<TrackItem>, max: Int = 4): List<TrackItem> {
        val recent = history.take(15).distinctBy { it.url }
        val perArtist = recent.distinctBy { it.artist.lowercase() }.take(max)
        if (perArtist.size >= max) return perArtist
        return (perArtist + recent.filter { it !in perArtist }).take(max)
    }

    /**
     * Interleaves the lists so every seed is represented, skipping songs already heard or
     * saved (also under another version's title) and duplicates.
     */
    fun mix(
        lists: List<List<TrackItem>>,
        excludeUrls: Set<String>,
        excludeTitles: Set<String>,
        limit: Int
    ): List<TrackItem> {
        val urls = HashSet(excludeUrls)
        val titles = HashSet(excludeTitles)
        val out = ArrayList<TrackItem>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) {
            for (list in lists) {
                val track = list.getOrNull(i) ?: continue
                val core = TitleFilter.core(track.title)
                if (track.url in urls || (core.isNotEmpty() && core in titles)) continue
                urls += track.url
                if (core.isNotEmpty()) titles += core
                out += track
                if (out.size >= limit) return out
            }
        }
        return out
    }

    fun titlesOf(tracks: Collection<TrackItem>): Set<String> =
        tracks.mapNotNullTo(HashSet()) { TitleFilter.core(it.title).ifEmpty { null } }
}
