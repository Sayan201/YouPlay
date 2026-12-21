/*
 * Copyright (C) 2026 ozyern and contributors <https://github.com/ozyern/exhale>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.music.bitchord.ui.components.glass

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Velocity-preserving spring tokens for liquid glass surfaces, ported from
 * ozyern/exhale. Every curve carries over whatever velocity it interrupts,
 * so a finger can catch a surface halfway and release it again cleanly.
 */
object ExhaleMotion {
    /** A lens under a finger: a dock droplet, a pressed pill. Swells past its size and rings once. */
    const val FluidStiffness = 300f
    const val FluidDamping = 0.6f

    /** Glass arriving: a menu spreading, a sheet docking, a cancelled back gesture settling. */
    const val SettleStiffness = 600f
    const val SettleDamping = 0.86f

    /** Glass leaving, or a fade riding along with something moving. Never overshoots. */
    const val CrispStiffness = 900f
    const val CrispDamping = 1f

    fun <T> fluid(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(FluidDamping, FluidStiffness, visibilityThreshold)

    fun <T> settle(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(SettleDamping, SettleStiffness, visibilityThreshold)

    fun <T> crisp(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(CrispDamping, CrispStiffness, visibilityThreshold)
}
