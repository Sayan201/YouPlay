/*
 * Copyright (C) 2026 YouPlay contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Reusable paths for [drawColorOsScrubber] and [drawOneUiScrubber] so frames allocate nothing. */
internal class ExtendedScrubberPaths {
    val cometOuter = Path()
    val cometMid = Path()
    val cometCore = Path()
    val cometSkirt = Path()
    val waveA = Path()
    val waveB = Path()
    val waveC = Path()
}

/** Fallback warm luminous accents used when a compact [ThinSlider] lacks an explicit artwork palette. */
internal val DefaultSeekbarAccents = ChordPlayLiftedAccents(
    primary = Color(0xFFFF8F70),
    secondary = Color(0xFFFFBE8A),
    highlight = Color(0xFFFFE4C4),
    filament = Color(0xFFFFF8EC),
)

/**
 * ColorOS-style shooting comet star seekbar:
 * - Thin frosted rounded inactive track spanning full width.
 * - A soft volumetric light cone / comet plume fanning upward (and softly below) from the
 *   origin tail to the bright leading edge, with NO bulky round thumb dot while idle.
 * - Crisp active bar ramping from muted album-art tint into pure luminous white at the tip.
 */
internal fun DrawScope.drawColorOsScrubber(
    progress: Float,
    isDragging: Boolean,
    accents: ChordPlayLiftedAccents,
    paths: ExtendedScrubberPaths,
    idleTrackHeightPx: Float = 4.0.dp.toPx(),
    activeTrackHeightPx: Float = 5.2.dp.toPx(),
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val clamped = progress.coerceIn(0f, 1f)
    val baseY = h * 0.64f
    val trackH = if (isDragging) activeTrackHeightPx else idleTrackHeightPx
    val halfTrack = trackH / 2f
    val corner = CornerRadius(halfTrack, halfTrack)

    // 1. Flat frosted rounded inactive track
    drawRoundRect(
        color = Color.White.copy(alpha = if (isDragging) 0.34f else 0.28f),
        topLeft = Offset(0f, baseY - halfTrack),
        size = Size(w, trackH),
        cornerRadius = corner,
    )

    if (clamped <= 0.002f) return
    val headX = (clamped * w).coerceIn(trackH, w)
    val plumeLen = minOf(headX, max(w * 0.62f, 96.dp.toPx()))
    val tailX = (headX - plumeLen).coerceAtLeast(0f)
    val maxUp = (baseY - 1.5.dp.toPx()).coerceIn(6.dp.toPx(), 16.dp.toPx()) * (if (isDragging) 1.15f else 1f)
    val maxDown = (h - baseY - 1.dp.toPx()).coerceIn(3.dp.toPx(), 7.dp.toPx())
    val dragBoost = if (isDragging) 1.25f else 1f
    val steps = 32

    fun buildCometFan(path: Path, upScale: Float, downScale: Float, curvePow: Float) {
        path.rewind()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = tailX + t * (headX - tailX)
            val flare = t.pow(curvePow)
            // Tiny smooth pinch in the final 4% so the plume wraps tightly onto the leading tip
            val tipCap = if (t > 0.94f) 1f - ((t - 0.94f) / 0.06f) * 0.14f else 1f
            val y = (baseY - halfTrack * 0.5f - maxUp * upScale * flare * tipCap).coerceAtLeast(0f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.lineTo(headX, baseY + halfTrack * 0.5f + maxDown * downScale * 0.85f)
        for (i in steps downTo 0) {
            val t = i.toFloat() / steps
            val x = tailX + t * (headX - tailX)
            val flare = t.pow(curvePow + 0.15f)
            val y = (baseY + halfTrack * 0.5f + maxDown * downScale * flare).coerceAtMost(h)
            path.lineTo(x, y)
        }
        path.close()
    }

    val gradStart = tailX
    val gradEnd = headX.coerceAtLeast(tailX + 1f)
    val glowTint = lerp(accents.primary, Color.White, 0.35f)
    val brightTint = lerp(accents.highlight, Color.White, 0.58f)

    // 2. Nested soft comet fan plumes — outermost faint wide glow down to bright white beam core
    buildCometFan(paths.cometOuter, upScale = 1.00f, downScale = 0.88f, curvePow = 1.65f)
    drawPath(
        path = paths.cometOuter,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.35f to glowTint.copy(alpha = (0.06f * dragBoost).coerceAtMost(0.14f)),
            0.78f to glowTint.copy(alpha = (0.16f * dragBoost).coerceAtMost(0.28f)),
            1.00f to Color.White.copy(alpha = (0.22f * dragBoost).coerceAtMost(0.36f)),
            startX = gradStart,
            endX = gradEnd,
        ),
    )

    buildCometFan(paths.cometMid, upScale = 0.68f, downScale = 0.56f, curvePow = 1.85f)
    drawPath(
        path = paths.cometMid,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.30f to glowTint.copy(alpha = (0.10f * dragBoost).coerceAtMost(0.20f)),
            0.74f to brightTint.copy(alpha = (0.24f * dragBoost).coerceAtMost(0.40f)),
            1.00f to Color.White.copy(alpha = (0.38f * dragBoost).coerceAtMost(0.54f)),
            startX = gradStart,
            endX = gradEnd,
        ),
    )

    buildCometFan(paths.cometCore, upScale = 0.36f, downScale = 0.28f, curvePow = 2.0f)
    drawPath(
        path = paths.cometCore,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.28f to brightTint.copy(alpha = (0.18f * dragBoost).coerceAtMost(0.32f)),
            0.72f to Color.White.copy(alpha = (0.44f * dragBoost).coerceAtMost(0.64f)),
            1.00f to Color.White.copy(alpha = (0.68f * dragBoost).coerceAtMost(0.84f)),
            startX = gradStart,
            endX = gradEnd,
        ),
    )

    // Soft starlight spill straight along the upper crest near headX for luminous depth
    buildCometFan(paths.cometSkirt, upScale = 0.16f, downScale = 0.14f, curvePow = 1.5f)
    drawPath(
        path = paths.cometSkirt,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.55f to Color.White.copy(alpha = 0.35f),
            1.00f to Color.White.copy(alpha = 0.85f),
            startX = gradStart,
            endX = gradEnd,
        ),
    )

    // 3. Crisp active comet bar — fades from muted album-art tint into pure white tip
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0.00f to accents.secondary.copy(alpha = 0.34f),
            0.48f to glowTint.copy(alpha = 0.78f),
            0.84f to Color.White.copy(alpha = 0.96f),
            1.00f to Color.White,
            startX = 0f,
            endX = headX.coerceAtLeast(1f),
        ),
        topLeft = Offset(0f, baseY - halfTrack),
        size = Size(headX, trackH),
        cornerRadius = corner,
    )

    // Subtle edge sheen right at headX while scrubbing (stays dot-free when idle!)
    if (isDragging) {
        val tipCenter = Offset(headX, baseY)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.65f), glowTint.copy(alpha = 0.25f), Color.Transparent),
                center = tipCenter,
                radius = 9.dp.toPx(),
            ),
            radius = 9.dp.toPx(),
            center = tipCenter,
        )
    }
}

/**
 * OneUI-style continuous overlapping chord-wave seekbar (matching the Samsung One UI media wave):
 * - Overlapping translucent album-art-colored rolling waves span the **entire** played segment
 *   from `0f` right up to the thumb ring (never going flat at the beginning as playback progresses).
 * - Solid saturated artwork-colored active track baseline and matching circular thumb center
 *   with a crisp thick white border ring and subtle clean gap to the unplayed track.
 */
internal fun DrawScope.drawOneUiScrubber(
    progress: Float,
    isDragging: Boolean,
    dragScale: Float,
    accents: ChordPlayLiftedAccents,
    clockPhase: Float,
    settleMix: Float,
    paths: ExtendedScrubberPaths,
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val clamped = progress.coerceIn(0f, 1f)
    val baseY = h * 0.68f
    val activeTrackH = (if (isDragging) 4.8.dp else 4.2.dp).toPx()
    val inactiveTrackH = (if (isDragging) 4.0.dp else 3.4.dp).toPx()
    val orbRadius = (if (isDragging) 8.2.dp else 6.8.dp).toPx()
    val usableSpan = (w - 2f * orbRadius).coerceAtLeast(0f)
    val thumbX = (orbRadius + clamped * usableSpan).coerceIn(orbRadius, (w - orbRadius).coerceAtLeast(orbRadius))
    val thumbGap = 2.0.dp.toPx()

    // Rich saturated hero color for the baseline & thumb center, plus softer peach/cream chord layers
    val richPrimary = richOneUiPrimary(accents.primary)
    val colorDelta = abs(accents.primary.red - accents.secondary.red) +
        abs(accents.primary.green - accents.secondary.green) +
        abs(accents.primary.blue - accents.secondary.blue)
    val midWaveColor = if (colorDelta >= 0.24f) {
        lerp(accents.secondary, Color.White, 0.22f)
    } else {
        rotateHue(accents.primary, 24f, minSat = 0.62f, targetLight = 0.72f)
    }
    val creamWaveColor = lerp(accents.highlight, Color.White, 0.46f)

    // 1. Unplayed neutral grey-white track (clean gap right of the white ring)
    val unplayedStart = (thumbX + orbRadius + thumbGap).coerceAtMost(w)
    if (unplayedStart < w - 1f) {
        drawRoundRect(
            color = Color.White.copy(alpha = if (isDragging) 0.48f else 0.42f),
            topLeft = Offset(unplayedStart, baseY - inactiveTrackH / 2f),
            size = Size(w - unplayedStart, inactiveTrackH),
            cornerRadius = CornerRadius(inactiveTrackH / 2f, inactiveTrackH / 2f),
        )
    }

    // 2. Continuous overlapping chord waves spanning the ENTIRE played segment [0..playedEnd]
    val playedEnd = (thumbX - orbRadius * 0.55f).coerceAtLeast(0f)
    if (clamped > 0.004f && playedEnd > 4f) {
        val maxPeakH = (baseY - 2.dp.toPx()).coerceAtLeast(6.dp.toPx()) *
            (0.84f * dragScale.coerceIn(0.92f, 1.25f)).coerceAtMost(0.98f)
        val motion = settleMix.coerceIn(0f, 1f)
        val steps = 72
        val baseTop = baseY - activeTrackH * 0.22f

        fun fillChordWave(
            path: Path,
            freqCycles: Float,
            phaseSpeed: Float,
            phaseOffset: Float,
            heightScale: Float,
            floorLift: Float,
            shapePow: Float,
        ) {
            path.rewind()
            path.moveTo(0f, baseTop)
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * playedEnd
                // Track-normalized coordinate so wavelength stays consistent from start to end
                val u = x / w
                // Smooth short edge taper so waves rise right from 0 and settle cleanly into the thumb
                val startEnv = smooth01((t / 0.16f).coerceIn(0f, 1f))
                val endEnv = smooth01(((1f - t) / 0.16f).coerceIn(0f, 1f))
                val edgeEnv = startEnv * endEnv
                // Secondary slow swell so waves feel like living overlapping chords across the whole span
                val swell = 0.72f + 0.28f * sin(u * PI.toFloat() * 2.1f + phaseOffset * 0.6f)
                val ridge = (0.5f + 0.5f * sin(u * 2f * PI.toFloat() * freqCycles + clockPhase * phaseSpeed * motion + phaseOffset))
                    .pow(shapePow)
                val amp = (floorLift + (1f - floorLift) * ridge) * swell * heightScale * edgeEnv
                val y = (baseTop - maxPeakH * amp).coerceAtLeast(1.dp.toPx())
                path.lineTo(x, y)
            }
            path.lineTo(playedEnd, baseTop)
            path.close()
        }

        // Back tallest wave (rich deep artwork color)
        fillChordWave(
            path = paths.waveA,
            freqCycles = 2.6f,
            phaseSpeed = -0.95f,
            phaseOffset = 0.35f,
            heightScale = 0.96f,
            floorLift = 0.26f,
            shapePow = 1.35f,
        )
        // Middle counter-moving wave (soft warm secondary tint)
        fillChordWave(
            path = paths.waveB,
            freqCycles = 3.3f,
            phaseSpeed = 1.15f,
            phaseOffset = 2.05f,
            heightScale = 0.80f,
            floorLift = 0.20f,
            shapePow = 1.45f,
        )
        // Front luminous chord wave (bright creamy pearlescent highlight)
        fillChordWave(
            path = paths.waveC,
            freqCycles = 4.1f,
            phaseSpeed = -1.35f,
            phaseOffset = 3.85f,
            heightScale = 0.64f,
            floorLift = 0.14f,
            shapePow = 1.50f,
        )

        drawPath(
            path = paths.waveA,
            color = richPrimary.copy(alpha = 0.86f),
        )
        drawPath(
            path = paths.waveB,
            color = midWaveColor.copy(alpha = 0.78f),
        )
        drawPath(
            path = paths.waveC,
            color = creamWaveColor.copy(alpha = 0.74f),
        )
        // Screen-blended sheen along the overlapping front chord so intersections glow softly cream-white
        drawPath(
            path = paths.waveC,
            color = Color.White.copy(alpha = 0.28f),
            blendMode = BlendMode.Screen,
        )

        // 3. Solid saturated active track baseline (matching GIF)
        drawRoundRect(
            color = richPrimary,
            topLeft = Offset(0f, baseY - activeTrackH / 2f),
            size = Size(playedEnd + orbRadius * 0.4f, activeTrackH),
            cornerRadius = CornerRadius(activeTrackH / 2f, activeTrackH / 2f),
        )
    }

    // 4. Crisp white-ring thumb filled with the solid active track color
    val thumbCenter = Offset(thumbX, baseY)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.34f),
                richPrimary.copy(alpha = if (isDragging) 0.32f else 0.18f),
                Color.Transparent,
            ),
            center = thumbCenter,
            radius = orbRadius * 1.75f,
        ),
        radius = orbRadius * 1.75f,
        center = thumbCenter,
    )
    drawCircle(
        color = richPrimary,
        radius = orbRadius,
        center = thumbCenter,
    )
    drawCircle(
        color = Color.White,
        radius = orbRadius,
        center = thumbCenter,
        style = Stroke(width = 2.3.dp.toPx()),
    )
}

private fun smooth01(t: Float): Float = t * t * (3f - 2f * t)

private fun richOneUiPrimary(color: Color): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    // Keep hues vibrant and grounded like the saturated One UI track & thumb center
    hsl[1] = hsl[1].coerceIn(0.45f, 0.90f)
    hsl[2] = hsl[2].coerceIn(0.40f, 0.56f)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun rotateHue(color: Color, degrees: Float, minSat: Float, targetLight: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[0] = ((hsl[0] + degrees) % 360f + 360f) % 360f
    hsl[1] = hsl[1].coerceAtLeast(minSat).coerceAtMost(0.95f)
    hsl[2] = (0.5f * hsl[2] + 0.5f * targetLight).coerceIn(0.56f, 0.82f)
    return Color(ColorUtils.HSLToColor(hsl))
}
