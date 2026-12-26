package com.music.bitchord.ui.player

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs

internal actual fun uptimeMillis(): Long = SystemClock.uptimeMillis()

// RenderEffect, API 31+; `Modifier.blur` is a no-op below it.
internal actual val renderEffectBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
internal actual fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
internal actual fun appLanguageTag(): String {
    val context = LocalContext.current
    return AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
        ?.takeIf { it.isNotBlank() }
        ?: context.resources.configuration.locales.get(0).toLanguageTag()
}

/**
 * Back goes to [onBack] while [enabled], ahead of the sheet the player is drawn
 * in.
 *
 * The BackHandler can't do that on its own. The player is a ModalBottomSheet,
 * and from API 33 the sheet puts its own dismiss straight onto the window's
 * OnBackInvokedDispatcher at PRIORITY_DEFAULT — which is also where the dialog
 * dispatcher that every BackHandler feeds ends up, and at equal priority the
 * platform picks whichever registered last: the sheet's, every time. So on 33+
 * this outranks it with an overlay-priority callback for as long as [enabled]
 * holds, and only that long — otherwise the sheet keeps its own back handling
 * and its predictive-back shrink. Below 33 there is no window dispatcher to
 * outrank and the BackHandler is already the newest callback on the dialog's.
 *
 * Call order is priority order among these: a later call is the one back
 * reaches first while both are enabled.
 */
@Composable
internal actual fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val view = LocalView.current
        DisposableEffect(view, enabled) {
            val callback = if (enabled) OverlayBack.register(view, onBack) else null
            onDispose { OverlayBack.unregister(view, callback) }
        }
    }
}

/**
 * A back callback that outranks whatever else the window has registered —
 * here, the sheet the player is drawn in. See the call site in
 * [NowPlayingScreen] for why it takes that.
 *
 * Everything that names an `android.window` type lives in this object so those
 * classes, which don't exist below API 33, are only ever *loaded* on a device
 * that has them: the callback comes back as [Any] rather than as the platform
 * interface for the same reason. Gating the calls on [Build.VERSION.SDK_INT]
 * is very likely enough by itself; this way it can't come down to how eagerly
 * a particular runtime resolves a reference it is never going to use.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object OverlayBack {
    /** The registered callback, to hand back to [unregister]; null if it couldn't be. */
    fun register(view: View, onBack: () -> Unit): Any? {
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return null
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        return callback
    }

    fun unregister(view: View, callback: Any?) {
        if (callback !is OnBackInvokedCallback) return
        view.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(callback)
    }
}

/**
 * A touch drag is the only thing that can move this platform's drawer, and a
 * drag is also how the list inside it scrolls — so a finger that runs out of
 * list has to take the drawer with it. See [PlayerDrawer].
 */
internal actual val drawerFollowsListScroll: Boolean get() = true

internal actual fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
) {
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        translate(top = dy) { block() }
    }
}

internal actual fun bundledLyricsFontFamily(choice: LyricsFontChoice): androidx.compose.ui.text.font.FontFamily =
    LyricsStyleManager.resolveBundledFont(choice) ?: androidx.compose.ui.text.font.FontFamily.Default

internal actual fun createFontFamilyFromFile(path: String): androidx.compose.ui.text.font.FontFamily {
    return try {
        val tf = android.graphics.Typeface.createFromFile(java.io.File(path))
        androidx.compose.ui.text.font.FontFamily(tf)
    } catch (_: Throwable) {
        androidx.compose.ui.text.font.FontFamily.Default
    }
}

@Composable
internal actual fun rememberCustomFontPicker(onFontPicked: (name: String, path: String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val filename = "custom_lyrics_font_${System.currentTimeMillis()}.ttf"
            val destFile = java.io.File(context.filesDir, filename)
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            val displayName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Custom Font"
            onFontPicked(displayName.substringBeforeLast('.'), destFile.absolutePath)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    return {
        launcher.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
    }
}

private class AndroidCometGlowCache {
    val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val tipGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val conePath = Path()
    var lastOuterBlur = -1f
    var lastInnerBlur = -1f
}

actual fun DrawScope.drawCometVolumetricGlow(
    tipX: Float,
    tailStartX: Float,
    centerY: Float,
    halfTrackPx: Float,
    outerSpreadPx: Float,
    glowColor: Color,
    tipColor: Color,
    intensity: Float,
    state: CometGlowState,
) {
    if (tipX <= tailStartX + 0.5f || outerSpreadPx <= 0.5f) return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        drawLayeredCometGlow(
            tipX = tipX,
            tailStartX = tailStartX,
            centerY = centerY,
            halfTrackPx = halfTrackPx,
            outerSpreadPx = outerSpreadPx,
            glowColor = glowColor,
            tipColor = tipColor,
            intensity = intensity,
        )
        return
    }
    val cache = (state.cache as? AndroidCometGlowCache) ?: AndroidCometGlowCache().also { state.cache = it }
    val innerSpreadPx = outerSpreadPx * 0.42f
    val outerBlur = (outerSpreadPx * 0.75f).coerceAtLeast(1f)
    val innerBlur = (innerSpreadPx * 0.85f).coerceAtLeast(1f)
    val boost = intensity.coerceIn(0f, 1.5f)

    if (abs(outerBlur - cache.lastOuterBlur) > 0.25f) {
        cache.outerGlowPaint.maskFilter = BlurMaskFilter(outerBlur, BlurMaskFilter.Blur.NORMAL)
        cache.lastOuterBlur = outerBlur
    }
    if (abs(innerBlur - cache.lastInnerBlur) > 0.25f) {
        cache.innerGlowPaint.maskFilter = BlurMaskFilter(innerBlur, BlurMaskFilter.Blur.NORMAL)
        cache.lastInnerBlur = innerBlur
    }

    drawIntoCanvas { canvas ->
        val nativeCanvas = canvas.nativeCanvas

        // Outer soft cone: narrow at the leading tip, fanning softly backward to tailStartX
        cache.conePath.reset()
        cache.conePath.moveTo(tipX, centerY - halfTrackPx)
        cache.conePath.lineTo(tipX, centerY + halfTrackPx)
        cache.conePath.lineTo(tailStartX, centerY + outerSpreadPx)
        cache.conePath.lineTo(tailStartX, centerY - outerSpreadPx)
        cache.conePath.close()

        cache.outerGlowPaint.shader = LinearGradient(
            tipX, centerY,
            tailStartX, centerY,
            intArrayOf(
                glowColor.copy(alpha = (0.55f * boost).coerceAtMost(0.85f)).toArgb(),
                glowColor.copy(alpha = (0.25f * boost).coerceAtMost(0.50f)).toArgb(),
                glowColor.copy(alpha = 0f).toArgb(),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        nativeCanvas.drawPath(cache.conePath, cache.outerGlowPaint)

        // Inner tight core cone
        cache.conePath.reset()
        cache.conePath.moveTo(tipX, centerY - halfTrackPx * 0.8f)
        cache.conePath.lineTo(tipX, centerY + halfTrackPx * 0.8f)
        cache.conePath.lineTo(tailStartX, centerY + innerSpreadPx)
        cache.conePath.lineTo(tailStartX, centerY - innerSpreadPx)
        cache.conePath.close()

        cache.innerGlowPaint.shader = LinearGradient(
            tipX, centerY,
            tailStartX, centerY,
            intArrayOf(
                tipColor.copy(alpha = (0.75f * boost).coerceAtMost(0.95f)).toArgb(),
                glowColor.copy(alpha = (0.35f * boost).coerceAtMost(0.60f)).toArgb(),
                glowColor.copy(alpha = 0f).toArgb(),
            ),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP,
        )
        nativeCanvas.drawPath(cache.conePath, cache.innerGlowPaint)

        // Bright radial bloom centered on the leading tip
        val tipRadius = (halfTrackPx * 4.8f).coerceAtLeast(1f)
        cache.tipGlowPaint.shader = RadialGradient(
            tipX, centerY,
            tipRadius,
            intArrayOf(
                tipColor.copy(alpha = (0.70f * boost).coerceAtMost(0.92f)).toArgb(),
                glowColor.copy(alpha = (0.25f * boost).coerceAtMost(0.48f)).toArgb(),
                glowColor.copy(alpha = 0f).toArgb(),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        nativeCanvas.drawCircle(tipX, centerY, tipRadius, cache.tipGlowPaint)
    }
}

