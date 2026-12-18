package com.example.ytmlite.player

import com.example.ytmlite.data.TrackItem

/** Finds the song version of a video among song search results. */
object SongMatcher {
    private val CHANNEL_NOISE = Regex("\\s*(- topic|vevo|official)\\s*$", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("\\([^)]*\\)|\\[[^\\]]*]")
    private val ARTIST_SEPARATORS = Regex("[,&]| feat\\.? | ft\\.? ", RegexOption.IGNORE_CASE)

    /** What to search for: the video title without "(Official Video)" and the like. */
    fun query(video: TrackItem): String {
        val title = video.title.replace(BRACKETS, " ").substringBefore('|').trim()
        val channel = video.artist.replace(CHANNEL_NOISE, "")
        return if (compact(channel) in compact(title)) title else "$title $channel"
    }

    /**
     * The first result whose title appears in the video's title and whose artist appears
     * in the video's title or channel. Strict on purpose: a wrong song is worse than none.
     */
    fun match(video: TrackItem, songs: List<TrackItem>): TrackItem? {
        val title = " ${TitleFilter.normalize(video.title)} "
        val credits = compact(video.title + video.artist)
        return songs.firstOrNull { song ->
            val name = TitleFilter.core(song.title)
            name.isNotEmpty() && " $name " in title &&
                song.artist.split(ARTIST_SEPARATORS)
                    .map(::compact)
                    .any { it.length >= 2 && it in credits }
        }
    }

    /** No spaces, so that the channel "TaylorSwiftVEVO" matches "Taylor Swift". */
    private fun compact(text: String) = TitleFilter.normalize(text).replace(" ", "")
}
