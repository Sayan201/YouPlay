/*
 * The glass rendering itself is Kyant0/backdrop (Apache-2.0), vendored at
 * [com.music.bitchord.ui.components.backdrop] — see that package for the
 * upstream attribution. This file is the integration glue, adapted from
 * EchoMusicApp/Echo-Music's GlassEffectConfig/Modifier.liquidGlass
 * (GPL-3.0), cut down from Echo's full per-component/vibrancy-slider config
 * to the single on/off switch BitChord exposes in Settings. It is used by the
 * floating nav bar and, while enabled, the app-wide floating top controls.
 */
package com.music.bitchord.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.util.lerp
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DockStyle
import androidx.compose.material3.surfaceColorAtElevation
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.colorControls
import com.music.bitchord.ui.components.backdrop.effects.lens
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.highlight.HighlightElement
import com.music.bitchord.ui.components.backdrop.highlight.HighlightStyle
import com.music.bitchord.ui.components.backdrop.internal.ShapeProvider
import com.music.bitchord.ui.components.backdrop.shadow.Shadow
import com.music.bitchord.ui.components.glass.LocalGlassLight
import com.music.bitchord.ui.components.glass.specularRim
import com.music.bitchord.ui.components.glass.touchGlow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The backdrop content (app UI) that a liquid glass surface samples from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** True while app-level motion is active so glass surfaces hold their last capture. */
val LocalAppBackdropFrozen = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Shared app [HazeState] so Adaptive dock surfaces can blur live content behind them. */
val LocalAppHazeState = staticCompositionLocalOf<HazeState?> { null }

/**
 * Recorded backdrop of the open player screen underneath modal overlays
 * (Audio options, Audio Pipeline, Cast, Video quality, Lyrics style).
 */
val LocalPlayerOverlayBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Non-recursive background-only backdrop (artwork/mesh/blur) behind always-visible
 * player controls so Premium Glass buttons can run real AGSL refraction without
 * sampling themselves.
 */
val LocalPlayerControlBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Where a [liquidGlass] surface composed under it also records the glass it
 * draws — the sampled, blurred and tinted backdrop, without its rim or shadow —
 * so a lens above it can refract that surface rather than the page behind it.
 * The tab bar's travelling selection pill is the one reader; see
 * [com.music.bitchord.ui.components.floatingtabbar.GlassSelectionPill].
 */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/**
 * The backdrop blur pipeline requires [android.graphics.RenderEffect] on a
 * [android.graphics.RenderNode], available from Android 12 (API 31).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/** Apple-matched defaults (Echo + ozyern/exhale liquid glass polish). */
private const val VIBRANCY = 1.15f
private const val BLUR_RADIUS_DP = 8f
private const val LENS_HEIGHT = 0.5f
private const val LENS_AMOUNT = 0.58f
private const val LENS_MAX_DP = 48f
private const val SURFACE_OPACITY = 0.4f

/**
 * Resolution fraction the glass surface records and processes its backdrop at.
 *
 * A third, which is what Echo's `glassResolutionScale` comes to at this blur
 * radius. It was briefly raised to a half while the sharp-text bug was being
 * chased — wrongly, as it turned out: the cause was a transparent backdrop, not
 * the resample (see MainActivity's `paintBackdrop`). A third is nine times fewer
 * pixels than full resolution through the colour matrix, the blur and the lens
 * shader, on as many as six surfaces at once in the middle of a fold, and the
 * blur is what hides the upscale.
 */
private const val GLASS_RESOLUTION_SCALE = 0.33f

/**
 * The hairline along a bar's edge, and what stands in for the glass rim
 * wherever the glass itself is not drawn.
 *
 * A surface filled with the theme's own `surface` colour has no edge of its own
 * against a dark page — it is the same near-black the page is. The glass gets
 * its edge from [Highlight], and this is that edge for everything that does not.
 */
internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR = Color.White.copy(alpha = 0.10f)

/**
 * Icon and label colour for content sitting on a glass surface.
 *
 * Glass shows whatever is behind it rather than the theme's surface colour, so
 * the usual onSurface greys have nothing dependable to sit against. Pure black
 * or white off the theme's luminance is the only tint that holds against
 * arbitrary artwork, and it is what Echo's own glass nav bar uses.
 */
@Composable
fun glassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White

/**
 * Resolves the selected-tab pill highlight color for the integrated navigation dock:
 * - Liquid Glass active (`DockStyle.LIQUID`): bright translucent white frost (`White 0.22f` dark / `0.62f` light).
 * - Adaptive dock (`DockStyle.ADAPTIVE` or non-liquid fallback): dark translucent pill (`Black 0.42f` dark / `0.12f` light)
 *   keeping selected tab glyphs crisp white on dark surfaces and black on light surfaces.
 */
internal fun resolveDockIndicatorColor(
    dockStyle: DockStyle,
    liquidGlassEnabled: Boolean,
    isLightSurface: Boolean,
): Color {
    val useWhiteLiquidHighlight = dockStyle == DockStyle.LIQUID ||
        (dockStyle != DockStyle.ADAPTIVE && liquidGlassEnabled)
    return if (useWhiteLiquidHighlight) {
        if (isLightSurface) {
            Color.White.copy(alpha = 0.62f)
        } else {
            Color.White.copy(alpha = 0.22f)
        }
    } else {
        if (isLightSurface) {
            Color.Black.copy(alpha = 0.12f)
        } else {
            Color.Black.copy(alpha = 0.42f)
        }
    }
}

/**
 * Selected-tab indicator colour for the floating dock surface: dark translucent
 * in Adaptive mode, and bright translucent white frost in Liquid Glass mode.
 */
@Composable
fun glassIndicatorColor(): Color {
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val liquidGlassEnabled by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    return resolveDockIndicatorColor(
        dockStyle = dockStyle,
        liquidGlassEnabled = liquidGlassEnabled || (dockStyle != DockStyle.ADAPTIVE && LocalLiquidGlassEnabled.current),
        isLightSurface = isLightSurface,
    )
}

/**
 * A lightweight visual match for liquid glass over a stable background.
 *
 * This keeps the same translucent tint, directional highlight and hairline as
 * [liquidGlass], but intentionally performs no backdrop capture, blur, lens
 * refraction or shadow rendering. When Liquid Glass is disabled or unsupported,
 * [fallbackColor] preserves the control's existing filled appearance.
 */
@Composable
fun Modifier.lightweightLiquidGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
): Modifier {
    val useGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    val intensity by AppSettings.liquidGlassIntensity.collectAsStateWithLifecycle()
    val glassTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val shapeProvider = ShapeProvider { shape }
    val alpha = (SURFACE_OPACITY * (0.6f + 0.5f * intensity)).coerceIn(0.15f, 0.85f)

    return clip(shape)
        .background(
            color = if (useGlass) glassTint.copy(alpha = alpha) else fallbackColor,
            shape = shape,
        )
        .then(
            if (useGlass) {
                HighlightElement(
                    shapeProvider = shapeProvider,
                    highlight = { Highlight.Default },
                )
            } else {
                Modifier
            },
        )
        .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
}

/**
 * Renders this composable as a liquid glass surface sampling [LocalAppBackdrop]:
 * vibrancy, blur and lens refraction, then a theme-adaptive surface tint (light
 * glass on light theme, dark on dark). Returns the receiver unchanged on devices
 * without RenderEffect support — callers should still gate on [isGlassSupported]
 * to fall back to the regular Haze treatment there.
 *
 * Under "reduce dynamic blur" the surface is filled solid instead, which is what
 * that setting promises everywhere else in the app. It is checked here rather
 * than at each call site so there is one answer to it: [MainActivity] also stops
 * recording the backdrop layer when it is on, and a surface that still tried to
 * sample would be sampling a layer nothing is drawing into.
 *
 * [shape] is restricted to [CornerBasedShape] because the backdrop's lens effect
 * throws for any other shape type.
 */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    backdrop: Backdrop? = null,
    frozen: () -> Boolean = LocalAppBackdropFrozen.current,
    freezeGeometry: () -> Boolean = { false },
    surfaceTintOverride: Color? = null,
    surfaceOpacityOverride: Float? = null,
    castsShadow: Boolean = true,
    interactive: Boolean = false,
    surfaceBounds: () -> Rect? = { null },
): Modifier {
    val isSupported = isGlassSupported()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val adaptiveBlurIntensity by AppSettings.adaptiveDockBlurIntensity.collectAsStateWithLifecycle()
    val liquidGlassActive = AppSettings.liquidGlass.collectAsStateWithLifecycle().value
    val hazeState = LocalAppHazeState.current
    val glassLightAngle = LocalGlassLight.current
    val touchGlowModifier = if (interactive) {
        Modifier.touchGlow(shape = shape, reach = 1.4f, sheenAlpha = 0.06f, spotAlpha = 0.14f, releasePulse = true)
    } else {
        Modifier
    }

    // Adaptive Dock mode: apply real backdrop-sampling Haze blur when dynamic blur is enabled,
    // scaled by the user's Adaptive dock blur intensity slider in Appearance settings.
    if (backdrop == null && dockStyle == DockStyle.ADAPTIVE && !reduceDynamicBlur && hazeState != null && adaptiveBlurIntensity > 0.01f) {
        val surfaceColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
        val clamped = adaptiveBlurIntensity.coerceIn(0f, 1f)
        val blurRadius = lerp(6f, 32f, clamped).dp
        val tintAlpha = lerp(0.76f, 0.34f, clamped)
        val adaptiveStyle = HazeBlurStyle {
            backgroundColor(surfaceColor)
            colorEffects(listOf(HazeColorEffect.tint(surfaceColor.copy(alpha = tintAlpha))))
            blurRadius(blurRadius)
            noiseFactor(0.05f)
            fallbackColorEffect(HazeColorEffect.tint(surfaceColor))
        }
        return this
            .clip(shape)
            .optimizedHazeEffect(state = hazeState, style = adaptiveStyle)
            .background(
                Brush.verticalGradient(
                    listOf(
                        surfaceColor.copy(alpha = lerp(0.32f, 0.14f, clamped)),
                        surfaceColor.copy(alpha = lerp(0.22f, 0.08f, clamped)),
                    ),
                ),
                shape,
            )
            .specularRim(shape = shape, strength = 0.38f, width = 0.75.dp)
            .border(
                width = 0.6.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color.White.copy(alpha = 0.06f),
                    ),
                ),
                shape = shape,
            )
            .then(touchGlowModifier)
    }

    // If device doesn't support AGSL lens or user selected Adaptive/Normal Dock (with blur reduced/off),
    // provide a clean translucent surface with elevation and subtle glass rim.
    if (!isSupported || reduceDynamicBlur || (!liquidGlassActive && dockStyle != DockStyle.LIQUID)) {
        val surfaceColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
        return this
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        surfaceColor.copy(alpha = 0.90f),
                        surfaceColor.copy(alpha = 0.84f),
                    ),
                ),
                shape,
            )
            .specularRim(shape = shape, strength = 0.28f, width = 0.7.dp)
            .border(
                width = 0.6.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.06f),
                    ),
                ),
                shape = shape,
            )
            .then(touchGlowModifier)
    }
    val activeBackdrop = backdrop ?: LocalAppBackdrop.current
    val exportedBackdrop = LocalGlassExport.current
    val density = LocalDensity.current
    val intensity by AppSettings.liquidGlassIntensity.collectAsStateWithLifecycle()
    val premiumGlass by AppSettings.premiumGlass.collectAsStateWithLifecycle()
    val isPremium = premiumGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val blurPx = if (isPremium) {
        with(density) { (BLUR_RADIUS_DP * (0.28f + 0.65f * intensity)).dp.toPx() } * GLASS_RESOLUTION_SCALE
    } else {
        with(density) { (BLUR_RADIUS_DP * (0.4f + 0.8f * intensity)).dp.toPx() } * GLASS_RESOLUTION_SCALE
    }
    val lensHeightPx = if (isPremium) {
        with(density) { lerp(11f, 20f, intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
    } else {
        with(density) { (LENS_HEIGHT * LENS_MAX_DP * intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
    }
    val lensAmountPx = if (isPremium) {
        with(density) { lerp(22f, 36f, intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
    } else {
        with(density) { (LENS_AMOUNT * LENS_MAX_DP * intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
    }
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val surfaceTintColor = surfaceTintOverride ?: if (isLightSurface) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val surfaceOpacity = surfaceOpacityOverride ?: if (isPremium) 0.16f else SURFACE_OPACITY
    val glossTopAlpha = if (isPremium) {
        if (isLightSurface) 0.22f else 0.14f
    } else {
        if (isLightSurface) 0.16f else 0.09f
    }
    val saturation = if (isPremium) 1.55f else 1f + 0.5f * VIBRANCY
    val dispersionAmount = if (isPremium) 1.65f else 1f

    return drawBackdrop(
        backdrop = activeBackdrop,
        shape = { shape },
        effects = {
            colorControls(saturation = saturation)
            blur(blurPx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(
                    refractionHeight = lensHeightPx,
                    refractionAmount = lensAmountPx,
                    depthEffect = true,
                    chromaticAberration = true,
                    chromaticAberrationAmount = dispersionAmount,
                )
            }
        },
        highlight = {
            Highlight(style = HighlightStyle.Default(angle = glassLightAngle()))
        },
        shadow = { if (castsShadow) Shadow.Default else null },
        onDrawSurface = {
            val bounds = surfaceBounds()
            val boundsValid = bounds != null && bounds.width > 1f && bounds.height > 1f
            val surfaceTopLeft = if (boundsValid) bounds!!.topLeft else Offset.Zero
            val surfaceSize = if (boundsValid) bounds!!.size else size
            drawRect(
                color = surfaceTintColor.copy(alpha = surfaceOpacity),
                topLeft = surfaceTopLeft,
                size = surfaceSize,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = glossTopAlpha),
                    0.45f to Color.Transparent,
                ),
                topLeft = surfaceTopLeft,
                size = surfaceSize,
            )
        },
        exportedBackdrop = exportedBackdrop,
        backdropScale = GLASS_RESOLUTION_SCALE,
        frozen = {
            GlassMotion.sheet.frozen() ||
                GlassMotion.nav.frozen() ||
                GlassMotion.scroll.frozen() ||
                frozen()
        },
        freezeGeometry = freezeGeometry,
    ).then(touchGlowModifier)
}

/**
 * Shared dark Liquid Glass surface modifier for white-on-dark player modals
 * (Audio options, Audio Pipeline, Cast, Video quality, Lyrics style).
 * Returns `null` when Liquid Glass is disabled, unsupported, or Reduce Dynamic Blur is active
 * so callers fall back seamlessly to Haze / opaque artwork-tinted surfaces.
 */
@Composable
internal fun rememberPlayerLiquidGlassSurfaceModifier(
    shape: CornerBasedShape,
    accentColor: Color?,
    freezeGeometry: () -> Boolean = { false },
    castsShadow: Boolean = false,
): Modifier? {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val liquidGlassActive by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val enabled = (liquidGlassActive || dockStyle == DockStyle.LIQUID || LocalLiquidGlassEnabled.current) &&
        isGlassSupported() &&
        !reduceDynamicBlur
    if (!enabled) return null

    val effectiveAccent = accentColor ?: Color(0xFF4F5D8A)
    val tintedDarkBase = remember(effectiveAccent) {
        lerpColor(Color(0xFF13141B), effectiveAccent, 0.18f)
    }
    val washGradient = remember(effectiveAccent, tintedDarkBase) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.13f),
                effectiveAccent.copy(alpha = 0.09f),
                tintedDarkBase.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.04f),
            ),
        )
    }
    val rimBrush = remember(effectiveAccent) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.44f),
                effectiveAccent.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.14f),
            ),
        )
    }
    val activeBackdrop = LocalPlayerOverlayBackdrop.current ?: LocalAppBackdrop.current

    return Modifier
        .clip(shape)
        .liquidGlass(
            shape = shape,
            backdrop = activeBackdrop,
            freezeGeometry = freezeGeometry,
            surfaceTintOverride = tintedDarkBase,
            surfaceOpacityOverride = 0.36f,
            castsShadow = castsShadow,
        )
        .background(washGradient, shape)
        .border(1.0.dp, rimBrush, shape)
}

/**
 * Borderless full-overlay counterpart to [rememberPlayerLiquidGlassSurfaceModifier]
 * used under `liquidDropsMask` during open/close morphs so the jelly blob already
 * carries the exact Premium Liquid Glass blur, saturation, tint, and gloss from frame 1.
 */
@Composable
internal fun rememberPlayerLiquidGlassMorphModifier(
    accentColor: Color?,
    freezeGeometry: () -> Boolean = { false },
    panelBounds: () -> Rect? = { null },
): Modifier? {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val liquidGlassActive by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val enabled = (liquidGlassActive || dockStyle == DockStyle.LIQUID || LocalLiquidGlassEnabled.current) &&
        isGlassSupported() &&
        !reduceDynamicBlur
    if (!enabled) return null

    val effectiveAccent = accentColor ?: Color(0xFF4F5D8A)
    val tintedDarkBase = remember(effectiveAccent) {
        lerpColor(Color(0xFF13141B), effectiveAccent, 0.18f)
    }
    val washGradient = remember(effectiveAccent, tintedDarkBase) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.13f),
                effectiveAccent.copy(alpha = 0.09f),
                tintedDarkBase.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.04f),
            ),
        )
    }
    val activeBackdrop = LocalPlayerOverlayBackdrop.current ?: LocalAppBackdrop.current

    return Modifier
        .liquidGlass(
            shape = RoundedCornerShape(0.dp),
            backdrop = activeBackdrop,
            freezeGeometry = freezeGeometry,
            surfaceTintOverride = tintedDarkBase,
            surfaceOpacityOverride = 0.36f,
            castsShadow = false,
            surfaceBounds = panelBounds,
        )
        .drawBehind {
            val panel = panelBounds()
            if (panel != null && panel.width > 1f && panel.height > 1f) {
                drawRect(brush = washGradient, topLeft = panel.topLeft, size = panel.size)
            } else {
                drawRect(brush = washGradient)
            }
        }
}

/**
 * True when [rememberPlayerControlLiquidGlassModifier] will sample [LocalPlayerControlBackdrop]
 * directly via AGSL `drawBackdrop` (so callers skip stacking a duplicate Haze blur).
 */
@Composable
internal fun isPlayerControlRefractionActive(): Boolean {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val liquidGlassActive by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val premiumGlass by AppSettings.premiumGlass.collectAsStateWithLifecycle()
    return (liquidGlassActive || dockStyle == DockStyle.LIQUID || LocalLiquidGlassEnabled.current) &&
        premiumGlass &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !reduceDynamicBlur &&
        LocalPlayerControlBackdrop.current != null
}

/**
 * Crystal-clear Liquid Glass surface modifier for always-visible player controls (top bar buttons,
 * quality pill, header action pill, transport droplets, and bottom action pills).
 *
 * When Premium Glass is enabled on Android 13+ and [LocalPlayerControlBackdrop] is provided,
 * runs live AGSL lens refraction, chromatic aberration, vibrancy, and directional specular
 * highlights directly against the player's background layer. Otherwise falls back to the
 * lightweight crystal sheen + highlight rim.
 */
@Composable
internal fun rememberPlayerControlLiquidGlassModifier(
    shape: CornerBasedShape,
    accentColor: Color? = null,
    showBorder: Boolean = true,
): Modifier? {
    val dockStyle by AppSettings.dockStyle.collectAsStateWithLifecycle()
    val liquidGlassActive by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val enabled = (liquidGlassActive || dockStyle == DockStyle.LIQUID || LocalLiquidGlassEnabled.current) &&
        isGlassSupported()
    if (!enabled) return null

    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val premiumGlass by AppSettings.premiumGlass.collectAsStateWithLifecycle()
    val isPremium = premiumGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val intensity by AppSettings.liquidGlassIntensity.collectAsStateWithLifecycle()
    val controlBackdrop = LocalPlayerControlBackdrop.current
    val density = LocalDensity.current
    val glassLightAngle = LocalGlassLight.current

    val filmAlpha = if (isPremium) {
        (0.06f + 0.08f * intensity).coerceIn(0.06f, 0.14f)
    } else {
        (0.05f + 0.08f * intensity).coerceIn(0.05f, 0.14f)
    }
    val glassBodyBrush = remember(accentColor, filmAlpha, isPremium) {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = filmAlpha + if (isPremium) 0.13f else 0.09f),
            0.42f to (accentColor?.copy(alpha = 0.06f) ?: Color.White.copy(alpha = filmAlpha)),
            0.78f to Color.White.copy(alpha = filmAlpha * 0.45f),
            1.00f to Color.Black.copy(alpha = 0.06f),
        )
    }
    val rimBrush = remember(accentColor, isPremium) {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = if (isPremium) 0.62f else 0.48f),
            0.35f to (accentColor?.copy(alpha = if (isPremium) 0.26f else 0.20f) ?: Color.White.copy(alpha = if (isPremium) 0.20f else 0.14f)),
            0.70f to Color.White.copy(alpha = 0.08f),
            1.00f to Color.White.copy(alpha = if (isPremium) 0.34f else 0.26f),
        )
    }

    if (isPremium && !reduceDynamicBlur && controlBackdrop != null) {
        val blurPx = with(density) { (BLUR_RADIUS_DP * (0.28f + 0.65f * intensity)).dp.toPx() } * GLASS_RESOLUTION_SCALE
        val lensHeightPx = with(density) { lerp(8f, 15f, intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
        val lensAmountPx = with(density) { lerp(16f, 28f, intensity).dp.toPx() } * GLASS_RESOLUTION_SCALE
        return Modifier
            .clip(shape)
            .drawBackdrop(
                backdrop = controlBackdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1.55f)
                    blur(blurPx)
                    lens(
                        refractionHeight = lensHeightPx,
                        refractionAmount = lensAmountPx,
                        depthEffect = true,
                        chromaticAberration = true,
                        chromaticAberrationAmount = 1.65f,
                    )
                },
                highlight = {
                    Highlight(style = HighlightStyle.Default(angle = glassLightAngle()))
                },
                shadow = { null },
                onDrawSurface = {
                    drawRect(brush = glassBodyBrush, size = size)
                },
                backdropScale = GLASS_RESOLUTION_SCALE,
                frozen = {
                    GlassMotion.sheet.frozen() || GlassMotion.nav.frozen()
                },
            )
            .then(
                if (showBorder) {
                    Modifier.border(0.85.dp, rimBrush, shape)
                } else {
                    Modifier
                },
            )
    }

    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    val baseHighlight = remember(showBorder, isPremium) {
        val base = Highlight(
            style = HighlightStyle.Default(
                color = Color.White.copy(alpha = if (isPremium) 0.72f else 0.58f),
                blendMode = BlendMode.SrcOver,
            ),
        )
        if (showBorder) base else base.copy(alpha = 0.65f)
    }

    return Modifier
        .clip(shape)
        .background(glassBodyBrush, shape)
        .then(
            HighlightElement(
                shapeProvider = shapeProvider,
                highlight = {
                    if (isPremium) {
                        baseHighlight.copy(
                            style = HighlightStyle.Default(
                                color = Color.White.copy(alpha = 0.72f),
                                blendMode = BlendMode.SrcOver,
                                angle = glassLightAngle(),
                            ),
                        )
                    } else {
                        baseHighlight
                    }
                },
            ),
        )
        .then(
            if (showBorder) {
                Modifier.border(0.85.dp, rimBrush, shape)
            } else {
                Modifier
            },
        )
}
