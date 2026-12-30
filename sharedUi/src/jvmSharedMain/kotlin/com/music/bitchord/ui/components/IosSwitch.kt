/*
 * Adapted from Dial (https://github.com/steeben/Dial) by steeben.
 * Copyright (C) 2026 Shivanshu (code4nigel) <https://github.com/code4nigel/ChordPlay>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Provides the frosted glass opacity multiplier driven by Liquid Glass settings on Android.
 * Defaults to `1f` on platforms or previews without Liquid Glass density scaling.
 */
val LocalFrostedGlassDensity = staticCompositionLocalOf { 1f }

/**
 * Optional platform renderer for Android's real backdrop-refracting glass-droplet toggle
 * when Premium Glass is enabled. Null falls back to the pure-Canvas [IosSwitch].
 */
typealias PremiumSwitchRenderer = @Composable (
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    darkSurface: Boolean,
    accentOverride: Color?,
) -> Unit

val LocalPremiumSwitchRenderer = staticCompositionLocalOf<PremiumSwitchRenderer?> { null }

/**
 * Liquid-glass capsule switch adapted from ozyern/exhale's `LiquidToggle`
 * (`Kyant0/AndroidLiquidGlass` physics) for KMP: supports both tap and
 * horizontal drag-to-toggle, damped spring travel, velocity stretch/squash,
 * translucent clear-glass lens swelling under the finger, and soft inner/outer
 * specular rims. Uses pure Canvas/draw modifiers so long Settings lists scroll
 * without per-switch offscreen blur captures.
 */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") colors: SwitchColors? = null,
    darkSurface: Boolean? = null,
    accentOverride: Color? = null,
) {
    val dark = darkSurface ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    val premiumRenderer = LocalPremiumSwitchRenderer.current
    if (premiumRenderer != null) {
        premiumRenderer(checked, onCheckedChange, modifier, enabled, dark, accentOverride)
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val host = AppUi.hostOrNull
    val reduceAnimation = if (host != null) {
        host.reduceAnimation.collectAsStateWithLifecycle().value
    } else {
        false
    }

    val density = LocalFrostedGlassDensity.current
    val uiDensity = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    val travelPx = with(uiDensity) { (TrackWidth - ThumbWidth - ThumbPadding * 2).toPx() }.coerceAtLeast(1f)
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
                animatedPos.animateTo(target, spring(dampingRatio = 0.72f, stiffness = 480f))
            }
        }
    }

    val isHeld = pressed || dragging
    val pressProgress by animateFloatAsState(
        targetValue = if (isHeld && !reduceAnimation) 1f else 0f,
        animationSpec = if (reduceAnimation) snap() else spring(dampingRatio = 0.85f, stiffness = 850f),
        label = "iosSwitchPress",
    )
    val thumbScaleX by animateFloatAsState(
        targetValue = if (isHeld && !reduceAnimation) 1.24f else 1f,
        animationSpec = if (reduceAnimation) snap() else spring(dampingRatio = 0.6f, stiffness = 320f),
        label = "iosSwitchScaleX",
    )
    val thumbScaleY by animateFloatAsState(
        targetValue = if (isHeld && !reduceAnimation) 1.18f else 1f,
        animationSpec = if (reduceAnimation) snap() else spring(dampingRatio = 0.68f, stiffness = 320f),
        label = "iosSwitchScaleY",
    )

    val pos = if (dragging) dragFraction else animatedPos.value
    val velocityDeform = if (reduceAnimation) 0f else (abs(animatedPos.velocity) * 0.045f).coerceIn(0f, 0.16f)

    val accent = accentOverride ?: MaterialTheme.colorScheme.primary
    val offTrack = frostedTrackTint(dark, density)
    val onTrack = frostedOnTint(dark, density, accent)
    val track = lerpColor(offTrack, onTrack, pos.coerceIn(0f, 1f))
    val trackRim = if (dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.58f)
    val thumbClarity = lerp(1f, 0.34f, pressProgress)
    val thumbFill = Color.White.copy(alpha = thumbAlpha(dark) * thumbClarity)

    val haptics = rememberHaptics()
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(checked) {
        if (settled) haptics.play(if (checked) Haptic.ToggleOn else Haptic.ToggleOff)
        settled = true
    }

    val dragModifier = if (onCheckedChange != null && enabled) {
        Modifier.pointerInput(travelPx, ltr) {
            detectHorizontalDragGestures(
                onDragStart = {
                    dragging = true
                    dragFraction = if (currentChecked) 1f else 0f
                },
                onDragCancel = {
                    dragging = false
                    val restore = if (currentChecked) 1f else 0f
                    dragFraction = restore
                    scope.launch { animatedPos.animateTo(restore, spring(0.72f, 480f)) }
                },
                onDragEnd = {
                    val next = dragFraction >= 0.5f
                    dragging = false
                    scope.launch {
                        animatedPos.snapTo(dragFraction)
                        animatedPos.animateTo(if (next) 1f else 0f, spring(0.72f, 480f))
                    }
                    if (next != currentChecked) {
                        currentOnChange?.invoke(next)
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    val delta = dragAmount / travelPx
                    dragFraction = (if (ltr) dragFraction + delta else dragFraction - delta).coerceIn(0f, 1f)
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(
                if (onCheckedChange != null) {
                    Modifier.minimumInteractiveComponentSize().toggleable(
                        value = checked,
                        enabled = enabled,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            )
            .then(dragModifier)
            .size(TrackWidth, TrackHeight)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(color = track, cornerRadius = radius)
                drawRoundRect(brush = TRACK_SHEEN, cornerRadius = radius)
                // Soft inner track highlight along bottom edge when pressed.
                if (pressProgress > 0.01f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.White.copy(alpha = 0.22f * pressProgress),
                        ),
                        cornerRadius = radius,
                    )
                }
            }
            .border(SWITCH_GLASS_EDGE_WIDTH, trackRim, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    val x = ThumbPadding.toPx() + travelPx * pos.coerceIn(0f, 1f)
                    translationX = if (ltr) x else -x
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    scaleX = thumbScaleX * (1f + velocityDeform)
                    scaleY = thumbScaleY * (1f - velocityDeform * 0.65f)
                }
                .size(ThumbWidth, ThumbHeight)
                .shadow(
                    elevation = lerp(2f, 5f, pressProgress).dp,
                    shape = CircleShape,
                    clip = false,
                )
                .drawBehind {
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(color = thumbFill, cornerRadius = radius)
                    drawRoundRect(brush = THUMB_SHEEN, cornerRadius = radius)
                    // Specular liquid-glass lens ring that emerges as the thumb turns clear under touch.
                    if (pressProgress > 0.01f) {
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                0f to Color.White.copy(alpha = 0.85f * pressProgress),
                                0.45f to Color.White.copy(alpha = 0.14f * pressProgress),
                                1f to Color.White.copy(alpha = 0.65f * pressProgress),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            ),
                            cornerRadius = radius,
                            style = Stroke(width = 1.1.dp.toPx()),
                        )
                    }
                }
                .border(SWITCH_GLASS_EDGE_WIDTH, THUMB_RIM, CircleShape),
        )
    }
}

fun Modifier.frostedGlassFill(tint: Color, shape: Shape, dark: Boolean): Modifier =
    this
        .clip(shape)
        .background(tint, shape)
        .background(TRACK_SHEEN, shape)
        .border(SWITCH_GLASS_EDGE_WIDTH, if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.55f), shape)

fun thumbAlpha(dark: Boolean): Float = if (dark) 0.84f else 0.9f

fun frostedTrackTint(dark: Boolean, density: Float): Color =
    if (dark) Color.White.copy(alpha = (0.16f * density).coerceIn(0f, 1f))
    else Color.Black.copy(alpha = (0.09f * density).coerceIn(0f, 1f))

fun frostedOnTint(dark: Boolean, density: Float, accent: Color? = null): Color {
    val chroma = accent?.let {
        maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue)
    } ?: 0f
    val baseColor = if (accent != null && chroma >= 0.08f) {
        accent
    } else if (dark) {
        Color(0xFF30D158)
    } else {
        Color(0xFF34C759)
    }
    return baseColor.copy(alpha = (ON_TRACK_ALPHA * density).coerceIn(0f, 1f))
}

const val ON_TRACK_ALPHA = 0.80f

private val TRACK_SHEEN = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.20f),
    0.55f to Color.White.copy(alpha = 0.03f),
    1f to Color.Transparent,
)

val THUMB_SHEEN = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.55f),
    0.5f to Color.White.copy(alpha = 0.08f),
    1f to Color.Black.copy(alpha = 0.06f),
)

val THUMB_RIM = Color.White.copy(alpha = 0.7f)

private val SWITCH_GLASS_EDGE_WIDTH = 0.5.dp
private val TrackWidth = 58.dp
private val TrackHeight = 28.dp
private val ThumbWidth = 36.dp
private val ThumbHeight = 24.dp
private val ThumbPadding = 2.dp
