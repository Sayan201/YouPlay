/*
 * Adapted from Kyant0/AndroidLiquidGlass (Apache-2.0) and ozyern/exhale (GPL-3.0)
 * <https://github.com/Kyant0/AndroidLiquidGlass>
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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.backdrop.backdrops.emptyBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberCombinedBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.lens
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.shadow.InnerShadow
import com.music.bitchord.ui.components.backdrop.shadow.Shadow
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.TimeSource

private val TrackWidth = 64.dp
private val TrackHeight = 28.dp
private val ThumbWidth = 40.dp
private val ThumbHeight = 24.dp
private val ThumbPadding = 2.dp
private val DragTravel = 20.dp
private val PillShape = RoundedCornerShape(percent = 50)

/**
 * Exact Android 13+ port of Kyant0/AndroidLiquidGlass `LiquidToggle` (as shipped
 * in `ozyern/exhale`): crisp solid white capsule thumb at rest; on tap or drag
 * it swells **1.5×** into crystal-clear refracting glass that bends the shrunk
 * (`0.75×`) pill track inside it with chromatic aberration, `Highlight.Ambient`,
 * `InnerShadow`, and velocity-coupled squash/stretch.
 *
 * Samples its own tiny [LayerBackdrop] track plus [emptyBackdrop] so it never
 * self-recurses inside `SettingsSheet` / `layerBackdrop(appBackdrop)`.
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
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidthPx = with(density) { DragTravel.toPx() }.coerceAtLeast(1f)
    val scope = rememberCoroutineScope()

    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    val accentColor = accentOverride ?: if (darkSurface) Color(0xFF30D158) else Color(0xFF34C759)
    val trackColor = if (darkSurface) {
        Color(0xFF787880).copy(alpha = 0.36f)
    } else {
        Color(0xFF787878).copy(alpha = 0.2f)
    }

    var didDrag by remember { mutableStateOf(false) }
    var lastEndedWithDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val drag = remember(scope, reduceAnimation) {
        LiquidToggleMotion(
            scope = scope,
            initialValue = fraction,
            reduceAnimation = reduceAnimation,
            onDragDelta = { dragAmount ->
                if (!didDrag && dragAmount.x != 0f) {
                    didDrag = true
                }
                val delta = dragAmount.x / dragWidthPx
                fraction = if (isLtr) {
                    (fraction + delta).fastCoerceIn(0f, 1f)
                } else {
                    (fraction - delta).fastCoerceIn(0f, 1f)
                }
                updateValue(fraction)
            },
            onDragEnded = {
                val wasDrag = didDrag
                val genBefore = currentSettleGeneration()
                lastEndedWithDrag = wasDrag
                markEndedWithDrag(wasDrag)
                didDrag = false
                val next = if (wasDrag) {
                    targetValue >= 0.5f
                } else {
                    !currentChecked
                }
                fraction = if (next) 1f else 0f
                if (next != currentChecked) {
                    haptics.play(if (next) Haptic.ToggleOn else Haptic.ToggleOff)
                    currentOnChange?.invoke(next)
                    // Dialog-gated or rejected toggles (e.g. Enable logging) leave
                    // `checked` unchanged so LaunchedEffect never fires to deflate
                    // the pressed glass droplet. Deflate if no settle began shortly.
                    if (!wasDrag) releaseIfUnsettled(genBefore)
                } else {
                    animateToValue(fraction, pressed = false)
                }
            },
        )
    }

    LaunchedEffect(drag) {
        snapshotFlow { currentChecked }.collectLatest { isSelected ->
            val target = if (isSelected) 1f else 0f
            fraction = target
            val shouldPress = !lastEndedWithDrag
            lastEndedWithDrag = false
            if (drag.targetValue != target) {
                drag.animateToValue(target, pressed = shouldPress)
            }
        }
    }

    val trackBackdrop = rememberLayerBackdrop()
    val combinedBackdrop = rememberCombinedBackdrop(
        emptyBackdrop(),
        rememberBackdrop(trackBackdrop) { drawBackdrop ->
            val progress = drag.pressProgress
            val sx = lerp(2f / 3f, 0.75f, progress)
            val sy = lerp(0f, 0.75f, progress)
            scale(sx, sy) {
                drawBackdrop()
            }
        },
    )

    val pointerModifier = if (onCheckedChange != null && enabled) {
        drag.pointerModifier()
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(pointerModifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(TrackWidth, TrackHeight)
                .clip(PillShape)
                .layerBackdrop(trackBackdrop)
                .drawBehind {
                    drawRect(lerp(trackColor, accentColor, drag.value))
                },
        )

        Box(
            modifier = Modifier
                .graphicsLayer {
                    val p = drag.value
                    val paddingPx = ThumbPadding.toPx()
                    translationX = if (isLtr) {
                        lerp(paddingPx, paddingPx + dragWidthPx, p)
                    } else {
                        lerp(-paddingPx, -(paddingPx + dragWidthPx), p)
                    }
                }
                .drawBackdrop(
                    backdrop = combinedBackdrop,
                    shape = { PillShape },
                    effects = {
                        val progress = drag.pressProgress
                        blur(8f.dp.toPx() * (1f - progress))
                        lens(
                            refractionHeight = 5f.dp.toPx() * progress,
                            refractionAmount = 10f.dp.toPx() * progress,
                            depthEffect = false,
                            chromaticAberration = true,
                            chromaticAberrationAmount = 1.65f,
                        )
                    },
                    highlight = {
                        val progress = drag.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress,
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.08f),
                        )
                    },
                    innerShadow = {
                        val progress = drag.pressProgress
                        InnerShadow(
                            radius = 4f.dp * progress,
                            alpha = progress,
                        )
                    },
                    layerBlock = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val velocity = drag.velocity / 50f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = drag.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress))
                    },
                    onDrawFront = {
                        val progress = drag.pressProgress
                        if (progress > 0.01f) {
                            val strokePx = 0.75.dp.toPx()
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.12f * progress),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                                style = Stroke(width = strokePx),
                            )
                        }
                    },
                )
                .size(ThumbWidth, ThumbHeight),
        )
    }
}

private class LiquidToggleMotion(
    private val scope: CoroutineScope,
    initialValue: Float,
    private val reduceAnimation: Boolean,
    private val onDragDelta: LiquidToggleMotion.(Offset) -> Unit,
    private val onDragEnded: LiquidToggleMotion.() -> Unit,
) {
    private val valueSpec = spring<Float>(0.86f, 500f, 0.002f)
    private val velocitySpec = spring<Float>(0.72f, 340f, 0.01f)
    private val pressSpec = spring<Float>(0.88f, 580f, 0.002f)
    private val scaleXSpec = spring<Float>(0.68f, 360f, 0.002f)
    private val scaleYSpec = spring<Float>(0.74f, 360f, 0.002f)

    private val valueAnim = Animatable(initialValue, 0.001f)
    private val velocityAnim = Animatable(0f, 5f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(1f, 0.001f)
    private val scaleYAnim = Animatable(1f, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private var pressJob: Job? = null
    private var releaseJob: Job? = null
    private var settleJob: Job? = null
    private var unchangedReleaseJob: Job? = null
    private var settleGeneration: Int = 0
    private var pointerDown: Boolean = false
    private val velocityTracker = VelocityTracker()
    private val startMark = TimeSource.Monotonic.markNow()

    private fun nowMillis(): Long = startMark.elapsedNow().inWholeMilliseconds

    val value: Float get() = valueAnim.value
    val targetValue: Float get() = valueAnim.targetValue
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value
    val velocity: Float get() = velocityAnim.value

    fun pointerModifier(): Modifier = Modifier.pointerInput(this) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            pointerDown = true
            var completed = false
            try {
                press()
                var lastPos = down.position
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        completed = true
                        break
                    }
                    val delta = change.position - lastPos
                    lastPos = change.position
                    if (delta != Offset.Zero) {
                        change.consume()
                        onDragDelta(delta)
                    }
                }
            } finally {
                pointerDown = false
                if (!completed) {
                    release()
                }
            }
            if (completed) {
                onDragEnded()
                if (wasLastDrag()) {
                    release()
                }
            }
        }
    }

    @Volatile
    private var endedWithDrag: Boolean = false

    fun markEndedWithDrag(wasDrag: Boolean) {
        endedWithDrag = wasDrag
    }

    private fun wasLastDrag(): Boolean = endedWithDrag

    fun currentSettleGeneration(): Int = settleGeneration

    fun releaseIfUnsettled(expectedGen: Int) {
        if (reduceAnimation) return
        unchangedReleaseJob?.cancel()
        unchangedReleaseJob = scope.launch {
            delay(64L)
            if (settleGeneration == expectedGen && !pointerDown &&
                (pressAnim.value > 0.001f || scaleXAnim.value != 1f || scaleYAnim.value != 1f)
            ) {
                release()
            }
        }
    }

    fun updateValue(next: Float) {
        val coerced = if (next.isFinite()) next.coerceIn(0f, 1f) else valueAnim.value
        scope.launch {
            valueAnim.snapTo(coerced)
            velocityTracker.addPosition(nowMillis(), Offset(coerced, 0f))
            val raw = velocityTracker.calculateVelocity().x
            velocityAnim.snapTo(if (raw.isFinite()) raw else 0f)
        }
    }

    fun animateToValue(target: Float, pressed: Boolean = true) {
        val clamped = if (target.isFinite()) target.coerceIn(0f, 1f) else valueAnim.value
        val myGen = ++settleGeneration
        settleJob?.cancel()
        settleJob = scope.launch {
            mutatorMutex.mutate {
                var released = false
                try {
                    if (pressed && !reduceAnimation) press()
                    if (reduceAnimation) {
                        valueAnim.snapTo(clamped)
                        velocityAnim.snapTo(0f)
                        release()
                    } else {
                        val travelJob = launch { valueAnim.animateTo(clamped, valueSpec) }
                        if (pressed) {
                            // Overlap deflate with the final ~28% of travel so the droplet
                            // contracts seamlessly into the pill with zero pause at the end.
                            withTimeoutOrNull(180) {
                                snapshotFlow { abs(valueAnim.value - clamped) }
                                    .first { it <= 0.28f }
                            }
                            if (myGen == settleGeneration && !pointerDown) release()
                        }
                        if (velocityAnim.value != 0f) {
                            launch { velocityAnim.animateTo(0f, velocitySpec) }
                        }
                        travelJob.join()
                        if (!pressed && myGen == settleGeneration && !pointerDown) release()
                    }
                    released = true
                } finally {
                    // Only release if no newer tap/drag superseded this animation; otherwise
                    // spawning unowned release animations here fights the active tap's press().
                    if (!released && myGen == settleGeneration && !pointerDown &&
                        (pressAnim.value != 0f || scaleXAnim.value != 1f || scaleYAnim.value != 1f)
                    ) {
                        release()
                    }
                }
            }
        }
    }

    private fun press() {
        if (reduceAnimation) return
        unchangedReleaseJob?.cancel()
        releaseJob?.cancel()
        pressJob?.cancel()
        pressJob = scope.launch {
            launch { pressAnim.animateTo(1f, pressSpec) }
            launch { scaleXAnim.animateTo(1.5f, scaleXSpec) }
            launch { scaleYAnim.animateTo(1.5f, scaleYSpec) }
        }
    }

    private fun release() {
        if (reduceAnimation) {
            scope.launch {
                pressAnim.snapTo(0f)
                scaleXAnim.snapTo(1f)
                scaleYAnim.snapTo(1f)
                velocityAnim.snapTo(0f)
            }
            return
        }
        pressJob?.cancel()
        releaseJob?.cancel()
        releaseJob = scope.launch {
            launch { velocityAnim.animateTo(0f, velocitySpec) }
            launch { pressAnim.animateTo(0f, pressSpec) }
            launch { scaleXAnim.animateTo(1f, scaleXSpec) }
            launch { scaleYAnim.animateTo(1f, scaleYSpec) }
        }
    }
}
