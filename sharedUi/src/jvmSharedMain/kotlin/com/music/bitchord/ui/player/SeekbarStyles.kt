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
import kotlin.math.pow
import kotlin.math.sin

/** Reusable paths and glow paint cache for [drawColorOsScrubber] and [drawOneUiScrubber]. */
internal class ExtendedScrubberPaths {
    val cometGlow = CometGlowState()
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
 * Comet seekbar:
 * - Thin frosted rounded inactive track spanning full width.
 * - Soft volumetric glow cone flaring backward from the leading tip toward the tail, paired with
 *   a radial tip bloom (hardware-blurred via `BlurMaskFilter` on Android API 28+).
 * - Solid pastel album-art-tinted active bar fading smoothly into a crisp rounded white tip,
 *   with no idle thumb dot.
 */
internal fun DrawScope.drawColorOsScrubber(
    progress: Float,
    isDragging: Boolean,
    accents: ChordPlayLiftedAccents,
    paths: ExtendedScrubberPaths,
    idleTrackHeightPx: Float = 5.2.dp.toPx(),
    activeTrackHeightPx: Float = 6.4.dp.toPx(),
    maxTailFraction: Float = 0.45f,
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val clamped = progress.coerceIn(0f, 1f)
    val centerY = h * 0.5f
    val trackH = if (isDragging) activeTrackHeightPx else idleTrackHeightPx
    val halfTrack = trackH / 2f
    val corner = CornerRadius(halfTrack, halfTrack)

    // 1. Background (unfilled) rounded track
    drawRoundRect(
        color = Color.White.copy(alpha = if (isDragging) 0.34f else 0.28f),
        topLeft = Offset(0f, centerY - halfTrack),
        size = Size(w, trackH),
        cornerRadius = corner,
    )

    val progressX = w * clamped
    if (progressX <= 2f) return

    // Tuck cone apex slightly inside the rounded tip so the plume wraps cleanly behind it.
    val apexX = (progressX - halfTrack * 0.5f).coerceAtLeast(1f)
    val tailStartX = (apexX - w * maxTailFraction).coerceAtLeast(0f)
    val tailSpan = (apexX - tailStartX).coerceAtLeast(0f)
    val baseSpread = (h * 0.44f).coerceIn(10.dp.toPx(), 20.dp.toPx()) * (if (isDragging) 1.12f else 1f)
    val spanScale = (tailSpan / (baseSpread * 2.1f)).coerceIn(0.24f, 1f)
    val outerSpreadPx = baseSpread * spanScale

    val barStartColor = lerp(accents.primary, Color.White, 0.48f)
    val glowColor = lerp(accents.primary, Color.White, 0.36f)
    val tipColor = Color.White

    // 2. Volumetric blurred comet cone + tip radial bloom
    drawCometVolumetricGlow(
        tipX = apexX,
        tailStartX = tailStartX,
        centerY = centerY,
        halfTrackPx = halfTrack,
        outerSpreadPx = outerSpreadPx,
        glowColor = glowColor,
        tipColor = tipColor,
        intensity = if (isDragging) 1.2f else 1f,
        state = paths.cometGlow,
    )

    // 3. Crisp active rounded progress bar (soft album-art tint fading to pure white tip)
    val filledWidth = progressX.coerceIn(halfTrack, w)
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(barStartColor, tipColor),
            startX = 0f,
            endX = filledWidth,
        ),
        topLeft = Offset(0f, centerY - halfTrack),
        size = Size(filledWidth, trackH),
        cornerRadius = corner,
    )
}

/**
 * Software-layered volumetric comet glow fallback used on Desktop JVM and Android API 26–27
 * (where `BlurMaskFilter` is not hardware-accelerated on `Canvas`).
 */
internal fun DrawScope.drawLayeredCometGlow(
    tipX: Float,
    tailStartX: Float,
    centerY: Float,
    halfTrackPx: Float,
    outerSpreadPx: Float,
    glowColor: Color,
    tipColor: Color,
    intensity: Float,
) {
    if (tipX <= tailStartX + 0.5f || outerSpreadPx <= 0.5f) return
    val boost = intensity.coerceIn(0f, 1.5f)
    val path = Path()
    val layers = 8
    for (i in layers downTo 1) {
        val frac = i.toFloat() / layers
        val spread = halfTrackPx + (outerSpreadPx * 1.15f - halfTrackPx) * frac
        val edgeAlpha = ((1f - frac).pow(1.6f) * 0.14f + 0.025f) * boost
        val tipTint = if (i <= 3) lerp(glowColor, tipColor, 0.55f) else glowColor
        path.rewind()
        path.moveTo(tipX, centerY - halfTrackPx * 0.85f)
        path.lineTo(tipX, centerY + halfTrackPx * 0.85f)
        path.lineTo(tailStartX, centerY + spread)
        path.lineTo(tailStartX, centerY - spread)
        path.close()
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                0.00f to glowColor.copy(alpha = 0f),
                0.55f to glowColor.copy(alpha = (edgeAlpha * 0.55f).coerceAtMost(0.45f)),
                1.00f to tipTint.copy(alpha = edgeAlpha.coerceAtMost(0.65f)),
                startX = tailStartX,
                endX = tipX,
            ),
        )
    }
    val tipRadius = (halfTrackPx * 4.8f).coerceAtLeast(1f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                tipColor.copy(alpha = (0.65f * boost).coerceAtMost(0.9f)),
                glowColor.copy(alpha = (0.24f * boost).coerceAtMost(0.45f)),
                glowColor.copy(alpha = 0f),
            ),
            center = Offset(tipX, centerY),
            radius = tipRadius,
        ),
        radius = tipRadius,
        center = Offset(tipX, centerY),
    )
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
