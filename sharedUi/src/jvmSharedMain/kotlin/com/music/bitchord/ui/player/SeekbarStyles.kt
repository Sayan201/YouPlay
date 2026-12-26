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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
 * Comet seekbar (ColorOS style):
 * - Thin frosted rounded inactive track spanning full width.
 * - Flat crisp leading edge at progressX (left end rounded) — zero round bubble or forward bleed.
 * - Album-art-colored completed track ramping into a pure white tip right at the flat edge.
 * - Soft conical album-art-colored beam flaring strictly backward from the flat white tip.
 */
internal fun DrawScope.drawColorOsScrubber(
    progress: Float,
    isDragging: Boolean,
    accents: ChordPlayLiftedAccents,
    paths: ExtendedScrubberPaths,
    idleTrackHeightPx: Float = 5.2.dp.toPx(),
    activeTrackHeightPx: Float = 6.4.dp.toPx(),
    maxTailFraction: Float = 0.34f,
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

    // Punchy conical tail length so the flare angle stays unmistakably triangular across long tracks.
    val maxTailPx = (w * maxTailFraction).coerceIn(72.dp.toPx(), 132.dp.toPx())
    val tailStartX = (progressX - maxTailPx).coerceAtLeast(0f)
    val tailSpan = (progressX - tailStartX).coerceAtLeast(0f)
    val baseSpread = (h * 0.46f).coerceIn(10.dp.toPx(), 21.dp.toPx()) * (if (isDragging) 1.12f else 1f)
    val spanScale = (tailSpan / (baseSpread * 1.9f)).coerceIn(0.28f, 1f)
    val outerSpreadPx = baseSpread * spanScale

    // Keep the album art's vivid color (already lifted in OKLCH by computeLiftedArtworkAccents)
    // and reserve pure white exclusively for the leading tip.
    val barColor = accents.primary
    val glowColor = accents.primary
    val tipColor = Color.White

    // 2. Conical volumetric glow clipped strictly <= progressX (starts flat at the white tip)
    drawCometVolumetricGlow(
        tipX = progressX,
        tailStartX = tailStartX,
        centerY = centerY,
        halfTrackPx = halfTrack,
        outerSpreadPx = outerSpreadPx,
        glowColor = glowColor,
        tipColor = tipColor,
        intensity = if (isDragging) 1.22f else 1f,
        state = paths.cometGlow,
    )

    // 3. Completed bar: rounded on the left, FLAT vertical cut at the white tip
    val filledWidth = progressX.coerceIn(2f, w)
    val rightRadius = if (clamped >= 0.992f) halfTrack else 0f
    val leftRadius = minOf(halfTrack, filledWidth)
    val barPath = paths.cometGlow.path
    barPath.rewind()
    barPath.addRoundRect(
        RoundRect(
            left = 0f,
            top = centerY - halfTrack,
            right = filledWidth,
            bottom = centerY + halfTrack,
            topLeftCornerRadius = CornerRadius(leftRadius, leftRadius),
            bottomLeftCornerRadius = CornerRadius(leftRadius, leftRadius),
            topRightCornerRadius = CornerRadius(rightRadius, rightRadius),
            bottomRightCornerRadius = CornerRadius(rightRadius, rightRadius),
        ),
    )

    // Keep white concentrated at the leading edge so long tracks stay visibly album-art colored.
    val whiteTipLen = minOf(filledWidth * 0.48f, 40.dp.toPx())
    val whiteStartStop = ((filledWidth - whiteTipLen) / filledWidth).coerceIn(0f, 0.92f)
    val midStop = whiteStartStop + (1f - whiteStartStop) * 0.56f
    drawPath(
        path = barPath,
        brush = Brush.horizontalGradient(
            0.00f to barColor,
            whiteStartStop to barColor,
            midStop to lerp(barColor, tipColor, 0.50f),
            1.00f to tipColor,
            startX = 0f,
            endX = filledWidth.coerceAtLeast(1f),
        ),
    )
}

/**
 * Pure-Compose smooth conical comet glow (C1 cubic bell-curve cross-section across concentric
 * feathered cones, strictly clipped to `<= tipX`). Works identically across all Android API levels
 * and Desktop JVM with zero blur render-target variance, zero banding, and zero forward bleed.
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
    path: Path = Path(),
) {
    if (tipX <= tailStartX + 0.5f || outerSpreadPx <= 0.5f) return
    val boost = intensity.coerceIn(0f, 1.5f)

    clipRect(left = 0f, top = 0f, right = tipX, bottom = size.height) {
        fun drawBellCone(
            startX: Float,
            endSpreadPx: Float,
            layers: Int,
            peakDensity: Float,
            tint: Color,
        ) {
            if (tipX <= startX + 0.5f) return
            var weightSum = 0f
            for (i in 1..layers) {
                val f = i.toFloat() / layers
                weightSum += f * (1f - f).pow(1.5f)
            }
            if (weightSum <= 0f) return
            for (i in layers downTo 1) {
                val f = i.toFloat() / layers
                val w = f * (1f - f).pow(1.5f)
                // Skip exact outer zero-weight ring so nothing creates a hard boundary.
                if (w <= 0f) continue
                val layerAlpha = ((w / weightSum) * peakDensity * boost).coerceIn(0f, 0.42f)
                val spread = halfTrackPx + (endSpreadPx - halfTrackPx) * f
                path.rewind()
                path.moveTo(tipX, centerY - halfTrackPx)
                path.lineTo(tipX, centerY + halfTrackPx)
                path.lineTo(startX, centerY + spread)
                path.lineTo(startX, centerY - spread)
                path.close()
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        0.00f to tint.copy(alpha = 0f),
                        0.42f to tint.copy(alpha = layerAlpha * 0.28f),
                        0.78f to tint.copy(alpha = layerAlpha * 0.76f),
                        1.00f to tint.copy(alpha = layerAlpha),
                        startX = startX,
                        endX = tipX,
                    ),
                )
            }
        }

        // Wide album-art-colored conical plume flaring straight back from the flat leading edge
        drawBellCone(
            startX = tailStartX,
            endSpreadPx = outerSpreadPx * 1.05f,
            layers = 28,
            peakDensity = 1.05f,
            tint = glowColor,
        )

        // Tighter bright white-tinted inner cone emerging directly behind the hot white tip
        val coreTailX = tailStartX + (tipX - tailStartX) * 0.42f
        drawBellCone(
            startX = coreTailX,
            endSpreadPx = outerSpreadPx * 0.48f,
            layers = 16,
            peakDensity = 0.76f,
            tint = lerp(glowColor, tipColor, 0.65f),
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
