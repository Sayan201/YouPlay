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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * White light caught in the bevel of a glass pane: it pools at the top-left
 * corner, answers at the bottom-right, and softens along the sides between them.
 * Built up in two overlapping clipped strokes so it fades inward instead of
 * ending in a harsh line.
 */
fun Modifier.specularRim(
    shape: Shape,
    strength: Float = 0.55f,
    width: Dp = 0.8.dp,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val edge = Path().apply { addOutline(outline) }
    val light = Brush.linearGradient(
        0f to Color.White,
        0.3f to Color.White.copy(alpha = 0.16f),
        0.7f to Color.White.copy(alpha = 0.10f),
        1f to Color.White.copy(alpha = 0.7f),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    onDrawWithContent {
        drawContent()
        clipPath(edge) {
            BevelSteps.forEach { (reach, share) ->
                drawPath(edge, light, alpha = strength * share, style = Stroke(width.toPx() * reach * 2f))
            }
        }
    }
}

/** How far in each layer of the bevel reaches, in widths, and its share of the light. */
private val BevelSteps = listOf(1f to 0.55f, 1.8f to 0.18f)

/**
 * Glass lights up under the finger: the pane lifts softly with an additive sheen
 * and a radial spot tracks the touch, clipped to [shape]. Watches touches without
 * consuming clicks or drags.
 */
@Composable
fun Modifier.touchGlow(
    shape: Shape,
    reach: Float = 1.5f,
    sheenAlpha: Float = 0.08f,
    spotAlpha: Float = 0.15f,
    releasePulse: Boolean = false,
): Modifier {
    val scope = rememberCoroutineScope()
    val glow = remember(scope, reach, sheenAlpha, spotAlpha, releasePulse) {
        InteractiveHighlight(
            animationScope = scope,
            radiusScale = reach,
            sheenAlpha = sheenAlpha,
            spotAlpha = spotAlpha,
            releasePulse = releasePulse,
        )
    }
    return clip(shape).then(glow.modifier).then(glow.watchModifier)
}
