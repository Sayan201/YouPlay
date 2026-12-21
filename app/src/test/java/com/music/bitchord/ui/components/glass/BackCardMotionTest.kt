package com.music.bitchord.ui.components.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackCardMotionTest {

    @Test
    fun liftStartsAtZeroAndCompletesBeforeEndOfSwipe() {
        assertEquals(0f, BackCardMotion.lift(0f), 0.0001f)
        assertEquals(1f, BackCardMotion.lift(0.8f), 0.0001f)
        assertEquals(1f, BackCardMotion.lift(1f), 0.0001f)
        assertTrue(BackCardMotion.lift(0.4f) > 0.5f)
    }

    @Test
    fun awayStaysAtZeroThroughInitialLiftThenCompletesAtOne() {
        assertEquals(0f, BackCardMotion.away(0f), 0.0001f)
        assertEquals(0f, BackCardMotion.away(0.55f), 0.0001f)
        assertEquals(1f, BackCardMotion.away(1f), 0.0001f)
        assertTrue(BackCardMotion.away(0.775f) in 0.45f..0.55f)
    }

    @Test
    fun exhaleMotionTokensMatchFluidSettleCrispOrdering() {
        assertTrue(ExhaleMotion.FluidStiffness < ExhaleMotion.SettleStiffness)
        assertTrue(ExhaleMotion.SettleStiffness < ExhaleMotion.CrispStiffness)
        assertTrue(ExhaleMotion.FluidDamping < ExhaleMotion.SettleDamping)
        assertEquals(1f, ExhaleMotion.CrispDamping, 0.0001f)
    }
}
