package com.example.ytmlite.player

/**
 * Keeps other versions of a song out of a search queue: titles containing the searched words
 * or the tapped song's title. Only titles are compared, so the same artist stays in.
 */
class TitleFilter(query: String, seedTitle: String) {
    private val query = normalize(query)
    private val seed = core(seedTitle)

    /** [artist] is ignored at the start of a title, as in "Artist - Song". */
    fun allows(title: String, artist: String = ""): Boolean {
        val words = " ${normalize(title).removePrefix(normalize(artist) + " ")} "
        if (query.length >= 2 && " $query " in words) return false
        if (seed.isEmpty()) return true
        // A one-word title such as "Love" must not ban every title containing that word
        return if (' ' in seed) " $seed " !in words else core(title) != seed
    }

    companion object {
        private val BRACKETS = Regex("\\([^)]*\\)|\\[[^\\]]*]")
        private val VERSION_SUFFIX = Regex(
            "\\s[-–—|]\\s.*\\b(remaster(ed)?|live|remix|version|edit|acoustic|cover|from)\\b.*$",
            RegexOption.IGNORE_CASE
        )
        // \p{M} keeps the vowel signs of scripts such as Tamil and Hindi
        private val SEPARATORS = Regex("[^\\p{L}\\p{M}\\p{N}]+")

        fun normalize(text: String): String =
            text.lowercase().replace("'", "").replace("’", "").replace(SEPARATORS, " ").trim()

        /** The song's name without "(Remastered)", "- Live at ..." and the like. */
        fun core(title: String): String =
            normalize(title.replace(BRACKETS, " ").replace(VERSION_SUFFIX, ""))
    }
}
