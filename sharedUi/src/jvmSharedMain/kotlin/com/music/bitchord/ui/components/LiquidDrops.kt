/*
 * Smooth-min metaball mask & specular glass rim for [GlassDrops].
 *
 * AGSL shader adapted from Yahel0506/Auden (GPL-3.0) & IPR (https://github.com/ktiays/IPR, MIT).
 * Copyright (c) 2026 ktiays.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Masks the content drawn inside this modifier to the smooth-min (`smin`) metaball union
 * of [drops] and paints a directional Fresnel glass rim along the merged contour.
 *
 * - On Android 13+ (API 33+): uses an AGSL `RuntimeShader` for a true pixel-smooth gooey neck.
 * - On Android 8–12 & Desktop JVM: falls back to `Path.combine(PathOperation.Union, ...)`.
 */
@Composable
expect fun Modifier.liquidDropsMask(
    drops: () -> GlassDrops,
    rimColor: Color,
    enabled: Boolean = true,
    premium: Boolean = false,
): Modifier
