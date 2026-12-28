package com.music.bitchord.data.sources

/** Other hosts serving the same bytes as a stream URL, for players to fall back on. */
object StreamMirrors {
    private const val MAX_ENTRIES = 200
    private val byUrl = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun remember(url: String, mirrors: List<String>) {
        if (mirrors.isEmpty()) return
        byUrl[url] = mirrors
    }

    @Synchronized
    fun of(url: String): List<String> = byUrl[url].orEmpty()
}
