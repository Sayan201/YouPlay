/*
 * Copyright (C) 2026-2027 YouPlay
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.launch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.SurfaceControl
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin spring physics and timeline for the **Kinetic Punch Monochrome** YouPlay splash
 * screen (snappy ~1.36 s sequence: drop-in squash-and-stretch Y, elastic horizontal Play launch,
 * concentric light ring, diagonal specular glint flash, and zoom-fade reveal into Home).
 *
 * Shared by both the Android 12+ native [YouPlaySplashView] and the Compose fallback
 * [com.music.bitchord.ui.components.ChordPlayLaunchOverlay] so Android 8–16+ render identically.
 */
object YouPlaySplashTimings {
    /** Deep OLED charcoal-black backing matching the preview canvas. */
    const val BACKGROUND_ARGB: Int = 0xFF07080B.toInt()
    const val VIEW_BOX: Float = 120f
    const val LOGO_SIZE_DP: Float = 112f
    const val HALO_SIZE_DP: Float = 224f
    const val RING_SIZE_DP: Float = 110f
    const val RING_CORNER_DP: Float = 30f

    /** End of active hold before zoom-fade exit starts (seconds). */
    const val HOLD_END_SEC: Float = 0.96f
    /** Duration of the zoom-and-fade reveal into the app (seconds). */
    const val EXIT_DUR_SEC: Float = 0.40f
    /** Total splash sequence duration (seconds). */
    const val TOTAL_SEC: Float = HOLD_END_SEC + EXIT_DUR_SEC
    const val FIRST_DRAW_WAIT_MS: Long = 400L
    /** Wait briefly for Android 12+ `setOnExitAnimationListener` before running cold-launch fallback. */
    const val COLD_LAUNCH_FALLBACK_DELAY_MS: Long = 220L

    fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
    fun easeOutCubic(x: Float): Float {
        val c = clamp01(x)
        return 1f - (1f - c).pow(3)
    }
    fun easeInOutCubic(x: Float): Float {
        val c = clamp01(x)
        return if (c < 0.5f) 4f * c * c * c else 1f - (-2f * c + 2f).pow(3) / 2f
    }
}

/**
 * Process-lifetime gate ensuring the cold-launch splash runs at most once per app process —
 * including the very first launch into onboarding — and never replays when reopening the app
 * while it is already running (changing songs, tapping notifications/widgets, or rotating).
 */
class ColdLaunchSplashGuard {
    private var claimed = false
    private var started = false

    @Synchronized
    fun tryClaim(
        hasSavedState: Boolean,
        reducedMotion: Boolean,
        isShortcutOrDeepLink: Boolean,
    ): Boolean {
        if (claimed) return false
        claimed = true
        return !hasSavedState && !reducedMotion && !isShortcutOrDeepLink
    }

    @Synchronized
    fun markStarted(): Boolean {
        if (started) return false
        started = true
        return true
    }
}

/** Frame snapshot produced by [YouPlaySplashSimulation.step]. */
data class YouPlaySplashFrame(
    val elapsedSec: Float,
    val splashAlpha: Float,
    val splashScale: Float,
    val logoAlpha: Float,
    val logoScale: Float,
    val yShiftX: Float,
    val yShiftY: Float,
    val yScaleX: Float,
    val yScaleY: Float,
    val playAlpha: Float,
    val playShiftX: Float,
    val playScaleX: Float,
    val playScaleY: Float,
    val haloAlpha: Float,
    val haloScale: Float,
    val ringAlpha: Float,
    val ringScale: Float,
    val glintAlpha: Float,
    val glintTranslateX: Float,
    val isDone: Boolean,
)

/**
 * Semi-implicit Euler spring matching the reference HTML preview's 60 fps physics.
 * Allocation-free per frame.
 */
class YouPlaySplashSimulation {

    private class Spring(
        var value: Float,
        val stiffness: Float,
        val damping: Float,
        val mass: Float = 1f,
    ) {
        var target: Float = value
        var velocity: Float = 0f

        fun reset(v: Float) {
            value = v
            target = v
            velocity = 0f
        }

        fun step(dt: Float): Float {
            val force = -stiffness * (value - target)
            val damper = -damping * velocity
            val accel = (force + damper) / mass
            velocity += accel * dt
            value += velocity * dt
            return value
        }
    }

    private var elapsed = 0f

    private val sContainerScale = Spring(0.92f, stiffness = 260f, damping = 20f)
    private val sYShiftX = Spring(6f, stiffness = 240f, damping = 18f)
    private val sYShiftY = Spring(-26f, stiffness = 290f, damping = 16f)
    private val sYScaleX = Spring(0.86f, stiffness = 300f, damping = 15f)
    private val sYScaleY = Spring(1.18f, stiffness = 300f, damping = 15f)
    private val sPlayX = Spring(-26f, stiffness = 240f, damping = 14f)
    private val sPlayScaleX = Spring(0.5f, stiffness = 260f, damping = 16f)
    private val sPlayScaleY = Spring(0.5f, stiffness = 260f, damping = 16f)

    fun reset() {
        elapsed = 0f
        sContainerScale.reset(0.92f)
        sYShiftX.reset(6f)
        sYShiftY.reset(-26f)
        sYScaleX.reset(0.86f)
        sYScaleY.reset(1.18f)
        sPlayX.reset(-26f)
        sPlayScaleX.reset(0.5f)
        sPlayScaleY.reset(0.5f)
    }

    fun step(rawDtSec: Float): YouPlaySplashFrame {
        val dt = rawDtSec.coerceIn(0f, 0.05f)
        elapsed += dt
        val t = elapsed

        val logoAlpha = YouPlaySplashTimings.clamp01(t / 0.16f)
        sContainerScale.target = 1f

        // Y drops in from above and squashes briefly on impact
        sYShiftY.target = 0f
        if (t < 0.18f) {
            sYScaleX.target = 1.12f
            sYScaleY.target = 0.88f
        } else {
            sYScaleX.target = 1f
            sYScaleY.target = 1f
        }

        // Launch Play triangle horizontally with directional elastic stretch
        if (t >= 0.24f) {
            sYShiftX.target = 0f
            sPlayX.target = 0f
            if (t < 0.38f) {
                sPlayScaleX.target = 1.24f
                sPlayScaleY.target = 0.84f
            } else {
                sPlayScaleX.target = 1f
                sPlayScaleY.target = 1f
            }
        }

        // Single thin concentric light ring on lock-in (0.48 s → 1.00 s)
        val ringAlpha: Float
        val ringScale: Float
        if (t in 0.48f..1.00f) {
            val p = YouPlaySplashTimings.easeOutCubic((t - 0.48f) / 0.52f)
            ringAlpha = (1f - p) * 0.85f
            ringScale = 0.92f + p * 0.92f
        } else {
            ringAlpha = 0f
            ringScale = 0.92f
        }

        // Crisp diagonal specular sheen sweep (0.50 s → 0.88 s)
        // Shifts the [-130..-66] band (center -98) by [0..320] so it enters from
        // left, crosses dead center (60, 60) at p = 0.5, and exits cleanly right.
        val glintAlpha: Float
        val glintTranslateX: Float
        if (t in 0.50f..0.88f) {
            val p = (t - 0.50f) / 0.38f
            glintAlpha = sin(p * PI).toFloat() * 0.48f
            glintTranslateX = YouPlaySplashTimings.easeInOutCubic(p) * 320f
        } else {
            glintAlpha = 0f
            glintTranslateX = 0f
        }

        // Ambient monochrome radial glow bloom
        val haloIn = YouPlaySplashTimings.clamp01((t - 0.24f) / 0.45f)
        val haloEased = YouPlaySplashTimings.easeOutCubic(haloIn)
        val haloAlpha = haloEased * 0.88f
        val haloScale = 0.82f + haloEased * 0.20f

        val playAlpha = YouPlaySplashTimings.clamp01((t - 0.20f) / 0.12f)

        // Zoom-and-fade reveal into Home
        val exitP = if (t >= YouPlaySplashTimings.HOLD_END_SEC) {
            YouPlaySplashTimings.clamp01((t - YouPlaySplashTimings.HOLD_END_SEC) / YouPlaySplashTimings.EXIT_DUR_SEC)
        } else {
            0f
        }
        val exitEased = YouPlaySplashTimings.easeInOutCubic(exitP)
        val splashAlpha = 1f - exitEased
        val splashScale = 1f + exitEased * 0.08f

        return YouPlaySplashFrame(
            elapsedSec = t,
            splashAlpha = splashAlpha,
            splashScale = splashScale,
            logoAlpha = logoAlpha,
            logoScale = sContainerScale.step(dt),
            yShiftX = sYShiftX.step(dt),
            yShiftY = sYShiftY.step(dt),
            yScaleX = sYScaleX.step(dt),
            yScaleY = sYScaleY.step(dt),
            playAlpha = playAlpha,
            playShiftX = sPlayX.step(dt),
            playScaleX = sPlayScaleX.step(dt),
            playScaleY = sPlayScaleY.step(dt),
            haloAlpha = haloAlpha,
            haloScale = haloScale,
            ringAlpha = ringAlpha,
            ringScale = ringScale,
            glintAlpha = glintAlpha,
            glintTranslateX = glintTranslateX,
            isDone = t >= YouPlaySplashTimings.TOTAL_SEC,
        )
    }
}

/** Exact YouPlay Y + Play SVG paths in the 120×120 reference viewBox. */
object YouPlayLogoPaths {
    fun buildYStemPath(out: Path = Path()): Path {
        out.reset()
        out.moveTo(31f, 33f)
        out.lineTo(50f, 61f)
        out.lineTo(50f, 87f)
        return out
    }

    fun buildYBranchPath(out: Path = Path()): Path {
        out.reset()
        out.moveTo(69f, 33f)
        out.lineTo(50f, 61f)
        return out
    }

    fun buildPlayPath(out: Path = Path()): Path {
        out.reset()
        out.moveTo(68f, 49.2f)
        out.cubicTo(68f, 45.8f, 71.7f, 43.7f, 74.6f, 45.4f)
        out.lineTo(92.0f, 55.4f)
        out.cubicTo(94.9f, 57.1f, 94.9f, 61.3f, 92.0f, 63.0f)
        out.lineTo(74.6f, 73.0f)
        out.cubicTo(71.7f, 74.7f, 68f, 72.6f, 68f, 69.2f)
        out.close()
        return out
    }
}

/**
 * Android 12+ native overlay driving the **Kinetic Punch Monochrome** splash directly on the
 * Activity decor view at full display refresh rate, before Compose finishes its first layout.
 */
class YouPlaySplashView(context: Context) : View(context), Choreographer.FrameCallback {

    private val simulation = YouPlaySplashSimulation()
    private var frame: YouPlaySplashFrame = simulation.step(0f)

    private val yStemPath = YouPlayLogoPaths.buildYStemPath()
    private val yBranchPath = YouPlayLogoPaths.buildYBranchPath()
    private val playPath = YouPlayLogoPaths.buildPlayPath()

    private val yPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 15f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glintClipPath = Path()
    private val ringRect = RectF()
    private val glintRect = RectF(-130f, -35f, -66f, 155f)
    private val glintClipRect = RectF(6f, 6f, 114f, 114f)

    private var haloShader: RadialGradient? = null
    private var lastHaloRadius = -1f
    private val glintShader = LinearGradient(
        -130f, 0f, -66f, 22f,
        intArrayOf(
            Color.TRANSPARENT,
            Color.argb(173, 255, 255, 255),
            Color.argb(173, 255, 255, 255),
            Color.TRANSPARENT,
        ),
        floatArrayOf(0f, 0.44f, 0.56f, 1f),
        Shader.TileMode.CLAMP,
    )

    private var running = false
    private var lastFrameNanos = 0L
    private var onFirstDraw: (() -> Unit)? = null
    private var onDone: (() -> Unit)? = null
    private var hostRoot: ViewGroup? = null
    private val firstDrawFallback = Runnable { firstDrawn() }

    init {
        isClickable = false
        isFocusable = false
        glintClipPath.addRoundRect(glintClipRect, 28f, 28f, Path.Direction.CW)
    }

    fun runOver(
        root: ViewGroup,
        iconView: View?,
        onCovered: () -> Unit,
        onSettled: () -> Unit,
    ) {
        hostRoot = root
        onDone = onSettled
        simulation.reset()
        frame = simulation.step(0f)
        root.addView(
            this,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        val iconSurface = iconSurfaceOf(iconView)
        val begin = {
            postOnAnimation {
                postOnAnimation {
                    onCovered()
                    startLoop()
                }
            }
        }
        onFirstDraw = {
            if (iconSurface == null) {
                begin()
            } else {
                postOnAnimation {
                    hideWithNextDraw(iconSurface)
                    invalidate()
                    begin()
                }
            }
        }
        invalidate()
        postDelayed(firstDrawFallback, YouPlaySplashTimings.FIRST_DRAW_WAIT_MS)
    }

    private fun startLoop() {
        if (running) return
        running = true
        lastFrameNanos = SystemClock.elapsedRealtimeNanos()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val now = if (frameTimeNanos > 0L) frameTimeNanos else SystemClock.elapsedRealtimeNanos()
        val rawDtSec = ((now - lastFrameNanos).coerceAtLeast(0L)) / 1_000_000_000f
        lastFrameNanos = now
        frame = simulation.step(rawDtSec)
        invalidate()

        if (frame.isDone) {
            finish()
        } else {
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun finish() {
        running = false
        removeCallbacks(firstDrawFallback)
        onFirstDraw = null
        Choreographer.getInstance().removeFrameCallback(this)
        val callback = onDone
        onDone = null
        hostRoot?.let { root -> runCatching { root.removeView(this) } }
        hostRoot = null
        callback?.invoke()
    }

    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(firstDrawFallback)
        onFirstDraw = null
        Choreographer.getInstance().removeFrameCallback(this)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val f = frame
        val alphaInt = (f.splashAlpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (alphaInt <= 0) {
            firstDrawn()
            return
        }

        val cx = w / 2f
        val cy = h / 2f
        val density = resources.displayMetrics.density

        canvas.save()
        canvas.scale(f.splashScale, f.splashScale, cx, cy)

        // Pitch-black OLED backing (#07080B)
        canvas.drawColor(withAlpha(YouPlaySplashTimings.BACKGROUND_ARGB, f.splashAlpha))

        // Soft monochrome ambient halo behind the mark
        val haloAlpha = f.haloAlpha * f.splashAlpha
        if (haloAlpha > 0.005f) {
            val haloRadius = (YouPlaySplashTimings.HALO_SIZE_DP * density / 2f) * f.haloScale
            if (haloShader == null || kotlin.math.abs(haloRadius - lastHaloRadius) > 0.5f) {
                lastHaloRadius = haloRadius
                haloShader = RadialGradient(
                    0f, 0f, haloRadius.coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb(62, 255, 255, 255),
                        Color.argb(20, 210, 222, 240),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.save()
            canvas.translate(cx, cy)
            haloPaint.shader = haloShader
            haloPaint.alpha = (haloAlpha * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, haloRadius, haloPaint)
            canvas.restore()
        }

        // Single thin concentric rounded-square light ring on lock-in
        val ringAlpha = f.ringAlpha * f.splashAlpha
        if (ringAlpha > 0.005f) {
            val half = (YouPlaySplashTimings.RING_SIZE_DP * density / 2f) * f.ringScale
            val corner = YouPlaySplashTimings.RING_CORNER_DP * density * f.ringScale
            ringRect.set(cx - half, cy - half, cx + half, cy + half)
            ringGlowPaint.strokeWidth = 6f * density
            ringGlowPaint.color = withAlpha(Color.WHITE, 0.16f * ringAlpha)
            canvas.drawRoundRect(ringRect, corner, corner, ringGlowPaint)
            ringPaint.strokeWidth = 1.5f * density
            ringPaint.color = withAlpha(Color.WHITE, 0.72f * ringAlpha)
            canvas.drawRoundRect(ringRect, corner, corner, ringPaint)
        }

        // Pure white Y + Play mark in reference 120×120 viewBox coordinates
        val logoAlpha = f.logoAlpha * f.splashAlpha
        if (logoAlpha > 0.005f) {
            val logoSizePx = YouPlaySplashTimings.LOGO_SIZE_DP * density
            val unitScale = logoSizePx / YouPlaySplashTimings.VIEW_BOX
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(f.logoScale * unitScale, f.logoScale * unitScale)
            canvas.translate(-YouPlaySplashTimings.VIEW_BOX / 2f, -YouPlaySplashTimings.VIEW_BOX / 2f)

            // Y mark (drop-in squash-and-stretch pivoted at (50, 61))
            yPaint.alpha = (logoAlpha * 255f).roundToInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(f.yShiftX, f.yShiftY)
            canvas.translate(50f, 61f)
            canvas.scale(f.yScaleX, f.yScaleY)
            canvas.translate(-50f, -61f)
            canvas.drawPath(yStemPath, yPaint)
            canvas.drawPath(yBranchPath, yPaint)
            canvas.restore()

            // Play triangle (horizontal elastic launch pivoted at (78, 59))
            val playAlpha = (f.playAlpha * logoAlpha).coerceIn(0f, 1f)
            if (playAlpha > 0.005f) {
                playPaint.alpha = (playAlpha * 255f).roundToInt().coerceIn(0, 255)
                canvas.save()
                canvas.translate(f.playShiftX, 0f)
                canvas.translate(78f, 59f)
                canvas.scale(f.playScaleX, f.playScaleY)
                canvas.translate(-78f, -59f)
                canvas.drawPath(playPath, playPaint)
                canvas.restore()
            }

            // Crisp diagonal specular glint flash across the mark stage
            val glintAlpha = f.glintAlpha * logoAlpha
            if (glintAlpha > 0.005f) {
                canvas.save()
                canvas.clipPath(glintClipPath)
                canvas.rotate(28f, 60f, 60f)
                canvas.translate(f.glintTranslateX, 0f)
                glintPaint.shader = glintShader
                glintPaint.alpha = (glintAlpha * 255f).roundToInt().coerceIn(0, 255)
                canvas.drawRect(glintRect, glintPaint)
                canvas.restore()
            }

            canvas.restore()
        }

        canvas.restore()
        firstDrawn()
    }

    private fun iconSurfaceOf(icon: View?): SurfaceControl? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching { (icon as? SurfaceView)?.surfaceControl?.takeIf { it.isValid } }.getOrNull()
    }

    private fun hideWithNextDraw(surface: SurfaceControl) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            val hide = SurfaceControl.Transaction().setAlpha(surface, 0f)
            if (rootSurfaceControl?.applyTransactionOnDraw(hide) != true) hide.apply()
        }
    }

    private fun firstDrawn() {
        removeCallbacks(firstDrawFallback)
        val then = onFirstDraw ?: return
        onFirstDraw = null
        then()
    }

    private fun withAlpha(color: Int, factor: Float): Int {
        val alpha = (Color.alpha(color) * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
