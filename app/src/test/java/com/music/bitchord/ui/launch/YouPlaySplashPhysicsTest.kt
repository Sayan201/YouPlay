package com.music.bitchord.ui.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouPlaySplashPhysicsTest {

    @Test
    fun `timeline finishes at snappy total duration`() {
        assertEquals(1.36f, YouPlaySplashTimings.TOTAL_SEC, 0.001f)
        val sim = YouPlaySplashSimulation()
        var frame = sim.step(0f)
        assertFalse(frame.isDone)
        assertEquals(1f, frame.splashAlpha, 0.01f)

        var elapsed = 0f
        while (elapsed < YouPlaySplashTimings.TOTAL_SEC + 0.05f) {
            frame = sim.step(1f / 60f)
            elapsed += 1f / 60f
        }
        assertTrue(frame.isDone)
        assertEquals(0f, frame.splashAlpha, 0.001f)
        assertEquals(1.08f, frame.splashScale, 0.001f)
    }

    @Test
    fun `springs settle cleanly at rest before exit`() {
        val sim = YouPlaySplashSimulation()
        lateinit var frame: YouPlaySplashFrame
        repeat(56) {
            frame = sim.step(1f / 60f)
        }
        assertEquals(1f, frame.logoScale, 0.05f)
        assertEquals(0f, frame.yShiftX, 0.5f)
        assertEquals(0f, frame.yShiftY, 0.5f)
        assertEquals(0f, frame.playShiftX, 1.0f)
        assertEquals(1f, frame.playAlpha, 0.001f)
    }

    @Test
    fun `concentric ring and glint flash fire during lock-in window`() {
        val sim = YouPlaySplashSimulation()
        var maxRing = 0f
        var maxGlint = 0f
        repeat(80) {
            val f = sim.step(1f / 60f)
            if (f.ringAlpha > maxRing) maxRing = f.ringAlpha
            if (f.glintAlpha > maxGlint) maxGlint = f.glintAlpha
        }
        assertTrue("expected concentric ring pulse", maxRing > 0.5f)
        assertTrue("expected specular glint flash", maxGlint > 0.3f)
    }

    @Test
    fun `cold launch guard plays once per process and blocks warm or deep link launches`() {
        val fresh = ColdLaunchSplashGuard()
        assertTrue(fresh.tryClaim(hasSavedState = false, reducedMotion = false, isShortcutOrDeepLink = false))
        assertFalse(fresh.tryClaim(hasSavedState = false, reducedMotion = false, isShortcutOrDeepLink = false))
        assertTrue(fresh.markStarted())
        assertFalse(fresh.markStarted())

        val deepLink = ColdLaunchSplashGuard()
        assertFalse(deepLink.tryClaim(hasSavedState = false, reducedMotion = false, isShortcutOrDeepLink = true))
        assertFalse(deepLink.tryClaim(hasSavedState = false, reducedMotion = false, isShortcutOrDeepLink = false))

        val restored = ColdLaunchSplashGuard()
        assertFalse(restored.tryClaim(hasSavedState = true, reducedMotion = false, isShortcutOrDeepLink = false))

        val reduced = ColdLaunchSplashGuard()
        assertFalse(reduced.tryClaim(hasSavedState = false, reducedMotion = true, isShortcutOrDeepLink = false))
    }
}
