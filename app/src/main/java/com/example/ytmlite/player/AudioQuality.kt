package com.example.ytmlite.player

enum class AudioQuality(val label: String, val description: String, private val maxKbps: Int) {
    BEST("Best", "Highest bitrate available, about 130–160 kbps", Int.MAX_VALUE),
    NORMAL("Normal", "Up to about 128 kbps", 135),
    DATA_SAVER("Data saver", "About 50–70 kbps", 75);

    /**
     * The highest bitrate within this tier's ceiling, or the smallest stream if all exceed
     * it. Unknown bitrates (<= 0) are only used when nothing else exists.
     */
    fun <T> pick(streams: List<T>, kbps: (T) -> Int, preferred: (T) -> Boolean): T? {
        val known = streams.filter { kbps(it) > 0 }.ifEmpty { streams }
        val bitrate = compareBy<T> { kbps(it) }
        val favoured = compareBy<T> { if (preferred(it)) 1 else 0 }
        // Opus beats AAC at the same size, so on Best and Data saver the codec decides first;
        // Normal keeps the AAC (M4A) stream closest to its 128 kbps ceiling
        val order = if (this == NORMAL) bitrate.then(favoured) else favoured.then(bitrate)
        return known.filter { kbps(it) <= maxKbps }.maxWithOrNull(order)
            ?: known.minByOrNull { kbps(it) }
    }

    companion object {
        fun fromName(name: String?): AudioQuality = values().firstOrNull { it.name == name } ?: BEST
    }
}

/** Cache keys carry the quality, so different bitrates of one song never mix on disk. */
object CacheKeys {
    private val VIDEO_ID = Regex("(?:[?&]v=|youtu\\.be/)([A-Za-z0-9_-]{11})")

    fun videoId(trackUrl: String): String = VIDEO_ID.find(trackUrl)?.groupValues?.get(1) ?: trackUrl

    /** Start of every key belonging to this song, whatever the quality. */
    fun prefix(trackUrl: String): String = "${videoId(trackUrl)}|"

    fun of(trackUrl: String, quality: AudioQuality): String = prefix(trackUrl) + quality.name

    fun qualityOf(key: String?): AudioQuality = AudioQuality.fromName(key?.substringAfterLast('|'))
}
