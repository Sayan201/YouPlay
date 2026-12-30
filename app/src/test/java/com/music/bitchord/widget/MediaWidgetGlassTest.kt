package com.music.bitchord.widget

import com.music.bitchord.data.NerdStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `compact 2x2 vinyl layout avoids overlapping transport controls and metadata`() {
        val density = 3f
        val w = (180 * density).toInt()
        val h = (176 * density).toInt()
        val bar = MediaWidgetGlass.compactCometBarBounds(w, h, density)
        assertNotNull(bar)
        val (left, right, centerY) = bar!!
        assertEquals(12f * density, left, 0.01f)
        // Must clear the 104dp transport cluster + 8dp tip glow margin.
        assertTrue(right <= w - MediaWidgetGlass.COMPACT_BUTTON_RESERVE_DP * density + 0.01f)
        // Must align vertically with the 30dp play/pause button center (10dp bottom pad + 15dp).
        assertEquals(h - 25f * density, centerY, 0.01f)

        // Ultra-narrow widget omits the bar rather than colliding with the previous button.
        assertNull(MediaWidgetGlass.compactCometBarBounds((120 * density).toInt(), h, density))

        // Shorter 2x2 card reserves room below the sleeve for title, artist+pill row, and buttons.
        val shortH = (150 * density).toInt()
        val sleeve = MediaWidgetGlass.compactSleeveSize(w, shortH, density)
        assertTrue(12f * density + sleeve <= shortH - 72f * density + 0.01f)
    }

    @Test
    fun `vinyl glass picks wide layout only for genuinely wide spans`() {
        // Tablet 2×2 (~240×220dp) stays compact instead of collapsing into wide layout.
        assertFalse(MediaWidgetGlass.useWideVinylLayout(240, 220))
        assertFalse(MediaWidgetGlass.useWideVinylLayout(260, 210))
        // Phone 2×2 stays compact.
        assertFalse(MediaWidgetGlass.useWideVinylLayout(160, 160))
        // Phone 3×2 (~250×150dp) uses wide layout without Shuffle so Next never clips.
        assertTrue(MediaWidgetGlass.useWideVinylLayout(250, 150))
        assertFalse(MediaWidgetGlass.showWideShuffle(250))
        // Phone 4×2 & tablet 4×2 use wide layout with Shuffle.
        assertTrue(MediaWidgetGlass.useWideVinylLayout(340, 150))
        assertTrue(MediaWidgetGlass.showWideShuffle(340))
        assertTrue(MediaWidgetGlass.useWideVinylLayout(560, 220))
        assertTrue(MediaWidgetGlass.showWideShuffle(560))

        // Narrow 2×2 (110–137dp) switches to compact-narrow without Comet margin.
        assertTrue(MediaWidgetGlass.useNarrowCompactVinyl(110))
        assertTrue(MediaWidgetGlass.useNarrowCompactVinyl(116))
        assertFalse(MediaWidgetGlass.useNarrowCompactVinyl(160))

        // Bento uses compact-height layout under 185dp so Quick Mixes stay visible down to 132dp.
        assertTrue(MediaWidgetGlass.useCompactBento(132))
        assertTrue(MediaWidgetGlass.useCompactBento(160))
        assertFalse(MediaWidgetGlass.useCompactBento(210))
    }
}
