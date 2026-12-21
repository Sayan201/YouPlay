/*
 * Adapted from Kyant0/AndroidLiquidGlass (Apache-2.0) and ozyern/exhale (GPL-3.0)
 * <https://github.com/ozyern/exhale>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.lens
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.highlight.HighlightStyle
import com.music.bitchord.ui.components.backdrop.shadow.InnerShadow
import com.music.bitchord.ui.components.backdrop.shadow.Shadow
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val TrackWidth = 58.dp
private val TrackHeight = 30.dp
private val ThumbWidth = 34.dp
private val ThumbHeight = 25.dp
private val ThumbPadding = 2.5.dp

/**
 * Real Android 13+ refracting glass-droplet toggle used when **Premium Glass**
 * is enabled. Captures its own tiny pill track into a local [LayerBackdrop] so
 * the translucent thumb genuinely refracts the track behind it with rainbow
 * chromatic dispersion at rest and while dragged.
 */
@Composable
fun AndroidLiquidToggle(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    darkSurface: Boolean = true,
    accentOverride: Color? = null,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val glassLightAngle = LocalGlassLight.current
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()

    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    val travelPx = with(density) { (TrackWidth - ThumbWidth - ThumbPadding * 2).toPx() }.coerceAtLeast(1f)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val animatedPos = remember { Animatable(if (checked) 1f else 0f) }

    LaunchedEffect(checked, dragging, reduceAnimation) {
        if (!dragging) {
            val target = if (checked) 1f else 0f
            dragFraction = target
            if (reduceAnimation) {
                animatedPos.snapTo(target)
            } else {
                animatedPos.animateTo(target, spring(dampingRatio = 0.68f, stiffness = 420f))
            }
        }
    }

    val isHeld = pressed || dragging
    val pressProgress by animateFloatAsState(
        targetValue = if (isHeld && enabled) 1f else 0f,
        animationSpec = if (reduceAnimation) snap() else spring(dampingRatio = 0.58f, stiffness = 500f),
        label = "liquidTogglePress",
    )

    val accent = accentOverride ?: if (darkSurface) Color(0xFF30D158) else Color(0xFF34C759)
    val offTrack = if (darkSurface) Color(0xFF787880).copy(alpha = 0.36f) else Color(0xFF787878).copy(alpha = 0.22f)
    val targetTrack = if (checked) accent else offTrack
    val animatedTrack by animateColorAsState(
        targetValue = targetTrack,
        animationSpec = if (reduceAnimation) snap() else spring(stiffness = 500f),
        label = "liquidToggleTrack",
    )

    val trackBackdrop = rememberLayerBackdrop()
    val lensHeightPx = with(density) { 10.dp.toPx() }
    val lensAmountPx = with(density) { 16.dp.toPx() }
    val thumbBlurPx = with(density) { 0.8.dp.toPx() }

    val baseModifier = if (onCheckedChange != null) {
        modifier
            .minimumInteractiveComponentSize()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = {
                    haptics.play(if (it) Haptic.ToggleOn else Haptic.ToggleOff)
                    onCheckedChange(it)
                },
            )
            .pointerInput(enabled, ltr, travelPx) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        dragFraction = if (currentChecked) 1f else 0f
                    },
                    onDragCancel = {
                        dragging = false
                        val target = if (currentChecked) 1f else 0f
                        dragFraction = target
                        scope.launch { animatedPos.animateTo(target, ExhaleMotion.crisp()) }
                    },
                    onDragEnd = {
                        dragging = false
                        val next = dragFraction >= 0.5f
                        if (next != currentChecked) {
                            haptics.play(if (next) Haptic.ToggleOn else Haptic.ToggleOff)
                            currentOnChange?.invoke(next)
                        } else {
                            val target = if (currentChecked) 1f else 0f
                            scope.launch { animatedPos.animateTo(target, ExhaleMotion.crisp()) }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val delta = (if (ltr) dragAmount else -dragAmount) / travelPx
                        val next = (dragFraction + delta).coerceIn(0f, 1f)
                        dragFraction = next
                        scope.launch { animatedPos.snapTo(next) }
                    },
                )
            }
    } else {
        modifier
    }

    Box(
        modifier = baseModifier
            .width(TrackWidth)
            .height(TrackHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track recorded into its own small layer so the sibling thumb droplet
        // refracts the exact green / grey capsule right underneath it.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .layerBackdrop(trackBackdrop)
                .drawBehind {
                    val r = size.height / 2f
                    drawRoundRect(
                        color = animatedTrack,
                        cornerRadius = CornerRadius(r, r),
                    )
                    // Subtle inner lip glow at the bottom of the track for depth.
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.22f),
                            0.5f to Color.Transparent,
                            1f to Color.White.copy(alpha = if (checked) 0.14f else 0.08f),
                        ),
                        cornerRadius = CornerRadius(r, r),
                    )
                },
        )

        // Real refracting glass-droplet thumb — translucent with rainbow edge dispersion
        // even at rest, matching exhale's LiquidToggle look.
        Box(
            modifier = Modifier
                .offset {
                    val p = if (dragging) dragFraction else animatedPos.value
                    val baseX = ThumbPadding.toPx() + travelPx * p
                    val x = if (ltr) baseX else (TrackWidth.toPx() - ThumbWidth.toPx() - baseX)
                    IntOffset(x.roundToInt(), 0)
                }
                .size(width = ThumbWidth, height = ThumbHeight)
                .graphicsLayer {
                    val speed = abs(animatedPos.velocity).coerceIn(0f, 8f) / 8f
                    val swell = lerp(1f, 1.24f, pressProgress)
                    scaleX = swell + speed * 0.10f
                    scaleY = lerp(1f, 1.18f, pressProgress) - speed * 0.05f
                    transformOrigin = TransformOrigin.Center
                }
                .drawBackdrop(
                    backdrop = trackBackdrop,
                    shape = { CircleShape },
                    effects = {
                        blur(thumbBlurPx)
                        lens(
                            refractionHeight = lensHeightPx,
                            refractionAmount = lensAmountPx,
                            depthEffect = true,
                            chromaticAberration = true,
                            chromaticAberrationAmount = 1.75f,
                        )
                    },
                    highlight = {
                        Highlight(
                            style = HighlightStyle.Default(
                                color = Color.White.copy(alpha = 0.72f),
                                angle = glassLightAngle(),
                                falloff = 1.2f,
                            ),
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 5.dp,
                            offset = DpOffset(0.dp, 2.dp),
                            color = Color.Black.copy(alpha = 0.28f),
                        )
                    },
                    innerShadow = {
                        InnerShadow(
                            radius = 3.dp,
                            offset = DpOffset(0.dp, 1.dp),
                            color = Color.White.copy(alpha = 0.26f),
                        )
                    },
                    onDrawSurface = {
                        val pos = if (dragging) dragFraction else animatedPos.value
                        // Translucent clear-glass droplet when ON so the refracted green
                        // shines right through; soft frosted glass when OFF for contrast.
                        val onAlpha = lerp(0.18f, 0.08f, pressProgress)
                        val offAlpha = lerp(if (darkSurface) 0.74f else 0.90f, 0.20f, pressProgress)
                        val fill = lerpColor(Color.White.copy(alpha = offAlpha), Color.White.copy(alpha = onAlpha), pos)
                        drawRect(color = fill, size = size)
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.34f),
                                0.55f to Color.Transparent,
                                1f to Color.White.copy(alpha = 0.16f),
                            ),
                            size = size,
                        )
                    },
                ),
        )
    }
}
