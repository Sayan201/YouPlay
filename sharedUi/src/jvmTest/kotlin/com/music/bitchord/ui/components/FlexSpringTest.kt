package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlexSpringTest {
    @Test
    fun `underdamped spring overshoots and settles at target`() {
        val spring = FlexSpring(0f)
        var peak = 0f
        repeat(120) {
            spring.advance(1f / 60f, target = 1f, response = 0.34f, damping = 0.68f)
            if (spring.value > peak) peak = spring.value
        }
        assertTrue("Expected jelly overshoot > 1.0, got $peak", peak > 1.0f)
        assertTrue("Expected spring to settle at target", spring.restsAt(1f, 0.01f))
        assertEquals(1f, spring.value, 0.01f)
    }

    @Test
    fun `critically damped spring converges without overshooting`() {
        val spring = FlexSpring(0f)
        var peak = 0f
        repeat(120) {
            spring.advance(1f / 60f, target = 1f, response = 0.25f, damping = 1f)
            if (spring.value > peak) peak = spring.value
        }
        assertTrue("Expected no overshoot for damping=1, got $peak", peak <= 1.001f)
        assertEquals(1f, spring.value, 0.01f)
    }

    @Test
    fun `snap resets value and velocity`() {
        val spring = FlexSpring(0f)
        spring.push(50f)
        spring.snap(0.5f)
        assertEquals(0.5f, spring.value, 0f)
        assertEquals(0f, spring.velocity, 0f)
    }

    @Test
    fun `single slow step splits at cue boundary identically to separate steps`() {
        val panel = Rect(0f, 100f, 300f, 500f)
        val button = Rect(240f, 20f, 288f, 68f)

        val coarse = LiquidMorph().apply {
            place(panel = panel, button = button, cornerPx = 24f, anchorY = 0f, density = 1f)
            open()
            step(0.1f)
        }
        val split = LiquidMorph().apply {
            place(panel = panel, button = button, cornerPx = 24f, anchorY = 0f, density = 1f)
            open()
            step(0.055f)
            step(0.045f)
        }

        assertEquals(split.share(), coarse.share(), 1e-4f)
        val splitDrop = split.drops().panel
        val coarseDrop = coarse.drops().panel
        assertEquals(splitDrop.left, coarseDrop.left, 1e-2f)
        assertEquals(splitDrop.top, coarseDrop.top, 1e-2f)
        assertEquals(splitDrop.width, coarseDrop.width, 1e-2f)
        assertEquals(splitDrop.height, coarseDrop.height, 1e-2f)
    }
}
