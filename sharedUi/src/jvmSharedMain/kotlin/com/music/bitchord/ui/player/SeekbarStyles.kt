/*
 * Copyright (C) 2026-2027 YouPlay contributors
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
 * - Rounded front capsule tip strictly flush inside the seekbar height (no thumb knob or bulge).
 * - Album-art-colored completed track ramping into a pure white leading tip.
 * - Smooth conical album-art-colored glow flaring strictly backward behind the tip, with tiny
 *   luminous comet dots shooting from the tip, drifting through the cone, and dissolving at the tail.
 */
internal fun DrawScope.drawColorOsScrubber(
    progress: Float,
    isDragging: Boolean,
    accents: ChordPlayLiftedAccents,
    paths: ExtendedScrubberPaths,
    clockPhase: Float = 0f,
    particleVisibility: Float = 1f,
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

    // Anchor glow & sparks slightly inside the rounded tip so zero cone edges peek past the cap.
    val coneTipX = (progressX - halfTrack * 0.65f).coerceAtLeast(1f)
    val maxTailPx = (w * maxTailFraction).coerceIn(72.dp.toPx(), 132.dp.toPx())
    val tailStartX = (coneTipX - maxTailPx).coerceAtLeast(0f)
    val tailSpan = (coneTipX - tailStartX).coerceAtLeast(0f)
    val baseSpread = (h * 0.46f).coerceIn(10.dp.toPx(), 21.dp.toPx()) * (if (isDragging) 1.12f else 1f)
    val spanScale = (tailSpan / (baseSpread * 1.9f)).coerceIn(0.28f, 1f)
    val outerSpreadPx = baseSpread * spanScale

    // Keep the album art's vivid color (already lifted in OKLCH by computeLiftedArtworkAccents)
    // and reserve pure white exclusively for the leading tip.
    val barColor = accents.primary
    val glowColor = accents.primary
    val tipColor = Color.White

    // 2. Conical volumetric glow clipped strictly <= coneTipX (behind the rounded white tip)
    drawCometVolumetricGlow(
        tipX = coneTipX,
        tailStartX = tailStartX,
        centerY = centerY,
        halfTrackPx = halfTrack,
        outerSpreadPx = outerSpreadPx,
        glowColor = glowColor,
        tipColor = tipColor,
        intensity = if (isDragging) 1.22f else 1f,
        state = paths.cometGlow,
    )

    // 3. Tiny luminous comet dots shooting from the tip, following the cone, dissolving at tail end
    val startRamp = (tailSpan / 18.dp.toPx()).coerceIn(0f, 1f)
    val sparkVis = (particleVisibility * startRamp).coerceIn(0f, 1f)
    if (sparkVis > 0.02f) {
        drawCometParticles(
            tipX = coneTipX,
            tailStartX = tailStartX,
            centerY = centerY,
            halfTrackPx = halfTrack,
            outerSpreadPx = outerSpreadPx,
            glowColor = glowColor,
            tipColor = tipColor,
            phase = clockPhase,
            visibility = sparkVis * (if (isDragging) 1.15f else 1f),
        )
    }

    // 4. Completed bar: capsule rounded cleanly inside the seekbar height on both ends
    val filledWidth = progressX.coerceIn(2f, w)
    val capRadius = minOf(halfTrack, filledWidth * 0.5f)
    val whiteTipLen = minOf(filledWidth * 0.48f, 40.dp.toPx())
    val whiteStartStop = ((filledWidth - whiteTipLen) / filledWidth).coerceIn(0f, 0.92f)
    val midStop = whiteStartStop + (1f - whiteStartStop) * 0.56f
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0.00f to barColor,
            whiteStartStop to barColor,
            midStop to lerp(barColor, tipColor, 0.50f),
            1.00f to tipColor,
            startX = 0f,
            endX = filledWidth.coerceAtLeast(1f),
        ),
        topLeft = Offset(0f, centerY - halfTrack),
        size = Size(filledWidth, trackH),
        cornerRadius = CornerRadius(capRadius, capRadius),
    )
}

/**
 * Draws deterministic tiny comet sparks shooting backward from [tipX] along the conical glow
 * envelope and smoothly dissolving right into [tailStartX]. Allocates zero objects per frame.
 */
fun DrawScope.drawCometParticles(
    tipX: Float,
    tailStartX: Float,
    centerY: Float,
    halfTrackPx: Float,
    outerSpreadPx: Float,
    glowColor: Color,
    tipColor: Color,
    phase: Float,
    visibility: Float = 1f,
    count: Int = 20,
) {
    val tailSpan = tipX - tailStartX
    if (tailSpan <= 4f || outerSpreadPx <= 1f || visibility <= 0.01f) return
    val vis = visibility.coerceIn(0f, 1.3f)
    val cycle = phase * 0.28f
    val wobbleMax = 1.1.dp.toPx()

    clipRect(left = tailStartX, top = 0f, right = tipX, bottom = size.height) {
        for (i in 0 until count) {
            val h1 = cometHash(i * 17 + 3)
            val h2 = cometHash(i * 31 + 11)
            val h3 = cometHash(i * 47 + 23)
            val h4 = cometHash(i * 61 + 7)

            // Stratified offset keeps sparks evenly flowing across the tail without clumping.
            val offset = (i.toFloat() / count) + (h1 - 0.5f) * (0.45f / count)
            val speedMult = 0.78f + h2 * 0.48f
            val rawLife = cycle * speedMult + offset
            val life = rawLife - kotlin.math.floor(rawLife)

            // Eased drift backward from tip -> tail end
            val travel = life.pow(0.86f)
            val x = tipX - travel * tailSpan
            val coneHalfH = halfTrackPx + (outerSpreadPx * 0.88f - halfTrackPx) * travel
            val side = (h3 * 2f - 1f) * 0.84f
            val wobble = sin(life * 2f * PI.toFloat() * (1.2f + h4 * 1.4f) + h1 * 6.283f) * (wobbleMax * life)
            val y = centerY + side * coneHalfH + wobble

            // Emerge cleanly behind the white rounded tip and dissolve to 0 at glow end.
            val birth = (life / 0.14f).coerceIn(0f, 1f)
            val death = (1f - ((life - 0.42f) / 0.58f).coerceIn(0f, 1f)).pow(1.75f)
            val alpha = (birth * death * (0.62f + 0.34f * h4) * vis).coerceIn(0f, 0.96f)
            if (alpha <= 0.015f) continue

            val baseRadius = (0.48f + h2 * 0.60f).dp.toPx()
            val radius = baseRadius * (1f - 0.45f * life)
            val haloRadius = radius * 2.8f
            val isHot = h4 > 0.58f || life < 0.24f
            val dotColor = if (isHot) lerp(glowColor, tipColor, 0.72f) else lerp(glowColor, tipColor, 0.36f)
            val pos = Offset(x, y)

            // Soft feathered radial halo (no hard outer ring) + crisp glowing pinpoint core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(dotColor.copy(alpha = alpha * 0.52f), dotColor.copy(alpha = 0f)),
                    center = pos,
                    radius = haloRadius,
                ),
                radius = haloRadius,
                center = pos,
            )
            drawCircle(
                color = (if (isHot) tipColor else dotColor).copy(alpha = alpha),
                radius = radius,
                center = pos,
            )
        }
    }
}

private fun cometHash(seed: Int): Float {
    var x = seed * 374761393 + 668265263
    x = (x xor (x ushr 13)) * 1274126177
    x = x xor (x ushr 16)
    return (x and 0x7FFFFF).toFloat() / 0x7FFFFF.toFloat()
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
