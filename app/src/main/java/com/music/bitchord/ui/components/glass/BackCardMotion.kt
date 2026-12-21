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

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.coroutines.cancellation.CancellationException

/**
 * Predictive back card-lift curves and state, adapted from ozyern/exhale's
 * `BackMotion` for YouPlay's state-driven `detailStack` and overlays.
 *
 * As the user drags back from the left or right edge, the current page lifts
 * into a rounded card leaning away from the swipe edge instead of vanishing
 * abruptly. Letting go early springs smoothly back via [ExhaleMotion.settle].
 */
object BackCardMotion {
    const val CARD_SCALE = 0.90f
    const val CARD_LEAN = 0.04f
    const val CARD_LEAVE = 0.28f
    const val CARD_CORNER_DP = 28f
    const val SCRIM_ALPHA = 0.24f

    /** How far the page has lifted into a card: finishes before exit begins. */
    fun lift(progress: Float): Float {
        val t = (progress / 0.8f).coerceIn(0f, 1f)
        val inv = 1f - t
        return 1f - inv * inv
    }

    /** Smooth exit translation curve for the final stretch of a pop. */
    fun away(progress: Float): Float {
        val t = ((progress - 0.55f) / 0.45f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

@Stable
class BackCardState {
    /** Raw predictive back progress in `0f..1f`. */
    var progress by mutableFloatStateOf(0f)

    /** `1f` when swiping from left edge (card leans right), `-1f` from right edge. */
    var side by mutableFloatStateOf(1f)
}

/**
 * Transforms the active page into a rounded, gently leaning card while a
 * predictive back swipe is in progress. At rest (`progress == 0f`) it draws
 * zero clip or extra layer cost.
 */
fun Modifier.predictiveBackCard(state: BackCardState): Modifier =
    this
        .graphicsLayer {
            val p = state.progress.coerceIn(0f, 1f)
            if (p <= 0.001f) {
                scaleX = 1f
                scaleY = 1f
                translationX = 0f
                alpha = 1f
                clip = false
                return@graphicsLayer
            }
            val lift = BackCardMotion.lift(p)
            val away = BackCardMotion.away(p)
            val scale = lerp(1f, BackCardMotion.CARD_SCALE, lift)
            scaleX = scale
            scaleY = scale
            translationX = state.side * size.width * (BackCardMotion.CARD_LEAN * lift + BackCardMotion.CARD_LEAVE * away)
            alpha = lerp(1f, 0.92f, away)
            shape = RoundedCornerShape((BackCardMotion.CARD_CORNER_DP * lift).dp)
            clip = true
        }
        .drawWithContent {
            drawContent()
            val p = state.progress.coerceIn(0f, 1f)
            if (p > 0.001f) {
                drawRect(Color.Black, alpha = BackCardMotion.SCRIM_ALPHA * BackCardMotion.lift(p) * 0.25f)
            }
        }

/**
 * Reusable predictive back handler that drives a [BackCardState] during an
 * edge swipe and springs cleanly back on cancel via [ExhaleMotion.settle].
 */
@Composable
fun HandlePredictiveBack(
    enabled: Boolean,
    state: BackCardState,
    reduceMotion: Boolean,
    onBack: () -> Unit,
) {
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event ->
                state.side = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                state.progress = if (reduceMotion) 0f else event.progress
            }
            state.progress = 0f
            onBack()
        } catch (_: CancellationException) {
            if (reduceMotion) {
                state.progress = 0f
            } else {
                animate(
                    initialValue = state.progress,
                    targetValue = 0f,
                    animationSpec = ExhaleMotion.settle(),
                ) { value, _ -> state.progress = value }
            }
        }
    }
}
