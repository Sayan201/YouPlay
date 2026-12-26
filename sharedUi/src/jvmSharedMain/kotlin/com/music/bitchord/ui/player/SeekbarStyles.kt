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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Reusable paths for [drawColorOsScrubber] and [drawOneUiScrubber] so frames allocate nothing. */
internal class ExtendedScrubberPaths {
    val cometOuter = Path()
    val cometMid = Path()
    val cometCore = Path()
    val waveA = Path()
    val waveB = Path()
    val waveC = Path()
    val crestLine = Path()
}

/** Fallback warm luminous accents used when a compact [ThinSlider] lacks an explicit artwork palette. */
internal val DefaultSeekbarAccents = ChordPlayLiftedAccents(
    primary = Color(0xFFFFB454),
    secondary = Color(0xFFFF8A65),
    highlight = Color(0xFFFFDF9E),
    filament = Color(0xFFFFF8EC),
)

/**
 * ColorOS-style sleek glowing comet seekbar:
 * - Thin translucent capsule inactive track.
 * - Slender active line warming from muted album-art accent into a glowing golden/tinted comet flare
 *   that blooms softly behind a crisp white tapered spearhead tip (no bulky idle thumb knob).
 */
internal fun DrawScope.drawColorOsScrubber(
    progress: Float,
    isDragging: Boolean,
    accents: ChordPlayLiftedAccents,
    paths: ExtendedScrubberPaths,
    idleTrackHeightPx: Float = 3.2.dp.toPx(),
    activeTrackHeightPx: Float = 4.6.dp.toPx(),
) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return
    val clamped = progress.coerceIn(0f, 1f)
    val midY = h * 0.5f
    val trackH = if (isDragging) activeTrackHeightPx else idleTrackHeightPx
    val corner = CornerRadius(trackH / 2f, trackH / 2f)

    // 1. Subtle frosted capsule inactive track
    drawRoundRect(
        color = Color.White.copy(alpha = if (isDragging) 0.28f else 0.22f),
        topLeft = Offset(0f, midY - trackH / 2f),
        size = Size(w, trackH),
        cornerRadius = corner,
    )

    if (clamped <= 0.001f) return
    val headX = (clamped * w).coerceIn(trackH, w)

    // 2. Slender gradient progress beam from origin to comet tip
    drawRoundRect(
        brush = Brush.horizontalGradient(
            0.00f to accents.secondary.copy(alpha = 0.62f),
            0.55f to accents.primary.copy(alpha = 0.94f),
            0.88f to accents.highlight.copy(alpha = 0.98f),
            1.00f to Color.White,
            startX = 0f,
            endX = headX.coerceAtLeast(1f),
        ),
        topLeft = Offset(0f, midY - trackH / 2f),
        size = Size(headX, trackH),
        cornerRadius = corner,
    )

    // 3. Soft comet glow flare trailing behind the leading tip
    val flareLen = minOf(headX, max(w * 0.44f, 64.dp.toPx()))
    val tailX = (headX - flareLen).coerceAtLeast(0f)
    val maxHalfH = (if (isDragging) h * 0.34f else h * 0.25f).coerceAtMost(10.dp.toPx())
    val steps = 36

    fun buildTaperedRibbon(path: Path, halfScale: Float) {
        path.rewind()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = tailX + t * (headX - tailX)
            // Gentle swell rising toward t ~ 0.72, then tapering into a bright spear tip at t = 1
            val rise = sin((t * PI).toFloat()).coerceAtLeast(0f).pow(1.05f)
            val skew = 0.45f + 0.65f * t.pow(1.4f)
            val tipPinch = ((1f - t) / 0.20f).coerceIn(0.14f, 1f)
            val half = maxHalfH * halfScale * rise * skew * tipPinch
            val y = midY - half
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in steps downTo 0) {
            val t = i.toFloat() / steps
            val x = tailX + t * (headX - tailX)
            val rise = sin((t * PI).toFloat()).coerceAtLeast(0f).pow(1.05f)
            val skew = 0.45f + 0.65f * t.pow(1.4f)
            val tipPinch = ((1f - t) / 0.20f).coerceIn(0.14f, 1f)
            val half = maxHalfH * halfScale * rise * skew * tipPinch
            path.lineTo(x, midY + half)
        }
        path.close()
    }

    buildTaperedRibbon(paths.cometOuter, 1.0f)
    buildTaperedRibbon(paths.cometMid, 0.56f)
    buildTaperedRibbon(paths.cometCore, 0.25f)

    val gradientStart = tailX
    val gradientEnd = headX.coerceAtLeast(tailX + 1f)
    val dragBoost = if (isDragging) 1.24f else 1f

    drawPath(
        path = paths.cometOuter,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.48f to accents.primary.copy(alpha = (0.20f * dragBoost).coerceAtMost(0.38f)),
            0.82f to accents.highlight.copy(alpha = (0.34f * dragBoost).coerceAtMost(0.54f)),
            1.00f to Color.White.copy(alpha = 0.14f),
            startX = gradientStart,
            endX = gradientEnd,
        ),
    )
    drawPath(
        path = paths.cometMid,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.40f to accents.primary.copy(alpha = (0.34f * dragBoost).coerceAtMost(0.56f)),
            0.84f to accents.highlight.copy(alpha = (0.58f * dragBoost).coerceAtMost(0.80f)),
            1.00f to Color.White.copy(alpha = 0.78f),
            startX = gradientStart,
            endX = gradientEnd,
        ),
    )
    drawPath(
        path = paths.cometCore,
        brush = Brush.horizontalGradient(
            0.00f to Color.Transparent,
            0.32f to accents.highlight.copy(alpha = 0.45f),
            0.78f to Color.White.copy(alpha = 0.94f),
            1.00f to Color.White,
            startX = gradientStart,
            endX = gradientEnd,
        ),
    )

    // 4. Tip flare halo + crisp pinpoint (subtle expansion when actively scrubbing)
    val flareCenter = Offset(headX, midY)
    val haloRadius = if (isDragging) 12.dp.toPx() else 8.dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDragging) 0.85f else 0.62f),
                accents.primary.copy(alpha = if (isDragging) 0.42f else 0.24f),
                Color.Transparent,
            ),
            center = flareCenter,
            radius = haloRadius,
        ),
        radius = haloRadius,
        center = flareCenter,
    )
    val tipDotRadius = if (isDragging) 4.2.dp.toPx() else 2.2.dp.toPx()
    drawCircle(
        color = Color.White,
        radius = tipDotRadius,
        center = flareCenter,
    )
}

/**
 * OneUI-style media seekbar:
 * - Thin rounded translucent track on the unplayed side.
 * - Crisp white active baseline with overlapping multi-color Gaussian aurora wave mounds rising
 *   strictly above the played segment right behind the playhead.
 * - Vibrant accent-filled circular thumb with crisp thick white border ring and soft radial glow.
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
    val baselineY = h * 0.62f
    val trackH = (if (isDragging) 4.2.dp else 3.2.dp).toPx()
    val corner = CornerRadius(trackH / 2f, trackH / 2f)
    val orbRadius = (if (isDragging) 7.8.dp else 6.1.dp).toPx()
    val usableSpan = (w - 2f * orbRadius).coerceAtLeast(0f)
    val thumbX = (orbRadius + clamped * usableSpan).coerceIn(orbRadius, (w - orbRadius).coerceAtLeast(orbRadius))

    // Harmonious 3-hue aurora palette derived from album art (stays lively even on monochrome covers)
    val primaryColor = accents.primary
    val colorDelta = abs(accents.primary.red - accents.secondary.red) +
        abs(accents.primary.green - accents.secondary.green) +
        abs(accents.primary.blue - accents.secondary.blue)
    val companionColor = if (colorDelta >= 0.28f) {
        accents.secondary
    } else {
        rotateHue(primaryColor, 48f, minSat = 0.72f, targetLight = 0.68f)
    }
    val sparkColor = rotateHue(accents.highlight, -52f, minSat = 0.74f, targetLight = 0.74f)

    // 1. Straight translucent unplayed track across full width
    drawRoundRect(
        color = Color.White.copy(alpha = if (isDragging) 0.34f else 0.28f),
        topLeft = Offset(0f, baselineY - trackH / 2f),
        size = Size(w, trackH),
        cornerRadius = corner,
    )

    // 2. Multi-color fluid aurora wave mound strictly on the played side behind the thumb
    val playedEnd = thumbX
    if (clamped > 0.004f && playedEnd > 4f) {
        val waveSpan = minOf(playedEnd, max(w * 0.48f, 92.dp.toPx()))
        val tailX = (playedEnd - waveSpan).coerceAtLeast(0f)
        val maxPeakH = (baselineY - 2.dp.toPx()).coerceAtLeast(4.dp.toPx()) *
            (0.76f * (0.85f + 0.15f * dragScale.coerceIn(0.9f, 1.35f))).coerceAtMost(0.98f)
        val drift = sin(clockPhase * 0.85f) * 0.055f * settleMix
        val breathA = 0.90f + 0.10f * sin(clockPhase * 1.15f) * settleMix
        val breathB = 0.88f + 0.12f * sin(clockPhase * 1.45f + 1.9f) * settleMix
        val breathC = 0.90f + 0.10f * sin(clockPhase * 0.95f + 3.4f) * settleMix
        val steps = 56

        fun fillGaussianMound(
            path: Path,
            center: Float,
            sigma: Float,
            ampFactor: Float,
        ) {
            path.rewind()
            path.moveTo(tailX, baselineY)
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                val x = tailX + u * (playedEnd - tailX)
                val edgeEnv = sin((u * PI).toFloat()).coerceAtLeast(0f).pow(0.75f)
                val d = (u - center) / sigma
                val bump = exp(-d * d)
                val y = (baselineY - maxPeakH * ampFactor * bump * edgeEnv).coerceAtLeast(1.dp.toPx())
                path.lineTo(x, y)
            }
            path.lineTo(playedEnd, baselineY)
            path.close()
        }

        // Three overlapping organic aurora hills matching One UI media scrubber
        fillGaussianMound(paths.waveA, center = 0.40f - drift, sigma = 0.21f, ampFactor = 0.72f * breathA)
        fillGaussianMound(paths.waveB, center = 0.62f + drift * 0.8f, sigma = 0.22f, ampFactor = 0.96f * breathB)
        fillGaussianMound(paths.waveC, center = 0.79f - drift * 0.6f, sigma = 0.16f, ampFactor = 0.56f * breathC)

        paths.crestLine.rewind()
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val x = tailX + u * (playedEnd - tailX)
            val edgeEnv = sin((u * PI).toFloat()).coerceAtLeast(0f).pow(0.75f)
            val hA = exp(-((u - (0.40f - drift)) / 0.21f).let { it * it }) * 0.72f * breathA
            val hB = exp(-((u - (0.62f + drift * 0.8f)) / 0.22f).let { it * it }) * 0.96f * breathB
            val hC = exp(-((u - (0.79f - drift * 0.6f)) / 0.16f).let { it * it }) * 0.56f * breathC
            val topH = maxOf(hA, hB, hC)
            val y = (baselineY - maxPeakH * topH * edgeEnv).coerceAtLeast(1.dp.toPx())
            if (i == 0) paths.crestLine.moveTo(x, y) else paths.crestLine.lineTo(x, y)
        }

        val gradStart = tailX
        val gradEnd = playedEnd.coerceAtLeast(tailX + 1f)

        // Back companion hill (yellow/lime or deep contrasting accent)
        drawPath(
            path = paths.waveA,
            brush = Brush.verticalGradient(
                colors = listOf(
                    companionColor.copy(alpha = 0.92f),
                    lerp(companionColor, Color.White, 0.28f).copy(alpha = 0.52f),
                    Color.Transparent,
                ),
                startY = baselineY - maxPeakH,
                endY = baselineY + 1.dp.toPx(),
            ),
        )
        // Primary tall hill (magenta/orange/hero accent)
        drawPath(
            path = paths.waveB,
            brush = Brush.verticalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.95f),
                    lerp(primaryColor, Color.White, 0.35f).copy(alpha = 0.62f),
                    Color.Transparent,
                ),
                startY = baselineY - maxPeakH,
                endY = baselineY + 1.dp.toPx(),
            ),
        )
        // Leading spark hill melting into thumb
        drawPath(
            path = paths.waveC,
            brush = Brush.verticalGradient(
                colors = listOf(
                    sparkColor.copy(alpha = 0.82f),
                    Color.White.copy(alpha = 0.44f),
                    Color.Transparent,
                ),
                startY = baselineY - maxPeakH * 0.7f,
                endY = baselineY + 1.dp.toPx(),
            ),
        )
        // Pearlescent upper crest rim
        drawPath(
            path = paths.crestLine,
            brush = Brush.horizontalGradient(
                0.00f to Color.White.copy(alpha = 0.16f),
                0.35f to lerp(companionColor, Color.White, 0.58f).copy(alpha = 0.78f),
                0.66f to Color.White.copy(alpha = 0.92f),
                1.00f to Color.White.copy(alpha = 0.40f),
                startX = gradStart,
                endX = gradEnd,
            ),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Crisp white active track baseline hugging the mounds
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0.00f to Color.White.copy(alpha = 0.78f),
                0.70f to Color.White.copy(alpha = 0.96f),
                1.00f to Color.White,
                startX = 0f,
                endX = playedEnd.coerceAtLeast(1f),
            ),
            topLeft = Offset(0f, baselineY - trackH / 2f),
            size = Size(playedEnd, trackH),
            cornerRadius = corner,
        )
    }

    // 3. Glowing white-ring circular thumb
    val thumbCenter = Offset(thumbX, baselineY)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDragging) 0.78f else 0.58f),
                companionColor.copy(alpha = 0.22f),
                Color.Transparent,
            ),
            center = thumbCenter,
            radius = orbRadius * 2.9f,
        ),
        radius = orbRadius * 2.9f,
        center = thumbCenter,
    )
    drawCircle(
        color = primaryColor,
        radius = orbRadius,
        center = thumbCenter,
    )
    drawCircle(
        color = Color.White,
        radius = orbRadius,
        center = thumbCenter,
        style = Stroke(width = 2.1.dp.toPx()),
    )
}

private fun rotateHue(color: Color, degrees: Float, minSat: Float, targetLight: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    hsl[0] = ((hsl[0] + degrees) % 360f + 360f) % 360f
    hsl[1] = hsl[1].coerceAtLeast(minSat).coerceAtMost(0.95f)
    hsl[2] = (0.5f * hsl[2] + 0.5f * targetLight).coerceIn(0.54f, 0.80f)
    return Color(ColorUtils.HSLToColor(hsl))
}
