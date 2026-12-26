/*
 * Ported from Laya (https://github.com/impin2rex/Laya) / BitChord.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

/**
 * JVM/Desktop uses the smooth alpha + BlurEffect fallback so sharedUi stays decoupled from
 * Skiko's shader API across CMP 1.10.3 (Windows) and 1.12.0 (Linux).
 */
internal actual fun autoMixMaskShader(seedX: Float, seedY: Float): AutoMixMaskShader? = null

internal actual val blurEffectSupported: Boolean = true

/** Never hardware-backed on JVM. */
internal actual fun softwareDrawable(image: coil3.Image): coil3.Image = image
