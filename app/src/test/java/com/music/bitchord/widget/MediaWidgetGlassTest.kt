package com.music.bitchord.widget

import com.music.bitchord.data.NerdStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaWidgetGlassTest {

    @Test
    fun `formatQualityBadge reports honest decoder labels`() {
        assertNull(MediaWidgetSnapshot.formatQualityBadge(null))
        assertEquals(
            "Hi-Res FLAC",
            MediaWidgetSnapshot.formatQualityBadge(
                NerdStats.Snapshot(mimeType = "audio/flac", bitrateKbps = 2100, sampleRateHz = 96_000, channels = 2, bitDepth = 24),
            ),
        )
        assertEquals(
            "FLAC",
            MediaWidgetSnapshot.formatQualityBadge(
                NerdStats.Snapshot(mimeType = "audio/flac", bitrateKbps = 900, sampleRateHz = 44_100, channels = 2, bitDepth = 16),
            ),
        )
        assertEquals(
            "Opus · 160k",
            MediaWidgetSnapshot.formatQualityBadge(
                NerdStats.Snapshot(mimeType = "audio/opus", bitrateKbps = 160, sampleRateHz = 48_000, channels = 2),
            ),
        )
        assertEquals(
            "Dolby Atmos",
            MediaWidgetSnapshot.formatQualityBadge(
                NerdStats.Snapshot(mimeType = "audio/eac3-joc", bitrateKbps = 768, sampleRateHz = 48_000, channels = 6),
            ),
        )
    }

    @Test
    fun `formatDurationSummary and formatClock match widget display`() {
        assertEquals("0m listened", MediaWidgetGlass.formatDurationSummary(0L))
        assertEquals("38m listened", MediaWidgetGlass.formatDurationSummary(38 * 60_000L))
        assertEquals("4h listened", MediaWidgetGlass.formatDurationSummary(4 * 3_600_000L))
        assertEquals("4h 22m listened", MediaWidgetGlass.formatDurationSummary((4 * 60 + 22) * 60_000L))
        assertEquals("0:05", MediaWidgetGlass.formatClock(5_000L))
        assertEquals("3:42", MediaWidgetGlass.formatClock(222_000L))
    }
}
