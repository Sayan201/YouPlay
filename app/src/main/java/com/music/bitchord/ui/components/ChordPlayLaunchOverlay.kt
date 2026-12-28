/*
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

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.launch.ChordPlayLaunchTimings
import com.music.bitchord.ui.launch.LaunchRevealState
import com.music.bitchord.ui.launch.YouPlayLogoPaths
import com.music.bitchord.ui.launch.YouPlaySplashSimulation
import com.music.bitchord.ui.launch.YouPlaySplashTimings

private val FALLBACK_LOGO_SIZE = 108.dp

/**
 * Fallback launch reveal for Android versions prior to 12 (where Android 12+ native
 * [com.music.bitchord.ui.launch.YouPlaySplashView] splash exit listeners do not apply):
 * runs the identical **Kinetic Punch Monochrome** animation via [YouPlaySplashSimulation],
 * or performs a calm 180 ms pure opacity fade when Reduced Motion is active.
 */
@Composable
fun ChordPlayLaunchOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = remember {
        AppSettings.reduceAnimation.value ||
            AppSettings.disableInfiniteLoops.value ||
            !ValueAnimator.areAnimatorsEnabled()
    }

    if (reducedMotion) {
        val alphaAnim = remember { Animatable(1f) }
        LaunchedEffect(Unit) {
            alphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = ChordPlayLaunchTimings.REDUCED_FADE_MS.toInt(),
                    easing = FastOutSlowInEasing,
                ),
            )
            LaunchRevealState.markIrisSettled()
            onFinished()
        }
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val a = alphaAnim.value.coerceIn(0f, 1f)
                if (a > 0f) {
                    drawRect(Color(YouPlaySplashTimings.BACKGROUND_ARGB).copy(alpha = a))
                }
            }
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(FALLBACK_LOGO_SIZE)
                    .graphicsLayer { alpha = alphaAnim.value.coerceIn(0f, 1f) },
            )
        }
        return
    }

    val simulation = remember { YouPlaySplashSimulation() }
    var frame by remember { mutableStateOf(simulation.step(0f)) }
    val yStem = remember { YouPlayLogoPaths.buildYStemPath().asComposePath() }
    val yBranch = remember { YouPlayLogoPaths.buildYBranchPath().asComposePath() }
    val playShape = remember { YouPlayLogoPaths.buildPlayPath().asComposePath() }
    val glintClip = remember {
        Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 6f,
                    top = 6f,
                    right = 114f,
                    bottom = 114f,
                    cornerRadius = CornerRadius(28f, 28f),
                ),
            )
        }
    }

    LaunchedEffect(Unit) {
        simulation.reset()
        var lastNanos = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0f else (now - lastNanos) / 1_000_000_000f
            lastNanos = now
            val next = simulation.step(dt)
            frame = next
            if (next.isDone) break
        }
        LaunchRevealState.markIrisSettled()
        onFinished()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val f = frame
        if (f.splashAlpha <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f

        scale(scale = f.splashScale, pivot = Offset(cx, cy)) {
            drawRect(Color(YouPlaySplashTimings.BACKGROUND_ARGB).copy(alpha = f.splashAlpha))

            // Ambient monochrome halo
            val haloAlpha = f.haloAlpha * f.splashAlpha
            if (haloAlpha > 0.005f) {
                val haloRadius = (YouPlaySplashTimings.HALO_SIZE_DP.dp.toPx() / 2f) * f.haloScale
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.White.copy(alpha = 0.24f * haloAlpha),
                        0.52f to Color(0xFFD2DEF0).copy(alpha = 0.08f * haloAlpha),
                        1f to Color.Transparent,
                        center = Offset(cx, cy),
                        radius = haloRadius.coerceAtLeast(1f),
                    ),
                    radius = haloRadius,
                    center = Offset(cx, cy),
                )
            }

            // Concentric rounded-square light ring on lock-in
            val ringAlpha = f.ringAlpha * f.splashAlpha
            if (ringAlpha > 0.005f) {
                val side = YouPlaySplashTimings.RING_SIZE_DP.dp.toPx() * f.ringScale
                val corner = YouPlaySplashTimings.RING_CORNER_DP.dp.toPx() * f.ringScale
                val topLeft = Offset(cx - side / 2f, cy - side / 2f)
                val rectSize = Size(side, side)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f * ringAlpha),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = 6.dp.toPx()),
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.72f * ringAlpha),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // Pure white Y + Play mark
            val logoAlpha = f.logoAlpha * f.splashAlpha
            if (logoAlpha > 0.005f) {
                val unitScale = YouPlaySplashTimings.LOGO_SIZE_DP.dp.toPx() / YouPlaySplashTimings.VIEW_BOX
                translate(left = cx, top = cy) {
                    scale(scale = f.logoScale * unitScale, pivot = Offset.Zero) {
                        translate(
                            left = -YouPlaySplashTimings.VIEW_BOX / 2f,
                            top = -YouPlaySplashTimings.VIEW_BOX / 2f,
                        ) {
                            val stroke = Stroke(width = 15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            translate(left = f.yShiftX, top = f.yShiftY) {
                                scale(
                                    scaleX = f.yScaleX,
                                    scaleY = f.yScaleY,
                                    pivot = Offset(50f, 61f),
                                ) {
                                    drawPath(yStem, color = Color.White.copy(alpha = logoAlpha), style = stroke)
                                    drawPath(yBranch, color = Color.White.copy(alpha = logoAlpha), style = stroke)
                                }
                            }
                            val playAlpha = (f.playAlpha * logoAlpha).coerceIn(0f, 1f)
                            if (playAlpha > 0.005f) {
                                translate(left = f.playShiftX, top = 0f) {
                                    scale(
                                        scaleX = f.playScaleX,
                                        scaleY = f.playScaleY,
                                        pivot = Offset(78f, 59f),
                                    ) {
                                        drawPath(playShape, color = Color.White.copy(alpha = playAlpha))
                                    }
                                }
                            }
                            val glintAlpha = f.glintAlpha * logoAlpha
                            if (glintAlpha > 0.005f) {
                                clipPath(glintClip) {
                                    rotate(degrees = 28f, pivot = Offset(60f, 60f)) {
                                        translate(left = f.glintTranslateX, top = 0f) {
                                            drawRect(
                                                brush = Brush.linearGradient(
                                                    0f to Color.Transparent,
                                                    0.44f to Color.White.copy(alpha = 0.68f * glintAlpha),
                                                    0.56f to Color.White.copy(alpha = 0.68f * glintAlpha),
                                                    1f to Color.Transparent,
                                                    start = Offset(-130f, 0f),
                                                    end = Offset(-66f, 22f),
                                                ),
                                                topLeft = Offset(-130f, -35f),
                                                size = Size(64f, 190f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
