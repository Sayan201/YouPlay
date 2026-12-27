package com.music.bitchord

import com.music.bitchord.data.sources.AddonSource
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceHealth
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.StreamMirrors
import com.music.bitchord.data.sources.StreamRequest
import com.music.bitchord.data.sources.addon.AddonClient
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/**
 * The HiRes-Nightly keyed addon protocol and FLAC length/bitrate probe:
 * STREAMINFO duration, Content-Range total size, mirror failover, health check
 * headers, and build-time seeding semantics.
 */
class KeyedAddonProbeTest {

    /** `fLaC` + a STREAMINFO header + payload for [seconds] at 44.1 kHz/16-bit stereo. */
    private fun flacHead(seconds: Long): ByteArray {
        val rate = 44_100L
        val samples = seconds * rate
        val info = ByteArray(34)
        info[10] = (rate shr 12).toByte()
        info[11] = (rate shr 4).toByte()
        // rate low 4 bits | channels-1 (1) << 1 | bps-1 (15) high bit
        info[12] = (((rate and 0xF) shl 4) or (1L shl 1) or 0L).toByte()
        info[13] = ((15L and 0xF) shl 4 or ((samples shr 32) and 0xF)).toByte()
        info[14] = (samples shr 24).toByte()
        info[15] = (samples shr 16).toByte()
        info[16] = (samples shr 8).toByte()
        info[17] = samples.toByte()
        return "fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + info
    }

    private fun serve(body: ByteArray, total: Long?, block: (String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/a.flac") { ex ->
            total?.let { ex.responseHeaders.add("Content-Range", "bytes 0-${body.size - 1}/$it") }
            ex.sendResponseHeaders(206, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}/a.flac")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `reads the length from STREAMINFO and the size from Content-Range`() =
        serve(flacHead(342), 13_000_000) { url ->
            val (seconds, bytes) = runBlocking { AddonClient("http://x").flacInfo(url) }!!
            assertEquals(342, seconds)
            assertEquals(13_000_000L, bytes)
        }

    @Test
    fun `a refusing CDN falls through to the mirror that serves`() =
        serve(flacHead(277), 60_000_000) { url ->
            val dead = url.replace("/a.flac", "/gone.flac")
            val (served, info) = runBlocking { AddonClient("http://x").firstFlac(listOf(dead, url)) }!!
            assertEquals(url, served)
            assertEquals(277, info.first)
            assertNull(runBlocking { AddonClient("http://x").firstFlac(listOf(dead)) })
        }

    @Test
    fun `health asks the endpoint itself with both key headers`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/v1/stream/lossless") { ex ->
            val ok = ex.requestHeaders.getFirst("X-API-Key") == "k" &&
                ex.requestHeaders.getFirst("Authorization") == "Bearer k"
            ex.sendResponseHeaders(if (ok) 400 else 401, -1) // 400: key taken, no `id` given
            ex.close()
        }
        server.createContext("/down") { ex ->
            ex.sendResponseHeaders(503, -1)
            ex.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            assertTrue(runBlocking { AddonClient("$base/api/v1/stream/lossless", apiKey = "k").probeBase() }.isSuccess)
            assertTrue(runBlocking { AddonClient("$base/api/v1/stream/lossless", apiKey = "wrong").probeBase() }.isFailure)
            assertTrue(runBlocking { AddonClient("$base/down", apiKey = "k").probeBase() }.isFailure)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `a file that is not a FLAC tells nothing`() =
        serve("OggS".toByteArray() + ByteArray(60), 100) { url ->
            assertNull(runBlocking { AddonClient("http://x").flacInfo(url) })
        }

    @Test
    fun `keyed addon probes FLAC, computes bitrate, stores mirrors, skips search and manifest`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var manifestHit = false
        var searchHit = false
        var observedId: String? = null
        var observedUa: String? = null
        val head = flacHead(200)
        val totalBytes = 25_000_000L // 25_000_000 * 8 / 200 / 1000 = 1000 kbps
        server.createContext("/manifest.json") { ex ->
            manifestHit = true
            ex.sendResponseHeaders(404, -1)
            ex.close()
        }
        server.createContext("/search") { ex ->
            searchHit = true
            ex.sendResponseHeaders(404, -1)
            ex.close()
        }
        server.createContext("/primary.flac") { ex ->
            ex.sendResponseHeaders(502, -1)
            ex.close()
        }
        server.createContext("/mirror1.flac") { ex ->
            ex.responseHeaders.add("Content-Range", "bytes 0-${head.size - 1}/$totalBytes")
            ex.sendResponseHeaders(206, head.size.toLong())
            ex.responseBody.use { it.write(head) }
        }
        server.createContext("/api/v1/stream/lossless") { ex ->
            val ok = ex.requestHeaders.getFirst("X-API-Key") == "secret" &&
                ex.requestHeaders.getFirst("Authorization") == "Bearer secret"
            observedUa = ex.requestHeaders.getFirst("User-Agent")
            val query = ex.requestURI.rawQuery.orEmpty()
            if (!ok) {
                ex.sendResponseHeaders(401, -1)
                ex.close()
                return@createContext
            }
            if (query.isBlank()) {
                ex.sendResponseHeaders(400, -1)
                ex.close()
                return@createContext
            }
            observedId = query.substringAfter("id=").substringBefore("&")
            val base = "http://127.0.0.1:${server.address.port}"
            val json = """{"url":"$base/primary.flac","urls":["$base/mirror1.flac","$base/mirror2.flac"]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, json.size.toLong())
            ex.responseBody.use { it.write(json) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val source = AddonSource(
                SourceConfig(
                    id = SourceRegistry.NIGHTLY_ID,
                    kind = SourceKind.ADDON,
                    label = "HiRes-Nightly",
                    enabled = true,
                    baseUrl = "$base/api/v1/stream/lossless",
                    apiKey = "secret",
                    userAgent = "YouPlay-Test/1.0",
                ),
            )
            assertTrue(source.keyedByVideoId)
            assertTrue(runBlocking { source.health() } is SourceHealth.Ok)
            assertNull(runBlocking { source.manifestName() })
            assertTrue(runBlocking { source.search("hello") }.isEmpty())

            val stream = runBlocking { source.stream("abc123", StreamRequest.Lossless) }!!
            assertEquals("abc123", observedId)
            assertEquals("YouPlay-Test/1.0", observedUa)
            assertFalse(manifestHit)
            assertFalse(searchHit)
            assertEquals("$base/mirror1.flac", stream.url)
            assertEquals(200, stream.durationSec)
            assertEquals("flac", stream.format.codec)
            assertEquals(1000, stream.format.kbps)
            assertFalse(stream.format.kbpsInferred)
            assertEquals(
                listOf("$base/primary.flac", "$base/mirror2.flac"),
                StreamMirrors.of("$base/mirror1.flac"),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `seedNightly is off by default, preserves user state, and stays non-reorderable`() {
        val base = listOf(SourceConfig(kind = SourceKind.YOUTUBE))
        assertEquals(base, SourceRegistry.seedNightly(base, ""))

        val seeded = SourceRegistry.seedNightly(
            base,
            "https://nightly.example.com/api/v1/stream/lossless/",
            token = "tok1",
            userAgent = "ua1",
        )
        val nightly = seeded.single { it.id == SourceRegistry.NIGHTLY_ID }
        assertEquals("HiRes-Nightly", nightly.label)
        assertFalse(nightly.enabled)
        assertFalse(nightly.isReorderable)
        assertEquals("tok1", nightly.apiKey)
        assertEquals("ua1", nightly.userAgent)

        val userTurnedOn = seeded.map {
            if (it.id == SourceRegistry.NIGHTLY_ID) it.copy(enabled = true, label = "My Nightly") else it
        }
        val updated = SourceRegistry.seedNightly(
            userTurnedOn,
            "https://nightly2.example.com/api/v1/stream/lossless",
            token = "tok2",
            userAgent = "ua2",
        ).single { it.id == SourceRegistry.NIGHTLY_ID }
        assertTrue(updated.enabled)
        assertEquals("My Nightly", updated.label)
        assertEquals("https://nightly2.example.com/api/v1/stream/lossless", updated.baseUrl)
        assertEquals("tok2", updated.apiKey)
        assertEquals("ua2", updated.userAgent)
    }
}
