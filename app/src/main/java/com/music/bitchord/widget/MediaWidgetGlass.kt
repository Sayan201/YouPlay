package com.music.bitchord.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Shared CPU bitmap renderer for YouPlay's glass home-screen widgets:
 * - **Vinyl Sleeve Glass Card** (2×2 & 4×2)
 * - **Lyric Peek Glass** (4×2, with audio quality pill)
 * - **Listening Bento & Quick Mixes** (4×2, real 7-day sparkline)
 *
 * All heavy visual layers (frosted tint, specular 1dp rim, vinyl grooves,
 * Comet progress glow, audio quality pill, sparkline) are baked into a single
 * crisp ARGB_8888 bitmap per widget update so `RemoteViews` stays featherlight
 * and identical across Android 8–16+ launchers.
 */
internal object MediaWidgetGlass {

    /**
     * Picks a rich, dark-friendly tint color from [bitmap], falling back to a
     * subtle obsidian-rose accent when no artwork is available.
     */
    fun extractAccentColor(bitmap: Bitmap?): Int {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
            return Color.rgb(185, 88, 128)
        }
        val stepX = max(1, bitmap.width / 16)
        val stepY = max(1, bitmap.height / 16)
        val hsv = FloatArray(3)
        var bestScore = -1f
        var bestColor = Color.rgb(185, 88, 128)
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val c = bitmap.getPixel(x, y)
                if (Color.alpha(c) < 200) continue
                sumR += Color.red(c)
                sumG += Color.green(c)
                sumB += Color.blue(c)
                count++
                Color.colorToHSV(c, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                // Prefer colorful, mid-to-bright tones that glow nicely on dark glass.
                val score = sat * 1.4f + (1f - abs(valB - 0.62f)) * 0.6f
                if (valB in 0.22f..0.95f && score > bestScore) {
                    bestScore = score
                    bestColor = c
                }
            }
        }
        if (bestScore < 0.25f && count > 0) {
            bestColor = Color.rgb(
                (sumR / count).toInt(),
                (sumG / count).toInt(),
                (sumB / count).toInt(),
            )
        }
        Color.colorToHSV(bestColor, hsv)
        hsv[1] = hsv[1].coerceIn(0.28f, 0.78f)
        hsv[2] = hsv[2].coerceIn(0.55f, 0.92f)
        return Color.HSVToColor(hsv)
    }

    /** Formats milliseconds as `4h 22m` or `38m` or `0m`. */
    fun formatDurationSummary(totalMs: Long): String {
        val totalMinutes = (totalMs / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m listened"
            hours > 0L -> "${hours}h listened"
            else -> "${mins}m listened"
        }
    }

    /** Formats playback position as `m:ss`. */
    fun formatClock(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    internal const val VINYL_WIDE_MIN_DP = 235
    internal const val VINYL_WIDE_MIN_ASPECT = 1.32f
    internal const val VINYL_WIDE_SHUFFLE_MIN_DP = 305
    internal const val VINYL_COMPACT_NARROW_MAX_DP = 138
    internal const val BENTO_COMPACT_MAX_HEIGHT_DP = 185

    /**
     * Picks the horizontal 4×2 Vinyl Glass layout only when the widget is both
     * wide enough AND genuinely landscape-proportioned. Tablet 2×2 widgets often
     * exceed 215dp while staying nearly square, so width alone forced them into
     * the wide layout and collided controls with the sleeve.
     */
    internal fun useWideVinylLayout(wDp: Int, hDp: Int): Boolean {
        if (wDp < VINYL_WIDE_MIN_DP) return false
        val safeH = hDp.coerceAtLeast(1)
        return wDp.toFloat() >= safeH.toFloat() * VINYL_WIDE_MIN_ASPECT
    }

    /** Shows the optional Shuffle button only when 4 buttons fit comfortably with breathing room. */
    internal fun showWideShuffle(wDp: Int): Boolean = wDp >= VINYL_WIDE_SHUFFLE_MIN_DP

    /** Drops the inline Comet bar on narrow 2×2 spans so transport controls fit inside 110dp. */
    internal fun useNarrowCompactVinyl(wDp: Int): Boolean = wDp < VINYL_COMPACT_NARROW_MAX_DP

    /** Uses tighter Quick Mix icon/bar sizing on compact Bento heights down to 132dp. */
    internal fun useCompactBento(hDp: Int): Boolean = hDp < BENTO_COMPACT_MAX_HEIGHT_DP

    /**
     * Renders only the frosted obsidian glass card backdrop + ambient radial tints +
     * specular border. Free of baked artwork/text so `scaleType="fitXY"` never shifts
     * or distorts foreground RemoteViews controls on any launcher grid.
     */
    fun renderGlassBackdrop(
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        primaryTint: Int,
        secondaryTint: Int,
        borderAlpha: Float = 0.14f,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawGlassCard(
            canvas = Canvas(out),
            w = w.toFloat(),
            h = h.toFloat(),
            radius = cornerRadiusPx,
            primaryTint = primaryTint,
            secondaryTint = secondaryTint,
            borderAlpha = borderAlpha,
        )
        return out
    }

    /**
     * Renders the square album sleeve with glossy vinyl disc peeking out the right
     * at a fixed `1.42 : 1` aspect ratio. Placed inside a `fitStart` ImageView so
     * it stays perfectly circular/square and never overlaps transport controls.
     */
    fun renderVinylArtwork(
        heightPx: Int,
        artwork: Bitmap?,
        accentColor: Int = extractAccentColor(artwork),
    ): Bitmap {
        val h = heightPx.coerceAtLeast(48)
        val w = (h * 1.42f).roundToInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val pad = h * 0.04f
        val sleeveSize = h - pad * 2f
        val discRadius = sleeveSize * 0.44f
        val discCx = (pad + sleeveSize * 0.92f).coerceAtMost(w - pad - discRadius)
        val discCy = pad + sleeveSize / 2f
        drawVinylDisc(canvas, discCx, discCy, discRadius, accentColor)
        drawRoundedArtwork(canvas, artwork, pad, pad, sleeveSize, sleeveSize * 0.12f, accentColor)
        return out
    }

    /**
     * Renders a standalone Comet progress strip (track + glow + bright tip bloom)
     * sized for its own native RemoteViews slot.
     */
    fun renderCometStrip(
        widthPx: Int,
        heightPx: Int,
        fraction: Float,
        accentColor: Int,
        trackHeightPx: Float,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(24)
        val h = heightPx.coerceAtLeast(12)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val padX = (trackHeightPx * 2.8f).coerceAtMost(w * 0.12f)
        drawCometProgress(
            canvas = Canvas(out),
            left = padX,
            right = (w - padX).coerceAtLeast(padX + 1f),
            centerY = h / 2f,
            trackH = trackHeightPx,
            fraction = fraction,
            accentColor = accentColor,
        )
        return out
    }

    /** Renders a crisp square rounded album thumbnail for Bento's bottom Resume pill. */
    fun renderRoundedThumb(
        sizePx: Int,
        artwork: Bitmap?,
        radiusPx: Float,
        fallbackColor: Int,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(24)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        drawRoundedArtwork(Canvas(out), artwork, 0f, 0f, s.toFloat(), radiusPx, fallbackColor)
        return out
    }

    /** Renders the 7-day gradient sparkline bars for Bento's native stats tile. */
    fun renderSparkline(
        widthPx: Int,
        heightPx: Int,
        weekDailyMs: List<Long>,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(48)
        val h = heightPx.coerceAtLeast(24)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bars = if (weekDailyMs.size == 7) weekDailyMs else List(7) { 0L }
        val totalMs = bars.sum()
        val maxBar = (bars.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val slotW = w / 7f
        val barW = (slotW * 0.44f).coerceAtLeast(6f)
        val r = barW / 2f
        val topPad = 2f
        val bottomPad = 2f
        val usableH = (h - topPad - bottomPad).coerceAtLeast(10f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 255, 255, 255) }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, topPad, 0f, h - bottomPad,
                Color.rgb(190, 130, 255), Color.rgb(255, 118, 152),
                Shader.TileMode.CLAMP,
            )
        }
        bars.forEachIndexed { idx, ms ->
            val cx = slotW * idx + slotW / 2f
            canvas.drawRoundRect(RectF(cx - r, topPad, cx + r, h - bottomPad), r, r, trackPaint)
            val frac = if (totalMs <= 0L) 0.14f else (ms.toFloat() / maxBar.toFloat()).coerceIn(0.12f, 1f)
            val barTop = (h - bottomPad) - usableH * frac
            canvas.drawRoundRect(RectF(cx - r, barTop, cx + r, h - bottomPad), r, r, fillPaint)
        }
        return out
    }

    /**
     * Renders a crisp square gradient Quick Mix icon tile (`0` = Supermix, `1` = Liked,
     * `2` = Library) meant for a `fitCenter` ImageView so it scales automatically across
     * phones, foldables, and tablets without clipping or distorting.
     */
    fun renderMixTile(sizePx: Int, index: Int): Bitmap {
        val s = sizePx.coerceAtLeast(48)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val (c1, c2) = when (index) {
            0 -> Color.rgb(122, 92, 255) to Color.rgb(255, 112, 166)
            1 -> Color.rgb(255, 64, 112) to Color.rgb(132, 92, 255)
            else -> Color.rgb(48, 178, 255) to Color.rgb(168, 86, 255)
        }
        val rect = RectF(0f, 0f, s.toFloat(), s.toFloat())
        val radius = s * 0.23f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, s.toFloat(), s.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        drawMixGlyph(canvas, index, s / 2f, s / 2f, s * 0.25f)
        return out
    }

    internal fun shiftHuePublic(color: Int, delta: Float): Int = shiftHue(color, delta)

    private const val COMPACT_PAD_DP = 12f
    private const val COMPACT_BOTTOM_STACK_DP = 72f
    // Matches widget_vinyl_compact.xml: paddingRight (10) + next (28) + margins (4+4) + toggle (30) + prev (28) + glow gap (8).
    internal const val COMPACT_BUTTON_RESERVE_DP = 112f
    // Matches widget_vinyl_compact.xml: paddingBottom (10) + half of 30dp toggle height (15).
    internal const val COMPACT_BUTTON_CENTER_FROM_BOTTOM_DP = 25f
    private const val COMPACT_MIN_BAR_DP = 24f

    /**
     * Computes `(leftPx, rightPx, centerYPx)` for the 2×2 Vinyl Glass Comet bar so it
     * stays vertically centered with the transport buttons and clears the previous button
     * plus its tip glow. Returns `null` when the widget is too narrow to fit both.
     */
    internal fun compactCometBarBounds(widthPx: Int, heightPx: Int, density: Float): Triple<Float, Float, Float>? {
        val left = COMPACT_PAD_DP * density
        val right = widthPx - COMPACT_BUTTON_RESERVE_DP * density
        if (right - left < COMPACT_MIN_BAR_DP * density) return null
        val centerY = heightPx - COMPACT_BUTTON_CENTER_FROM_BOTTOM_DP * density
        return Triple(left, right, centerY)
    }

    /**
     * Computes the 2×2 Vinyl Glass album sleeve side length while reserving clear space
     * below for the title, artist + inline quality pill row, and transport controls.
     */
    internal fun compactSleeveSize(widthPx: Int, heightPx: Int, density: Float): Float {
        val pad = COMPACT_PAD_DP * density
        val maxFromBottom = (heightPx - pad - COMPACT_BOTTOM_STACK_DP * density).coerceAtLeast(36f * density)
        val cap = min(heightPx * 0.50f, widthPx * 0.58f)
        return min(maxFromBottom, cap).coerceAtLeast(36f * density)
    }

    /**
     * Widget #1: **Vinyl Sleeve Glass Card** background + vinyl disc + cover +
     * optional audio quality pill (wide only; compact 2×2 uses a native RemoteViews pill) +
     * Comet progress bar.
     */
    fun renderVinyl(
        context: Context,
        snapshot: MediaWidgetSnapshot,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        isWide: Boolean,
        artwork: Bitmap?,
        density: Float = context.resources.displayMetrics.density,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val d = density
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val accent = extractAccentColor(artwork)

        drawGlassCard(
            canvas = canvas,
            w = w.toFloat(),
            h = h.toFloat(),
            radius = cornerRadiusPx,
            primaryTint = accent,
            secondaryTint = shiftHue(accent, 145f),
            borderAlpha = 0.14f,
        )

        val pad = if (isWide) 14f * d else COMPACT_PAD_DP * d
        if (isWide) {
            // Square album sleeve on the left, glossy vinyl record peeking out the right.
            val sleeveSize = (h - pad * 2f - 22f * d).coerceIn(56f * d, h * 0.70f)
            val sleeveLeft = pad
            val sleeveTop = pad
            val discRadius = sleeveSize * 0.45f
            val discCx = sleeveLeft + sleeveSize * 0.90f
            val discCy = sleeveTop + sleeveSize / 2f
            drawVinylDisc(canvas, discCx, discCy, discRadius, accent)
            drawRoundedArtwork(canvas, artwork, sleeveLeft, sleeveTop, sleeveSize, 12f * d, accent)

            // Comet progress bar along the foot of the wide card.
            val barY = h - pad - 11f * d
            val barLeft = pad
            val barRight = w - pad
            drawCometProgress(canvas, barLeft, barRight, barY, 3.5f * d, snapshot.progressFraction, accent)

            // Timestamps beneath bar when duration is known.
            if (snapshot.durationMs > 0L) {
                val timePaint = textPaint(9.5f * d, Color.argb(155, 255, 255, 255), bold = false)
                val baseline = barY + 12.5f * d
                canvas.drawText(formatClock(snapshot.positionMs), barLeft, baseline, timePaint)
                val totalStr = formatClock(snapshot.durationMs)
                val totalW = timePaint.measureText(totalStr)
                canvas.drawText(totalStr, barRight - totalW, baseline, timePaint)
            }
        } else {
            // Compact 2×2: cover sleeve + peeking vinyl on top half, bar aligned with transport buttons.
            val sleeveSize = compactSleeveSize(w, h, d)
            val sleeveLeft = pad
            val sleeveTop = pad
            val discRadius = sleeveSize * 0.44f
            val discCx = (sleeveLeft + sleeveSize * 0.92f).coerceAtMost(w - pad - discRadius)
            val discCy = sleeveTop + sleeveSize / 2f
            drawVinylDisc(canvas, discCx, discCy, discRadius, accent)
            drawRoundedArtwork(canvas, artwork, sleeveLeft, sleeveTop, sleeveSize, 10f * d, accent)

            // Comet progress bar vertically centered with buttons, ending cleanly before previous icon.
            compactCometBarBounds(w, h, d)?.let { (barLeft, barRight, barY) ->
                drawCometProgress(canvas, barLeft, barRight, barY, 3f * d, snapshot.progressFraction, accent)
            }
        }

        // Wide card bakes the quality pill in the top-right corner; 2×2 renders it as a native
        // RemoteViews TextView inline with the artist line so it never overlaps controls.
        if (isWide) {
            snapshot.qualityBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                drawQualityPillRightAligned(
                    canvas = canvas,
                    text = badge,
                    right = w - pad,
                    top = pad,
                    height = 18f * d,
                    textSize = 9.5f * d,
                    accentColor = accent,
                    highlightLossless = snapshot.isLossless,
                )
            }
        }

        return out
    }

    /**
     * Widget #3: **Lyric Peek Glass** with full-bleed album artwork in the background,
     * progressively blurred downward from the seekbar, plus Comet progress bar, rounded
     * mini cover, and audio quality indicator pill (matching Widget #1).
     */
    fun renderLyricPeek(
        context: Context,
        snapshot: MediaWidgetSnapshot,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        artwork: Bitmap?,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val d = context.resources.displayMetrics.density
        val pad = 14f * d
        // Comet progress bar sits cleanly between lyrics area and bottom player strip.
        val barY = h - 54f * d
        val accent = extractAccentColor(artwork)

        // Compose full-bleed artwork first on an opaque canvas so the separable box blur
        // can sample clean pixels with zero transparent edge bleed.
        val composed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val artCanvas = Canvas(composed)
        with(MediaWidgetArt) {
            artCanvas.drawFullBleedArtwork(artwork)
            // Progressive blur starting right at the seekbar and accelerating downward.
            val bottomBandPx = (h - barY).roundToInt().coerceAtLeast(1)
            artCanvas.blurDownwardFrom(composed, barY, bottomBandPx)
        }

        // Gentle scrim over the lyrics zone (keeps artwork clearly visible while preserving
        // lyric contrast), ramping darker below the seekbar for the bottom controls strip.
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.argb(128, 10, 11, 16),
                    Color.argb(102, 10, 11, 16),
                    Color.argb(148, 8, 9, 14),
                    Color.argb(214, 8, 9, 14),
                ),
                floatArrayOf(0f, (barY / h).coerceIn(0.15f, 0.72f) * 0.75f, (barY / h).coerceIn(0.20f, 0.85f), 1f),
                Shader.TileMode.CLAMP,
            )
        }
        artCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)

        // Subtle tinted top sheen to tie the widget into the glass system.
        val tintSheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                withAlpha(accent, 0.16f), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        artCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tintSheen)

        // Clip smoothly to rounded corners using an anti-aliased BitmapShader.
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        canvas.drawRoundRect(
            rect,
            cornerRadiusPx,
            cornerRadiusPx,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(composed, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            },
        )
        composed.recycle()

        // 1dp thin specular glass border.
        val inset = 1f
        canvas.drawRoundRect(
            RectF(inset, inset, w - inset, h - inset),
            (cornerRadiusPx - inset).coerceAtLeast(0f),
            (cornerRadiusPx - inset).coerceAtLeast(0f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = withAlpha(Color.WHITE, 0.16f)
            },
        )

        drawCometProgress(canvas, pad, w - pad, barY, 3.2f * d, snapshot.progressFraction, accent)

        // Mini rounded album thumbnail at bottom-left.
        val thumbSize = 36f * d
        val thumbTop = h - pad - thumbSize
        drawRoundedArtwork(canvas, artwork, pad, thumbTop, thumbSize, 8f * d, accent)

        // Audio quality pill pinned cleanly in the top-right corner.
        snapshot.qualityBadge?.takeIf { it.isNotBlank() }?.let { badge ->
            drawQualityPillRightAligned(
                canvas = canvas,
                text = badge,
                right = w - pad,
                top = 11f * d,
                height = 17f * d,
                textSize = 9f * d,
                accentColor = accent,
                highlightLossless = snapshot.isLossless,
            )
        }

        return out
    }

    /**
     * Widget #4: **Listening Bento & Quick Mixes** modular glass grid with real
     * 7-day sparkline and 3 shortcut tiles (`Supermix`, `Liked`, `Library`).
     */
    fun renderBento(
        context: Context,
        snapshot: MediaWidgetSnapshot,
        weekDailyMs: List<Long>,
        widthPx: Int,
        heightPx: Int,
        cornerRadiusPx: Float,
        artwork: Bitmap?,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val d = context.resources.displayMetrics.density
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val accent = Color.rgb(184, 118, 255)
        val coral = Color.rgb(255, 86, 126)

        drawGlassCard(
            canvas = canvas,
            w = w.toFloat(),
            h = h.toFloat(),
            radius = cornerRadiusPx,
            primaryTint = accent,
            secondaryTint = coral,
            borderAlpha = 0.14f,
        )

        val pad = 12f * d
        val gap = 8f * d
        val headerH = 18f * d
        val bottomH = 40f * d
        val gridTop = pad + headerH + 6f * d
        val gridBottom = h - pad - bottomH - gap
        val gridH = (gridBottom - gridTop).coerceAtLeast(44f * d)
        val leftW = (w - pad * 2f - gap) * 0.48f
        val rightLeft = pad + leftW + gap
        val rightW = w - pad - rightLeft

        // Header: tiny coral YouPlay dot + brand label.
        val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 42, 85) }
        val dotR = 6f * d
        val headerCy = pad + headerH / 2f
        canvas.drawCircle(w / 2f - 28f * d, headerCy, dotR, logoPaint)
        val tri = Path().apply {
            val cx = w / 2f - 27.4f * d
            moveTo(cx - 2.2f * d, headerCy - 3f * d)
            lineTo(cx + 3.0f * d, headerCy)
            lineTo(cx - 2.2f * d, headerCy + 3f * d)
            close()
        }
        canvas.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val brandPaint = textPaint(11.5f * d, Color.WHITE, bold = true)
        canvas.drawText("YouPlay", w / 2f - 18f * d, headerCy + 4f * d, brandPaint)

        // Top-left tile: weekly listening stats + 7-bar sparkline.
        val leftRect = RectF(pad, gridTop, pad + leftW, gridBottom)
        drawInnerGlassTile(canvas, leftRect, 14f * d)

        val labelPaint = textPaint(9.5f * d, Color.argb(165, 255, 255, 255), bold = false)
        canvas.drawText("This week", leftRect.left + 10f * d, leftRect.top + 15f * d, labelPaint)

        val totalMs = weekDailyMs.sum()
        val statText = if (totalMs > 0L) formatDurationSummary(totalMs) else "No plays yet"
        val statPaint = textPaint(12f * d, Color.WHITE, bold = true)
        canvas.drawText(statText, leftRect.left + 10f * d, leftRect.top + 31f * d, statPaint)

        // 7-bar sparkline drawn strictly inside bottom half of the tile.
        val bars = if (weekDailyMs.size == 7) weekDailyMs else List(7) { 0L }
        val maxBar = (bars.maxOrNull() ?: 0L).coerceAtLeast(1L)
        val sparkLeft = leftRect.left + 10f * d
        val sparkRight = leftRect.right - 10f * d
        val sparkTop = leftRect.top + 40f * d
        val sparkBottom = leftRect.bottom - 10f * d
        val sparkH = (sparkBottom - sparkTop).coerceAtLeast(14f * d)
        val slotW = (sparkRight - sparkLeft) / 7f
        val barW = (slotW * 0.44f).coerceAtLeast(4f * d)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 255, 255, 255) }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, sparkTop, 0f, sparkBottom,
                Color.rgb(190, 130, 255), Color.rgb(255, 118, 152),
                Shader.TileMode.CLAMP,
            )
        }
        bars.forEachIndexed { idx, ms ->
            val cx = sparkLeft + slotW * idx + slotW / 2f
            val r = barW / 2f
            canvas.drawRoundRect(RectF(cx - r, sparkTop, cx + r, sparkBottom), r, r, trackPaint)
            val frac = if (totalMs <= 0L) 0.14f else (ms.toFloat() / maxBar.toFloat()).coerceIn(0.12f, 1f)
            val top = sparkBottom - sparkH * frac
            canvas.drawRoundRect(RectF(cx - r, top, cx + r, sparkBottom), r, r, fillPaint)
        }

        // Top-right tile: Quick Mixes (3 colorful tiles: Supermix / Liked / Library).
        val rightRect = RectF(rightLeft, gridTop, rightLeft + rightW, gridBottom)
        drawInnerGlassTile(canvas, rightRect, 14f * d)
        canvas.drawText("Quick Mixes", rightRect.left + 10f * d, rightRect.top + 15f * d, labelPaint)

        val tileGap = 6f * d
        val tilesLeft = rightRect.left + 9f * d
        val tilesRight = rightRect.right - 9f * d
        val tileTop = rightRect.top + 22f * d
        val tileLabelH = 13f * d
        val tileW = (tilesRight - tilesLeft - tileGap * 2f) / 3f
        val tileH = (rightRect.bottom - tileTop - tileLabelH - 6f * d).coerceIn(22f * d, gridH * 0.60f)
        val tileSize = min(tileW, tileH)
        val tileRowW = tileSize * 3f + tileGap * 2f
        val rowStart = rightRect.centerX() - tileRowW / 2f
        val miniPaint = textPaint(8.5f * d, Color.argb(215, 255, 255, 255), bold = false).apply {
            textAlign = Paint.Align.CENTER
        }
        val mixes = listOf(
            Triple("Supermix", Color.rgb(122, 92, 255), Color.rgb(255, 112, 166)),
            Triple("Liked", Color.rgb(255, 64, 112), Color.rgb(132, 92, 255)),
            Triple("Library", Color.rgb(48, 178, 255), Color.rgb(168, 86, 255)),
        )
        mixes.forEachIndexed { idx, (name, c1, c2) ->
            val x = rowStart + idx * (tileSize + tileGap)
            val rect = RectF(x, tileTop, x + tileSize, tileTop + tileSize)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, c1, c2, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(rect, 9f * d, 9f * d, p)
            drawMixGlyph(canvas, idx, rect.centerX(), rect.centerY(), tileSize * 0.25f)
            canvas.drawText(name, rect.centerX(), rect.bottom + 10.5f * d, miniPaint)
        }

        // Bottom pill: mini album art + Resume bar shell (text & play button overlaid in RemoteViews).
        val bottomRect = RectF(pad, h - pad - bottomH, w - pad, h - pad)
        drawInnerGlassTile(canvas, bottomRect, bottomH / 2f)
        val thumbSize = bottomH - 12f * d
        drawRoundedArtwork(
            canvas,
            artwork,
            bottomRect.left + 8f * d,
            bottomRect.centerY() - thumbSize / 2f,
            thumbSize,
            7f * d,
            accent,
        )

        return out
    }

    private fun drawMixGlyph(canvas: Canvas, index: Int, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            style = Paint.Style.FILL
        }
        when (index) {
            0 -> {
                // Sparkle/wave glyph for Supermix
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(235, 255, 255, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = r * 0.34f
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(cx - r, cy + r * 0.2f, cx - r, cy - r * 0.2f, stroke)
                canvas.drawLine(cx, cy + r * 0.85f, cx, cy - r * 0.85f, stroke)
                canvas.drawLine(cx + r, cy + r * 0.45f, cx + r, cy - r * 0.45f, stroke)
            }
            1 -> {
                // Heart glyph for Liked
                val path = Path().apply {
                    moveTo(cx, cy + r * 0.85f)
                    cubicTo(cx - r * 1.15f, cy + r * 0.1f, cx - r * 1.0f, cy - r * 0.95f, cx, cy - r * 0.28f)
                    cubicTo(cx + r * 1.0f, cy - r * 0.95f, cx + r * 1.15f, cy + r * 0.1f, cx, cy + r * 0.85f)
                    close()
                }
                canvas.drawPath(path, p)
            }
            else -> {
                // Stacked shelves glyph for Library
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(235, 255, 255, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = r * 0.28f
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(cx - r * 0.72f, cy - r * 0.75f, cx - r * 0.72f, cy + r * 0.75f, stroke)
                canvas.drawLine(cx - r * 0.14f, cy - r * 0.75f, cx - r * 0.14f, cy + r * 0.75f, stroke)
                canvas.drawLine(cx + r * 0.36f, cy - r * 0.65f, cx + r * 0.85f, cy + r * 0.72f, stroke)
            }
        }
    }

    private fun drawGlassCard(
        canvas: Canvas,
        w: Float,
        h: Float,
        radius: Float,
        primaryTint: Int,
        secondaryTint: Int,
        borderAlpha: Float,
    ) {
        val rect = RectF(0f, 0f, w, h)
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)

        // Translucent dark obsidian glass so launchers with native widget blur
        // (e.g. One UI 7+ via @android:id/background) frost the wallpaper behind it.
        canvas.drawColor(Color.argb(138, 18, 20, 26))

        // Primary adaptive tint glow (left/top)
        val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.24f, h * 0.28f, max(w, h) * 0.78f,
                withAlpha(primaryTint, 0.34f), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, p1)

        // Secondary ambient balance glow (right/bottom)
        val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.78f, h * 0.72f, max(w, h) * 0.70f,
                withAlpha(secondaryTint, 0.22f), Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, p2)

        // Subtle frosted top sheen
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h,
                Color.argb(26, 255, 255, 255), Color.argb(6, 255, 255, 255),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, sheen)
        canvas.restore()

        // 1dp thin specular glass border
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(Color.WHITE, borderAlpha)
        }
        val inset = 1f
        canvas.drawRoundRect(RectF(inset, inset, w - inset, h - inset), radius - inset, radius - inset, border)
    }

    private fun drawInnerGlassTile(canvas: Canvas, rect: RectF, radius: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                Color.argb(26, 255, 255, 255), Color.argb(13, 255, 255, 255),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, radius, radius, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = Color.argb(30, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    private fun drawVinylDisc(canvas: Canvas, cx: Float, cy: Float, radius: Float, labelColor: Int) {
        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(Color.rgb(24, 24, 28), Color.rgb(12, 12, 15), Color.rgb(34, 34, 40)),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, radius, discPaint)

        // Subtle vinyl micro-grooves
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(28, 255, 255, 255)
        }
        for (f in floatArrayOf(0.56f, 0.68f, 0.80f, 0.91f)) {
            canvas.drawCircle(cx, cy, radius * f, groove)
        }

        // Diagonal glossy vinyl light sweep
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - radius, cy - radius, cx + radius, cy + radius,
                intArrayOf(Color.TRANSPARENT, Color.argb(38, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0.28f, 0.50f, 0.72f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, radius, shine)

        // Center label + spindle hole
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(labelColor, 0.92f) }
        canvas.drawCircle(cx, cy, radius * 0.34f, labelPaint)
        canvas.drawCircle(cx, cy, radius * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 17, 22) })
    }

    private fun drawRoundedArtwork(
        canvas: Canvas,
        artwork: Bitmap?,
        left: Float,
        top: Float,
        size: Float,
        radius: Float,
        fallbackColor: Int,
    ) {
        val rect = RectF(left, top, left + size, top + size)
        if (artwork != null && !artwork.isRecycled) {
            val shader = BitmapShader(artwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            val scale = max(size / artwork.width, size / artwork.height)
            val dx = (size - artwork.width * scale) / 2f + left
            val dy = (size - artwork.height * scale) / 2f + top
            matrix.setScale(scale, scale)
            matrix.postTranslate(dx, dy)
            shader.setLocalMatrix(matrix)
            canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    withAlpha(fallbackColor, 0.70f), Color.rgb(34, 36, 46),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(rect, radius, radius, p)
        }
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.argb(45, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, radius, radius, rim)
    }

    /** Signature Comet glowing capsule progress bar (matching player seekbar). */
    private fun drawCometProgress(
        canvas: Canvas,
        left: Float,
        right: Float,
        centerY: Float,
        trackH: Float,
        fraction: Float,
        accentColor: Int,
    ) {
        val half = trackH / 2f
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(58, 255, 255, 255) }
        canvas.drawRoundRect(RectF(left, centerY - half, right, centerY + half), half, half, trackPaint)

        val p = fraction.coerceIn(0f, 1f)
        val fillRight = left + (right - left) * p
        if (fillRight - left <= 2f) return

        // Conical soft atmospheric glow behind the tip.
        val tailLen = min(fillRight - left, (right - left) * 0.42f)
        val tailStart = fillRight - tailLen
        val spread = trackH * 3.4f
        val cone = Path().apply {
            moveTo(fillRight, centerY - half)
            lineTo(fillRight, centerY + half)
            lineTo(tailStart, centerY + spread)
            lineTo(tailStart, centerY - spread)
            close()
        }
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                fillRight, centerY, tailStart, centerY,
                intArrayOf(withAlpha(accentColor, 0.55f), withAlpha(accentColor, 0.16f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(cone, glowPaint)

        // Bright white radial bloom right on the leading tip.
        val tipR = trackH * 2.6f
        val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                fillRight, centerY, tipR,
                intArrayOf(Color.argb(190, 255, 255, 255), withAlpha(accentColor, 0.30f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(fillRight, centerY, tipR, tipPaint)

        // Filled capsule fading from album accent to crisp white tip.
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                left, centerY, fillRight, centerY,
                withAlpha(accentColor, 0.92f), Color.WHITE,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(left, centerY - half, fillRight, centerY + half), half, half, barPaint)
    }

    private fun drawQualityPillRightAligned(
        canvas: Canvas,
        text: String,
        right: Float,
        top: Float,
        height: Float,
        textSize: Float,
        accentColor: Int,
        highlightLossless: Boolean,
    ) {
        val paint = textPaint(textSize, if (highlightLossless) Color.WHITE else Color.argb(220, 255, 255, 255), bold = true)
        val padH = height * 0.46f
        val textW = paint.measureText(text)
        val pillW = textW + padH * 2f
        val rect = RectF(right - pillW, top, right, top + height)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (highlightLossless) withAlpha(accentColor, 0.30f) else Color.argb(38, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, height / 2f, height / 2f, bg)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = if (highlightLossless) withAlpha(accentColor, 0.65f) else Color.argb(60, 255, 255, 255)
        }
        canvas.drawRoundRect(rect, height / 2f, height / 2f, stroke)
        val fm = paint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, rect.left + padH, baseline, paint)
    }

    private fun textPaint(sizePx: Float, color: Int, bold: Boolean): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = sizePx
        this.color = color
        this.typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }

    private fun shiftHue(color: Int, delta: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + delta + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    private fun withAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
