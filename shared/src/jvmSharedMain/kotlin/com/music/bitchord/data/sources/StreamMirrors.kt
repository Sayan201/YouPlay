package com.music.bitchord.data.sources

import java.util.concurrent.ConcurrentHashMap

/** Other hosts serving the same bytes as a stream URL, for players to fall back on. */
object StreamMirrors {
    private val byUrl = ConcurrentHashMap<String, List<String>>()

    fun remember(url: String, mirrors: List<String>) {
        if (mirrors.isEmpty()) return
        // Wholesale clear past 200 entries.
        if (byUrl.size > 200) byUrl.clear()
        byUrl[url] = mirrors
    }

    fun of(url: String): List<String> = byUrl[url].orEmpty()
}
