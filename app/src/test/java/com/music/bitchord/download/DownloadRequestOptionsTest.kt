package com.music.bitchord.download

import com.music.bitchord.data.settings.DownloadFormat
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRequestOptionsTest {

    @Test
    fun `supportedFormatsFor excludes M4A for FLAC-only built-in sources`() {
        assertEquals(
            listOf(DownloadFormat.AUTO, DownloadFormat.MP3),
            DownloadRequestOptions.supportedFormatsFor(SourceKind.QOBUZ),
        )
        assertEquals(
            listOf(DownloadFormat.AUTO, DownloadFormat.MP3),
            DownloadRequestOptions.supportedFormatsFor(SourceKind.TIDAL),
        )
        assertEquals(DownloadFormat.entries, DownloadRequestOptions.supportedFormatsFor(SourceKind.APPLE_MUSIC))
        assertEquals(DownloadFormat.entries, DownloadRequestOptions.supportedFormatsFor(SourceKind.YOUTUBE))
        assertEquals(DownloadFormat.entries, DownloadRequestOptions.supportedFormatsFor(null))
    }

    @Test
    fun `coerceFormat falls back to AUTO when source cannot supply M4A`() {
        assertEquals(DownloadFormat.AUTO, DownloadRequestOptions.coerceFormat(DownloadFormat.M4A, SourceKind.QOBUZ))
        assertEquals(DownloadFormat.AUTO, DownloadRequestOptions.coerceFormat(DownloadFormat.M4A, SourceKind.TIDAL))
        assertEquals(DownloadFormat.MP3, DownloadRequestOptions.coerceFormat(DownloadFormat.MP3, SourceKind.QOBUZ))
        assertEquals(DownloadFormat.M4A, DownloadRequestOptions.coerceFormat(DownloadFormat.M4A, SourceKind.APPLE_MUSIC))
    }

    @Test
    fun `supportedQualitiesFor matches each source capability`() {
        assertEquals(
            listOf(DownloadQuality.LOSSLESS, DownloadQuality.HIGH, DownloadQuality.STANDARD),
            DownloadRequestOptions.supportedQualitiesFor(null, DownloadFormat.AUTO),
        )
        assertEquals(
            listOf(DownloadQuality.HIGH, DownloadQuality.STANDARD),
            DownloadRequestOptions.supportedQualitiesFor(SourceKind.YOUTUBE, DownloadFormat.AUTO),
        )
        assertEquals(
            listOf(DownloadQuality.HIGH),
            DownloadRequestOptions.supportedQualitiesFor(SourceKind.JIOSAAVN, DownloadFormat.AUTO),
        )
        assertEquals(
            listOf(DownloadQuality.LOSSLESS),
            DownloadRequestOptions.supportedQualitiesFor(SourceKind.QOBUZ, DownloadFormat.AUTO),
        )
        assertEquals(
            listOf(DownloadQuality.HIGH, DownloadQuality.STANDARD),
            DownloadRequestOptions.supportedQualitiesFor(SourceKind.QOBUZ, DownloadFormat.MP3),
        )
        assertEquals(
            listOf(DownloadQuality.LOSSLESS, DownloadQuality.HIGH),
            DownloadRequestOptions.supportedQualitiesFor(SourceKind.ADDON, DownloadFormat.AUTO),
        )
    }

    @Test
    fun `coerceQuality picks nearest supported tier`() {
        assertEquals(
            DownloadQuality.HIGH,
            DownloadRequestOptions.coerceQuality(DownloadQuality.LOSSLESS, SourceKind.YOUTUBE, DownloadFormat.AUTO),
        )
        assertEquals(
            DownloadQuality.LOSSLESS,
            DownloadRequestOptions.coerceQuality(DownloadQuality.HIGH, SourceKind.TIDAL, DownloadFormat.AUTO),
        )
        assertEquals(
            DownloadQuality.HIGH,
            DownloadRequestOptions.coerceQuality(DownloadQuality.STANDARD, SourceKind.JIOSAAVN, DownloadFormat.AUTO),
        )
    }

    @Test
    fun `satisfiesRequestedQuality enforces strict lossless when fallback disabled`() {
        val flac = StreamFormat(codec = "flac", bitDepth = 24, sampleRateHz = 96_000)
        val aac = StreamFormat(codec = "aac", kbps = 320)
        val atmos = StreamFormat(codec = "eac3-joc", kbps = 768)

        assertTrue(DownloadRequestOptions.satisfiesRequestedQuality(flac, DownloadQuality.LOSSLESS, false))
        assertTrue(DownloadRequestOptions.satisfiesRequestedQuality(atmos, DownloadQuality.LOSSLESS, false))
        assertFalse(DownloadRequestOptions.satisfiesRequestedQuality(aac, DownloadQuality.LOSSLESS, false))
        assertTrue(DownloadRequestOptions.satisfiesRequestedQuality(aac, DownloadQuality.LOSSLESS, true))
        assertTrue(DownloadRequestOptions.satisfiesRequestedQuality(aac, DownloadQuality.HIGH, false))
    }
}
