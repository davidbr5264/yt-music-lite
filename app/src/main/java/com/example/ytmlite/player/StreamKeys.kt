package com.example.ytmlite.player

/** Always the highest bitrate. [preferred] only breaks ties. */
object BestAudio {
    fun <T> pick(streams: List<T>, kbps: (T) -> Int, preferred: (T) -> Boolean): T? {
        // Unknown bitrates (<= 0) are only used when nothing else exists
        val known = streams.filter { kbps(it) > 0 }.ifEmpty { streams }
        return known.maxWithOrNull(
            compareBy<T> { kbps(it) }.thenBy { if (preferred(it)) 1 else 0 }
        )
    }
}

/** Keys of downloaded songs: the video ID plus the format they were saved in. */
object CacheKeys {
    private val VIDEO_ID = Regex("(?:[?&]v=|youtu\\.be/)([A-Za-z0-9_-]{11})")
    private const val FORMAT = "BEST"

    fun videoId(trackUrl: String): String = VIDEO_ID.find(trackUrl)?.groupValues?.get(1) ?: trackUrl

    /** Start of every key belonging to this song. */
    fun prefix(trackUrl: String): String = "${videoId(trackUrl)}|"

    fun of(trackUrl: String): String = prefix(trackUrl) + FORMAT

    /** False for downloads made by older versions that offered lower qualities. */
    fun isCurrent(key: String): Boolean = key.endsWith("|$FORMAT")
}
