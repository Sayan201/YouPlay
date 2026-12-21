/*
 * Copyright 2026, compose-miuix-ui contributors (Apache-2.0)
 * Adapted from ozyern/exhale (GPL-3.0) <https://github.com/ozyern/exhale>
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.music.bitchord.ui.components.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Draws a press-driven additive sheen and a soft finger-tracking radial glow
 * across a glass surface. Drawing and pointer observation live in separate
 * modifiers so [watchModifier] can track touches without consuming clicks or drags.
 */
class InteractiveHighlight(
    private val animationScope: CoroutineScope,
    private val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
    private val radiusScale: Float = 1.5f,
    private val sheenAlpha: Float = 0.08f,
    private val spotAlpha: Float = 0.15f,
    /**
     * When true, releasing sends a soft additive ring radiating from the last
     * touch point as it fades out.
     */
    private val releasePulse: Boolean = false,
) {
    private val pulse = Animatable(1f)
    private var pulseCenter = Offset.Zero
    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var startPosition = Offset.Zero

    val pressProgress: Float get() = pressProgressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    val modifier: Modifier = Modifier.drawWithContent {
        val r = pulse.value
        if (releasePulse && r < 1f) {
            val base = (size.minDimension * radiusScale).coerceAtLeast(1f)
            val ring = base * (0.5f + 1.3f * r)
            val a = spotAlpha * 1.1f * (1f - r)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = a * 0.35f),
                        0.6f to Color.White.copy(alpha = a),
                        1.0f to Color.White.copy(alpha = 0f),
                    ),
                    center = Offset(
                        pulseCenter.x.coerceIn(0f, size.width),
                        pulseCenter.y.coerceIn(0f, size.height),
                    ),
                    radius = ring,
                ),
                blendMode = BlendMode.Plus,
            )
        }
        val progress = pressProgressAnimation.value
        if (progress > 0f) {
            // Plus blending lifts sampled luminance without flattening backdrop detail.
            drawRect(
                color = Color.White.copy(alpha = sheenAlpha * progress),
                blendMode = BlendMode.Plus,
            )
            val pos = position(size, positionAnimation.value)
            val radius = (size.minDimension * radiusScale).coerceAtLeast(1f)
            val center = Offset(
                x = pos.x.coerceIn(0f, size.width),
                y = pos.y.coerceIn(0f, size.height),
            )
            val spotColor = Color.White.copy(alpha = spotAlpha * progress)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to spotColor,
                        0.5f to spotColor,
                        1.0f to Color.White.copy(alpha = 0f),
                    ),
                    center = center,
                    radius = radius,
                ),
                blendMode = BlendMode.Plus,
            )
        }
        drawContent()
    }

    /**
     * Observes every touch passing through the pane on [PointerEventPass.Initial]
     * without consuming any event, so buttons, tabs, and horizontal drags underneath
     * continue to work normally.
     */
    val watchModifier: Modifier = Modifier.pointerInput(animationScope) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            startPosition = down.position
            animationScope.launch {
                launch { positionAnimation.snapTo(down.position) }
                launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            }
            var last = down.position
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pointer = event.changes.firstOrNull { it.id == down.id }
                if (pointer == null || !pointer.pressed) {
                    val end = pointer?.position ?: last
                    if (releasePulse) {
                        pulseCenter = end
                        animationScope.launch {
                            pulse.snapTo(0f)
                            pulse.animateTo(1f, spring(1f, 180f, 0.005f))
                        }
                    }
                    animationScope.launch {
                        pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec)
                    }
                    break
                }
                last = pointer.position
                animationScope.launch {
                    positionAnimation.animateTo(last, positionAnimationSpec)
                }
            }
        }
    }
}
