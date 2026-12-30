package com.music.bitchord.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeSourceSelection
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeBlurStyleScope
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * Keeps Haze's visual style while running at a reduced sampling quality.
 *
 * Uses [HazePerformanceMode.Fixed] at 0.33 (matching the liquid glass surfaces
 * and [com.music.bitchord.ui.components.TopFadeBlur]) so bars and sheets do not
 * sample at full resolution on every frame of every scroll.
 */
fun Modifier.optimizedHazeEffect(
    state: HazeState,
    style: HazeBlurStyle = HazeBlurStyle,
    selection: HazeSourceSelection = HazeSourceSelection.Behind,
    performanceMode: HazePerformanceMode = DEFAULT_HAZE_PERFORMANCE_MODE,
    block: (HazeBlurStyleScope.() -> Unit)? = null,
): Modifier = hazeBlur(
    input = HazeInput.Sources(state = state, selection = selection),
    style = if (block != null) style.then(block) else style,
    performanceMode = performanceMode,
)

private val DEFAULT_HAZE_PERFORMANCE_MODE = HazePerformanceMode.Fixed(0.33f)

/**
 * The frost of the iOS menu panel: what is behind blurred well past legibility,
 * under [fill] at the alpha the panel's slab takes — so a page or the player
 * shows through as colour, not as a page seen through tinted glass. One style
 * for the menu and the player's drawers and popups alike, so they read as
 * the same material.
 *
 * [fill] alone stands in where the blur can't be drawn.
 */
fun menuFrost(fill: Color, alpha: Float = MENU_FROST_ALPHA): HazeBlurStyle = HazeBlurStyle {
    backgroundColor(fill)
    colorEffects(listOf(HazeColorEffect.tint(fill.copy(alpha = alpha))))
    blurRadius(24.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(fill))
}

/**
 * [menuFrost] blurred live off [state] rather than off a still — for a panel
 * over something that keeps moving under it, the player's full-screen Spotify
 * Canvas. Sampled at a tenth: it is re-blurred on every frame of the video, and
 * under a blur this wide and a slab this opaque, more pixels than that are not
 * there to be seen.
 */
fun Modifier.liveMenuFrost(state: HazeState, fill: Color): Modifier =
    optimizedHazeEffect(
        state = state,
        style = menuFrost(fill),
        performanceMode = HazePerformanceMode.Fixed(LIVE_FROST_PERFORMANCE_FRACTION),
    )

private const val LIVE_FROST_PERFORMANCE_FRACTION = 0.10f

/** How much of the slab covers the frost on the player's drawers and popups. */
const val MENU_FROST_ALPHA = 0.80f

/**
 * Crystal-clear frosted glass [HazeBlurStyle] matching the NexText lower capsule:
 * blurs the backdrop cleanly with a light milky film instead of a dark grey slab.
 */
fun crystalGlassFrost(
    tintColor: Color = Color.White,
    tintAlpha: Float = 0.07f,
    blurRadiusDp: Float = 14f,
): HazeBlurStyle = HazeBlurStyle {
    backgroundColor(Color.Transparent)
    colorEffects(listOf(HazeColorEffect.tint(tintColor.copy(alpha = tintAlpha))))
    blurRadius(blurRadiusDp.dp)
    noiseFactor(0.02f)
    fallbackColorEffect(HazeColorEffect.tint(tintColor.copy(alpha = tintAlpha)))
}

/** The menu panel's charcoal, and the player's — which is dark whatever the theme. */
val MenuFrostDark = Color(0xFF1C1C1E)

