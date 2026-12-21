package com.music.bitchord.data.sources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveFlacSourceTest {

    @Test
    fun parseDurationSecondsHandlesMultipleFormats() {
        assertEquals(214, ArchiveFlacSource.parseDurationSeconds("214.5"))
        assertEquals(245, ArchiveFlacSource.parseDurationSeconds("4:05"))
        assertEquals(3723, ArchiveFlacSource.parseDurationSeconds("1:02:03"))
        assertNull(ArchiveFlacSource.parseDurationSeconds(""))
        assertNull(ArchiveFlacSource.parseDurationSeconds("0"))
    }

    @Test
    fun trackIdRoundTripsIdentifiersAndFilenames() {
        val id = ArchiveFlacSource.encodeTrackId("grateful_dead_1977", "01 - Help on the Way.flac")
        val parsed = ArchiveFlacSource.parseTrackId(id)
        assertNotNull(parsed)
        assertEquals("grateful_dead_1977", parsed!!.first)
        assertEquals("01 - Help on the Way.flac", parsed.second)
        assertNull(ArchiveFlacSource.parseTrackId("invalid-no-slash"))
    }

    @Test
    fun parseItemMetadataExtractsFlacStreamDetails() {
        val json = """
            {
              "server": "ia800100.us.archive.org",
              "dir": "/12/items/test-item",
              "metadata": {"title": "Test Concert", "creator": "Test Band"},
              "files": [
                {"name": "01_intro.mp3", "format": "VBR MP3", "length": "120"},
                {
                  "name": "02_song.flac",
                  "format": "24bit Flac",
                  "title": "Sample Track",
                  "length": "3:00",
                  "size": "27000000",
                  "sample_rate": "96000"
                }
              ]
            }
        """.trimIndent()
        val tracks = ArchiveFlacSource.parseItemMetadata("test-item", json)
        assertEquals(1, tracks.size)
        val t = tracks.single()
        assertEquals("Sample Track", t.title)
        assertEquals("Test Band", t.artist)
        assertEquals("Test Concert", t.album)
        assertEquals(180, t.durationSec)
        assertEquals(24, t.bitDepth)
        assertEquals(96000, t.sampleRateHz)
        assertEquals(1200, t.kbps)
        assertEquals("https://ia800100.us.archive.org/12/items/test-item/02_song.flac", t.url)
    }

    @Test
    fun parseIdentifiersReadsDocsList() {
        val json = """{"response":{"docs":[{"identifier":"id-1"},{"identifier":"id-2"}]}}"""
        assertEquals(listOf("id-1", "id-2"), ArchiveFlacSource.parseIdentifiers(json))
    }
}
