/*
 * Two-drop liquid metaball morph physics for menus and flyout cards.
 *
 * Adapted from Yahel0506/Auden (GPL-3.0), after UiUi's LiquidMorphAnimation
 * (https://github.com/ktiays/UiUi, 02fb420).
 * MIT License. Copyright (c) 2026 ktiays.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The two liquid drops at the current animation frame, in overlay-local pixels. */
data class GlassDrops(
    val panel: Rect,
    val panelRadius: Float,
    val button: Rect,
    val buttonRadius: Float,
    /** Smooth-min blending distance in pixels controlling the gooey metaball neck. */
    val blend: Float,
) {
    val panelRound: RoundRect get() = RoundRect(panel, CornerRadius(panelRadius.coerceAtLeast(0f)))
    val buttonRound: RoundRect get() = RoundRect(button, CornerRadius(buttonRadius.coerceAtLeast(0f)))

    /** True when the button drop is still visible enough to participate in the metaball union. */
    val hasButton: Boolean
        get() = button.width > 1f && button.height > 1f

    val isEmpty: Boolean
        get() = (panel.width <= 1f || panel.height <= 1f) && !hasButton
}

/**
 * Drives a jelly/metaball flyout growing out of an anchor button and retracting back into it.
 *
 * Two drops share a smooth-min (`smin`) SDF contour:
 * - **panelDrop** launches from the anchor's center as a circle/pill, then blooms into the card.
 * - **buttonDrop** stays on the button, shrinks as the panel pulls away, and swallows back in.
 *
 * Because every channel runs on [FlexSpring], retargeting mid-flight (e.g. closing while still
 * opening or tapping again while dismissing) keeps full momentum with zero snap or stutter.
 */
class LiquidMorph {
    private class Channel(initial: Float) {
        val spring = FlexSpring(initial)
        var target: Float = initial
        var damping: Float = 1f
        var response: Float = 0.3f

        val value: Float get() = spring.value

        fun aim(to: Float, pull: Pull) {
            target = to
            damping = pull.damping
            response = pull.response
        }

        fun snap(to: Float) {
            target = to
            spring.snap(to)
        }

        fun advance(seconds: Float) = spring.advance(seconds, target, response, damping)
        fun rests(within: Float): Boolean = spring.restsAt(target, within)
        val near: Boolean get() = abs(value - target) < 1.5f && abs(spring.velocity) < 80f
    }

    private class Pull(val damping: Float, val response: Float)

    private class DropForm(
        val center: Offset,
        val size: Size,
        val scale: Float,
        val radius: Float,
    )

    private enum class PanelPhase { Button, Pill, Panel }
    private enum class ButtonPhase { Button, Swallowed, Gone }

    private class Drop {
        val x = Channel(0f)
        val y = Channel(0f)
        val width = Channel(0f)
        val height = Channel(0f)
        val scale = Channel(1f)
        val radius = Channel(0f)
        val kick = Channel(0f)
        private val all = listOf(x, y, width, height, radius, kick)

        fun aim(form: DropForm, pull: Pull) {
            x.aim(form.center.x, pull)
            y.aim(form.center.y, pull)
            width.aim(form.size.width, pull)
            height.aim(form.size.height, pull)
            scale.aim(form.scale, pull)
            radius.aim(form.radius, pull)
        }

        fun snap(form: DropForm) {
            x.snap(form.center.x)
            y.snap(form.center.y)
            width.snap(form.size.width)
            height.snap(form.size.height)
            scale.snap(form.scale)
            radius.snap(form.radius)
            kick.snap(0f)
        }

        fun redirect(form: DropForm) {
            x.target = form.center.x
            y.target = form.center.y
            width.target = form.size.width
            height.target = form.size.height
            scale.target = form.scale
            radius.target = form.radius
        }

        fun advance(seconds: Float) {
            all.forEach { it.advance(seconds) }
            scale.advance(seconds)
        }

        val rests: Boolean get() = all.all { it.rests(0.6f) } && scale.rests(0.006f)

        val rect: Rect
            get() {
                val w = max(0f, width.value * scale.value)
                val h = max(0f, height.value * scale.value)
                val top = y.value + scale.value * kick.value - h / 2f
                return Rect(x.value - w / 2f, top, x.value + w / 2f, top + h)
            }

        val corner: Float
            get() {
                val maxR = max(0f, min(width.value, height.value) / 2f)
                return (radius.value.coerceIn(0f, maxR) * scale.value).coerceAtLeast(0f)
            }
    }

    private var panelRect = Rect.Zero
    private var buttonRect = Rect.Zero
    private var panelCornerPx = 0f
    private var density = 1f
    private var anchorY = 0f // 0 = top-anchored, 1 = bottom-anchored

    private val panelDrop = Drop()
    private val buttonDrop = Drop()
    private val progress = Channel(0f)
    private val fusion = Channel(0f)
    private val faded = Channel(1f)

    private var panelPhase = PanelPhase.Button
    private var buttonPhase = ButtonPhase.Button
    private var moving = false
    private var runningLoop = false
    private var visible by mutableStateOf(false)
    private var morphingState by mutableStateOf(false)
    private var settledOpenState by mutableStateOf(false)
    private var isOpen = false
    private var elapsed = 0f
    private val cues = ArrayDeque<Pair<Float, () -> Unit>>()
    private var frame by mutableIntStateOf(0)

    private fun syncLifecycleFlags() {
        val nextMorphing = visible && (moving || !isOpen || progress.value < 0.992f || buttonDrop.rect.width > 1f)
        val nextSettled = visible && isOpen && !moving && progress.value >= 0.992f
        if (morphingState != nextMorphing) morphingState = nextMorphing
        if (settledOpenState != nextSettled) settledOpenState = nextSettled
    }

    /** True while the overlay needs to be drawn (opening, open, or closing). */
    val isVisible: Boolean
        get() = visible

    /**
     * True while the liquid metaball shader should actively draw (during open/close motion).
     * Backed by a dedicated flag so reading it in composition never recomposes per frame.
     */
    val isMorphing: Boolean
        get() = morphingState

    /**
     * True once the panel has settled cleanly at its final open shape (zero extra shader cost).
     * Backed by a dedicated flag so reading it in composition never recomposes per frame.
     */
    val isSettledOpen: Boolean
        get() = settledOpenState

    fun place(
        panel: Rect,
        button: Rect,
        cornerPx: Float,
        anchorY: Float,
        density: Float,
    ) {
        if (panel == panelRect && button == buttonRect && cornerPx == panelCornerPx &&
            anchorY == this.anchorY && density == this.density
        ) return
        panelRect = panel
        buttonRect = button
        panelCornerPx = cornerPx
        this.anchorY = anchorY.coerceIn(0f, 1f)
        this.density = density.coerceAtLeast(1f)
        if (moving) {
            panelDrop.redirect(panelForm(panelPhase))
            buttonDrop.redirect(buttonForm(buttonPhase))
        } else if (isOpen && visible) {
            panelDrop.snap(panelForm(PanelPhase.Panel))
            buttonDrop.snap(buttonForm(ButtonPhase.Gone))
            frame++
        }
    }

    private fun panelForm(phase: PanelPhase): DropForm = when (phase) {
        PanelPhase.Button -> {
            val side = min(buttonRect.width, buttonRect.height).coerceAtLeast(1f)
            DropForm(buttonRect.center, Size(side, side), 0.72f, side / 2f)
        }
        PanelPhase.Pill -> {
            val pw = (panelRect.width * 0.62f).coerceAtLeast(min(buttonRect.width, panelRect.width))
            val ph = (panelRect.height * 0.28f).coerceAtLeast(buttonRect.height.coerceAtLeast(48f * density))
            val dir = if (anchorY < 0.5f) 1f else -1f
            val cy = buttonRect.center.y + dir * (ph * 0.55f + 8f * density)
            val cx = buttonRect.center.x.coerceIn(
                panelRect.left + pw / 2f,
                (panelRect.right - pw / 2f).coerceAtLeast(panelRect.left + pw / 2f),
            )
            DropForm(Offset(cx, cy), Size(pw, ph), 1f, min(pw, ph) / 2f)
        }
        PanelPhase.Panel -> DropForm(panelRect.center, panelRect.size, 1f, panelCornerPx)
    }

    private fun buttonForm(phase: ButtonPhase): DropForm = when (phase) {
        ButtonPhase.Button -> {
            val r = min(buttonRect.width, buttonRect.height) / 2f
            DropForm(buttonRect.center, buttonRect.size, 1f, r)
        }
        ButtonPhase.Swallowed -> {
            val side = min(buttonRect.width, buttonRect.height).coerceAtLeast(1f)
            DropForm(buttonRect.center, Size(side, side), 0.32f, side / 2f)
        }
        ButtonPhase.Gone -> {
            val side = min(buttonRect.width, buttonRect.height).coerceAtLeast(1f)
            DropForm(buttonRect.center, Size(side, side), 0f, side / 2f)
        }
    }

    private fun schedule(delaySeconds: Float, block: () -> Unit) {
        cues.addLast((elapsed + delaySeconds) to block)
    }

    /** Launches the jelly open sequence. Safe to call mid-close (keeps spring velocity). */
    fun open() {
        if (isOpen && visible) return
        cues.clear()
        elapsed = 0f
        isOpen = true
        val fresh = !visible
        visible = true
        val fusionPx = FUSION_DP * density
        if (fresh) {
            panelPhase = PanelPhase.Button
            buttonPhase = ButtonPhase.Button
            panelDrop.snap(panelForm(PanelPhase.Button))
            buttonDrop.snap(buttonForm(ButtonPhase.Button))
            progress.snap(0f)
            fusion.snap(fusionPx)
            faded.snap(1f)
        }
        val kickDir = if (anchorY < 0.5f) 1f else -1f
        panelPhase = PanelPhase.Pill
        buttonPhase = ButtonPhase.Swallowed
        panelDrop.aim(panelForm(PanelPhase.Pill), EJECT)
        panelDrop.kick.aim(kickDir * KICK_DP * density, KICK)
        buttonDrop.aim(buttonForm(ButtonPhase.Swallowed), SWALLOW)
        fusion.aim(fusionPx, FUSE)
        progress.aim(0.55f, EJECT)
        faded.aim(1f, FADE)

        schedule(0.055f) {
            if (!isOpen) return@schedule
            panelPhase = PanelPhase.Panel
            panelDrop.aim(panelForm(PanelPhase.Panel), BLOOM)
            panelDrop.kick.aim(0f, KICK)
            buttonPhase = ButtonPhase.Gone
            buttonDrop.aim(buttonForm(ButtonPhase.Gone), SWALLOW)
            progress.aim(1f, BLOOM)
        }
        schedule(0.18f) {
            if (!isOpen) return@schedule
            fusion.aim(0f, PART)
        }
        moving = true
        syncLifecycleFlags()
        frame++
    }

    /** Retracts the panel back into the anchor button with a gooey neck. */
    fun close() {
        if (!visible) return
        cues.clear()
        elapsed = 0f
        isOpen = false
        val fusionPx = FUSION_DP * density
        panelPhase = PanelPhase.Button
        buttonPhase = ButtonPhase.Button
        panelDrop.aim(panelForm(PanelPhase.Button), RETRACT)
        panelDrop.kick.aim(0f, KICK)
        buttonDrop.aim(buttonForm(ButtonPhase.Button), RETRACT_BTN)
        fusion.aim(fusionPx, FUSE)
        progress.aim(0f, RETRACT)
        faded.aim(0f, GONE)
        moving = true
        syncLifecycleFlags()
        frame++
    }

    fun snapOpen() {
        cues.clear()
        isOpen = true
        visible = true
        moving = false
        panelPhase = PanelPhase.Panel
        buttonPhase = ButtonPhase.Gone
        panelDrop.snap(panelForm(PanelPhase.Panel))
        buttonDrop.snap(buttonForm(ButtonPhase.Gone))
        progress.snap(1f)
        fusion.snap(0f)
        faded.snap(1f)
        syncLifecycleFlags()
        frame++
    }

    fun snapClosed() {
        cues.clear()
        isOpen = false
        visible = false
        moving = false
        progress.snap(0f)
        fusion.snap(0f)
        faded.snap(0f)
        syncLifecycleFlags()
        frame++
    }

    private fun advanceSprings(dt: Float) {
        panelDrop.advance(dt)
        buttonDrop.advance(dt)
        progress.advance(dt)
        fusion.advance(dt)
        faded.advance(dt)
    }

    /**
     * Advances springs by [dt] seconds, splitting the step at scheduled cue
     * boundaries so each cue fires only after the springs reach its timestamp.
     */
    internal fun step(dt: Float) {
        if (dt <= 0f) return
        var remaining = dt
        while (remaining > 0f) {
            val nextCueTime = cues.firstOrNull()?.first
            if (nextCueTime != null && nextCueTime <= elapsed + remaining) {
                val subStep = (nextCueTime - elapsed).coerceAtLeast(0f)
                if (subStep > 0f) advanceSprings(subStep)
                elapsed = maxOf(elapsed, nextCueTime)
                remaining -= subStep
                while (cues.isNotEmpty() && cues.first().first <= elapsed) {
                    cues.removeFirst().second.invoke()
                }
            } else {
                advanceSprings(remaining)
                elapsed += remaining
                remaining = 0f
            }
        }
    }

    /**
     * Steps the springs on display frames until everything settles.
     * Respects both the caller's [speed] multiplier (0.5x–2.0x) and the system
     * [MotionDurationScale] from the coroutine context (snapping immediately at 0x).
     */
    suspend fun runFrames(speed: Float = 1f) {
        val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (motionScale <= 0f) {
            if (isOpen) snapOpen() else snapClosed()
            return
        }
        val rate = speed.coerceIn(0.5f, 2.0f) / motionScale.coerceAtLeast(0.05f)
        while (runningLoop && moving) {
            withFrameNanos { }
        }
        if (!moving) return
        runningLoop = true
        try {
            var lastNanos = 0L
            var pendingDt = 0f
            while (moving) {
                val now = withFrameNanos { it }
                val rawDt = if (lastNanos == 0L) {
                    1f / 60f
                } else {
                    ((now - lastNanos) / 1_000_000_000f).coerceAtLeast(0f)
                }
                lastNanos = now
                pendingDt += rawDt * rate
                // FlexSpring is a closed-form damped-harmonic solution, so a frame
                // that arrives late can consume all the time it owes at once instead
                // of stretching the morph or losing the excess to a dt clamp.
                if (pendingDt > 0f) {
                    step(pendingDt)
                    pendingDt = 0f
                }
                val rested = cues.isEmpty() &&
                    panelDrop.rests &&
                    buttonDrop.rests &&
                    progress.rests(0.008f) &&
                    fusion.rests(1.0f) &&
                    faded.rests(0.015f)
                if (rested) {
                    moving = false
                    if (!isOpen) {
                        visible = false
                    } else {
                        panelDrop.snap(panelForm(PanelPhase.Panel))
                        buttonDrop.snap(buttonForm(ButtonPhase.Gone))
                        progress.snap(1f)
                        fusion.snap(0f)
                        faded.snap(1f)
                    }
                }
                syncLifecycleFlags()
                frame++
            }
        } finally {
            runningLoop = false
        }
    }

    /** Current metaball drop geometry in overlay-local pixels. */
    fun drops(): GlassDrops {
        frame
        return GlassDrops(
            panel = panelDrop.rect,
            panelRadius = panelDrop.corner,
            button = buttonDrop.rect,
            buttonRadius = buttonDrop.corner,
            blend = fusion.value.coerceAtLeast(0f),
        )
    }

    /** 0..1 overall morph progress for dimming scrims and fading menu content. */
    fun share(): Float {
        frame
        return progress.value.coerceIn(0f, 1f)
    }

    /**
     * 0..1 blend factor for handing off from the gooey metaball neck to the panel's
     * real rounded-rect `liquidGlass` surface early in the bloom (zero late pop).
     */
    fun settledBlend(): Float {
        frame
        if (!visible) return 0f
        if (!moving && isOpen) return 1f
        return ((progress.value - 0.12f) / 0.30f).coerceIn(0f, 1f)
    }

    /** 0..1 opacity for the glass surface itself (fades cleanly on retract). */
    fun surfaceAlpha(): Float {
        frame
        if (!visible) return 0f
        return if (isOpen) 1f else faded.value.coerceIn(0f, 1f)
    }

    /** Content translation offset relative to the settled panel's center. */
    fun contentOffset(): Offset {
        frame
        return panelDrop.rect.center - panelRect.center
    }

    /** Content scale so menu items grow smoothly inside the expanding liquid drop. */
    fun contentScale(): Float {
        frame
        if (panelRect.width <= 1f || panelRect.height <= 1f) return 1f
        val sx = panelDrop.rect.width / panelRect.width
        val sy = panelDrop.rect.height / panelRect.height
        return min(sx, sy).coerceIn(0.42f, 1.06f)
    }

    private companion object {
        const val FUSION_DP = 34f
        const val KICK_DP = 14f

        val EJECT = Pull(damping = 0.68f, response = 0.34f)
        val BLOOM = Pull(damping = 0.72f, response = 0.36f)
        val SWALLOW = Pull(damping = 0.80f, response = 0.24f)
        val RETRACT = Pull(damping = 0.86f, response = 0.22f)
        val RETRACT_BTN = Pull(damping = 0.80f, response = 0.20f)
        val KICK = Pull(damping = 0.62f, response = 0.24f)
        val FUSE = Pull(damping = 1f, response = 0.09f)
        val PART = Pull(damping = 1f, response = 0.28f)
        val FADE = Pull(damping = 1f, response = 0.14f)
        val GONE = Pull(damping = 1f, response = 0.16f)
    }
}
