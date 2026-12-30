package com.music.bitchord.ui.components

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
}
