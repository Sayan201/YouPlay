package com.music.bitchord.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.ProgressBarStyle
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.LiquidMorph
import com.music.bitchord.ui.components.elasticMenuTouch
import com.music.bitchord.ui.components.liquidDropsMask
import com.music.bitchord.ui.components.menuFrost
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Shared floating glass / Liquid Glass / tinted-dark modal surface used across [AudioOutputSheet],
 * [VideoQualitySheet], [LyricsStyleSheet], and [AutomixStudioSheet] so every player sheet matches
 * the active surface material cleanly while respecting Reduce Dynamic Blur.
 */
@Composable
internal fun playerModalSurfaceModifier(
    shape: Shape,
    hazeState: HazeState?,
    accentColor: Color?,
    reduceDynamicBlur: Boolean,
    freezeGeometry: () -> Boolean = { false },
): Modifier {
    val liquidGlassModifier = if (!reduceDynamicBlur && hazeState != null && shape is CornerBasedShape) {
        PlayerPlatform.host.playerModalGlassModifier(
            shape = shape,
            accentColor = accentColor,
            freezeGeometry = freezeGeometry,
        )
    } else {
        null
    }
    if (liquidGlassModifier != null) return liquidGlassModifier

    val effectiveAccent = accentColor ?: Color(0xFF4F5D8A)
    val tintedDarkBase = remember(effectiveAccent) {
        lerpColor(Color(0xFF14151B), effectiveAccent, 0.16f)
    }
    val glassGradient = remember(effectiveAccent, tintedDarkBase) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                effectiveAccent.copy(alpha = 0.14f),
                tintedDarkBase.copy(alpha = 0.26f),
                Color.White.copy(alpha = 0.06f),
            ),
        )
    }
    val opaqueTintedGradient = remember(effectiveAccent) {
        Brush.verticalGradient(
            listOf(
                effectiveAccent.copy(alpha = 0.16f),
                Color.Transparent,
            ),
        )
    }
    val rimBrush = remember(reduceDynamicBlur, hazeState, effectiveAccent) {
        val useOpaque = reduceDynamicBlur || hazeState == null
        Brush.verticalGradient(
            listOf(
                if (useOpaque) effectiveAccent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.46f),
                if (useOpaque) Color.White.copy(alpha = 0.08f) else effectiveAccent.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.14f),
            ),
        )
    }

    return if (reduceDynamicBlur || hazeState == null) {
        Modifier
            .clip(shape)
            .background(tintedDarkBase.copy(alpha = 0.95f), shape)
            .background(opaqueTintedGradient, shape)
            .border(0.8.dp, rimBrush, shape)
    } else {
        val frostStyle = remember(tintedDarkBase) { menuFrost(tintedDarkBase, alpha = 0.16f) }
        Modifier
            .clip(shape)
            .optimizedHazeEffect(state = hazeState, style = frostStyle)
            .background(glassGradient, shape)
            .border(1.1.dp, rimBrush, shape)
    }
}
private val AUDIO_SHEET_SHAPE = RoundedCornerShape(30.dp)
private val AUDIO_PILL_SHAPE = RoundedCornerShape(22.dp)
private const val SHEET_DISMISS_FRACTION = 0.25f

@Composable
internal fun AudioOutputSheet(
    hazeState: HazeState,
    accountName: String?,
    onDismiss: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenSources: (() -> Unit)? = null,
    accentColor: Color? = null,
    anchor: Rect? = null,
    modifier: Modifier = Modifier,
) {
    val outputs = rememberAudioOutputs()
    val cast by PlayerPlatform.host.castState.collectAsStateWithLifecycle()
    val smartFadeEnabled by PlayerSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val crossfadeSeconds = PlayerSettings.crossfadeSeconds?.collectAsStateWithLifecycle()?.value
    val autoSwitchHqAudio = PlayerSettings.autoSwitchHqAudio?.collectAsStateWithLifecycle()?.value
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val liquidGlass by PlayerSettings.liquidGlass.collectAsStateWithLifecycle()
    val premiumGlass by PlayerSettings.premiumGlass.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val animationSpeed by PlayerSettings.playerAnimationSpeed.collectAsStateWithLifecycle()
    val useLiquidGlassSurface = liquidGlass && !reduceDynamicBlur
    val usePremiumGlass = useLiquidGlassSurface && premiumGlass

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val sheetCornerPx = with(density) { 30.dp.toPx() }
    val minDropPx = with(density) { 42.dp.toPx() }
    val morph = remember { LiquidMorph() }
    var dismissing by remember { mutableStateOf(false) }

    var overlayOffset by remember { mutableStateOf(Offset.Zero) }
    var overlayWidth by remember { mutableIntStateOf(0) }
    var overlayHeight by remember { mutableIntStateOf(0) }
    var sheetPosInOverlay by remember { mutableStateOf(Offset.Zero) }
    var sheetWidth by remember { mutableIntStateOf(0) }
    var sheetHeight by remember { mutableIntStateOf(0) }

    var dragY by remember { mutableFloatStateOf(0f) }
    var isVolumeInteracting by remember { mutableStateOf(false) }
    val animatedDragYState = animateFloatAsState(
        targetValue = dragY,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "audioSheetDragY",
    )
    val scrollState = rememberScrollState()

    val effectiveAccent = accentColor ?: Color(0xFF4F5D8A)
    val tintedDarkBase = remember(effectiveAccent) {
        lerpColor(Color(0xFF14151B), effectiveAccent, 0.16f)
    }
    val morphFrostStyle = remember(tintedDarkBase) { menuFrost(tintedDarkBase, alpha = 0.22f) }
    val morphRim = remember(reduceDynamicBlur, effectiveAccent, usePremiumGlass) {
        when {
            reduceDynamicBlur -> effectiveAccent.copy(alpha = 0.36f)
            usePremiumGlass -> Color.White.copy(alpha = 0.46f)
            else -> Color.White.copy(alpha = 0.34f)
        }
    }

    val placeMorph: () -> Unit = {
        if (overlayWidth > 0 && overlayHeight > 0 && sheetWidth > 0 && sheetHeight > 0) {
            val panelRect = Rect(
                sheetPosInOverlay.x,
                sheetPosInOverlay.y,
                sheetPosInOverlay.x + sheetWidth,
                sheetPosInOverlay.y + sheetHeight,
            )
            val localAnchor = anchor?.translate(-overlayOffset)
            val buttonRect = if (localAnchor != null) {
                val bw = localAnchor.width.coerceAtLeast(minDropPx)
                val bh = localAnchor.height.coerceAtLeast(minDropPx)
                Rect(
                    localAnchor.center.x - bw / 2f,
                    localAnchor.center.y - bh / 2f,
                    localAnchor.center.x + bw / 2f,
                    localAnchor.center.y + bh / 2f,
                )
            } else {
                val cx = overlayWidth / 2f
                val cy = (overlayHeight - with(density) { 40.dp.toPx() }).coerceAtLeast(minDropPx)
                Rect(cx - minDropPx * 0.9f, cy - minDropPx / 2f, cx + minDropPx * 0.9f, cy + minDropPx / 2f)
            }
            morph.place(
                panel = panelRect,
                button = buttonRect,
                cornerPx = sheetCornerPx,
                anchorY = 1f,
                density = density.density,
            )
        }
    }

    val speed = animationSpeed.coerceIn(0.5f, 2.0f)

    LaunchedEffect(Unit) {
        if (reduceAnimation) {
            morph.snapOpen()
        } else {
            withFrameNanos { }
            withFrameNanos { }
            placeMorph()
            morph.open()
            morph.runFrames(speed)
        }
    }

    val requestDismiss: () -> Unit = {
        if (!dismissing) {
            dismissing = true
            dragY = 0f
            if (reduceAnimation) {
                morph.snapClosed()
                onDismiss()
            } else {
                scope.launch {
                    placeMorph()
                    morph.close()
                    morph.runFrames(speed)
                    onDismiss()
                }
            }
        }
    }

    PlayerBackHandler(enabled = true, onBack = requestDismiss)

    Box(
        modifier = modifier
            .fillMaxSize()
            .containSheetGestures()
            .onGloballyPositioned {
                overlayOffset = it.positionInWindow()
                overlayWidth = it.size.width
                overlayHeight = it.size.height
                placeMorph()
            }
            // Read animated progress only in draw/layer phases so open, close,
            // and drag animations never recompose the sheet body every frame.
            .drawBehind {
                val p = morph.share()
                val dragAlpha = if (sheetHeight > 0) {
                    (1f - animatedDragYState.value / sheetHeight).coerceIn(0f, 1f)
                } else {
                    1f
                }
                drawRect(Color.Black.copy(alpha = 0.44f * p * dragAlpha))
            }
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = requestDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Full-overlay liquid metaball neck (fades cleanly under the real glass sheet).
        if (morph.isMorphing) {
            val morphGlassModifier = if (!reduceDynamicBlur) {
                PlayerPlatform.host.playerModalMorphGlassModifier(
                    accentColor = accentColor,
                    freezeGeometry = { dismissing || dragY > 0f },
                    panelBounds = { morph.drops().panel },
                )
            } else {
                null
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = morph.surfaceAlpha() * (1f - morph.settledBlend())
                        translationY = animatedDragYState.value
                    }
                    .liquidDropsMask(
                        drops = morph::drops,
                        rimColor = morphRim,
                        enabled = true,
                        premium = usePremiumGlass,
                    )
                    .then(
                        when {
                            reduceDynamicBlur -> Modifier.background(tintedDarkBase.copy(alpha = 0.95f))
                            morphGlassModifier != null -> morphGlassModifier
                            else -> Modifier
                                .optimizedHazeEffect(state = hazeState, style = morphFrostStyle)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.20f),
                                            effectiveAccent.copy(alpha = 0.14f),
                                            tintedDarkBase.copy(alpha = 0.28f),
                                        ),
                                    ),
                                )
                        },
                    ),
            )
        }

        val surfaceModifier = playerModalSurfaceModifier(
            shape = AUDIO_SHEET_SHAPE,
            hazeState = hazeState,
            accentColor = accentColor,
            reduceDynamicBlur = reduceDynamicBlur,
            freezeGeometry = { dismissing || dragY > 0f || (morph.isMorphing && morph.settledBlend() < 0.99f) },
        )

        Box(
            modifier = Modifier
                .widthIn(max = DRAWER_MAX_WIDTH)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .heightIn(max = 560.dp)
                .onGloballyPositioned { coords ->
                    sheetPosInOverlay = coords.positionInWindow() - overlayOffset
                    sheetWidth = coords.size.width
                    sheetHeight = coords.size.height
                    placeMorph()
                }
                .onSizeChanged { sheetHeight = it.height }
                .graphicsLayer {
                    val isMorph = morph.isMorphing
                    if (!reduceAnimation && isMorph) {
                        val away = morph.contentOffset()
                        translationX = away.x
                        translationY = away.y + animatedDragYState.value
                        val s = morph.contentScale()
                        scaleX = s
                        scaleY = s
                    } else {
                        translationX = 0f
                        translationY = animatedDragYState.value
                        scaleX = 1f
                        scaleY = 1f
                    }
                }
                .elasticMenuTouch(enabled = !reduceAnimation && !isVolumeInteracting),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = if (morph.isSettledOpen) 1f else morph.settledBlend()
                    }
                    .shadow(
                        elevation = 24.dp,
                        shape = AUDIO_SHEET_SHAPE,
                        ambientColor = Color.Black.copy(alpha = 0.35f),
                        spotColor = Color.Black.copy(alpha = 0.35f),
                    )
                    .then(surfaceModifier),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = morph.share()
                        alpha = if (morph.isSettledOpen) 1f else ((p - 0.14f) / 0.54f).coerceIn(0f, 1f)
                    }
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .pointerInput(sheetHeight) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (sheetHeight > 0 && dragY > sheetHeight * SHEET_DISMISS_FRACTION) {
                                    requestDismiss()
                                } else {
                                    dragY = 0f
                                }
                            },
                            onDragCancel = { dragY = 0f },
                        ) { _, delta ->
                            dragY = (dragY + delta).coerceAtLeast(0f)
                        }
                    }
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Box(
                Modifier
                    .padding(bottom = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f)),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, bottom = 12.dp),
            ) {
                Icon(
                    imageVector = BitChordIcons.Earbuds,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = stringResource(Res.string.audio_output),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                )
            }

            // Volume slider pinned at the very top inside a rounded-rectangle pill container
            VolumeRow(
                routeKey = outputs,
                opaque = reduceDynamicBlur,
                liquidGlass = useLiquidGlassSurface,
                accentColor = accentColor,
                onInteractingChange = { isVolumeInteracting = it },
            )

            Spacer(Modifier.height(10.dp))

            // Keep scrolling on an inner container so scroll ticks never invalidate
            // the outer glass backdrop blur, shadow, or pinned header.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                outputs.forEach { device ->
                    OutputRow(
                        device = device,
                        accountName = accountName,
                        opaque = reduceDynamicBlur,
                        liquidGlass = useLiquidGlassSurface,
                        accentColor = accentColor,
                        onSelect = { PlayerPlatform.host.selectAudioOutput(device.id) },
                    )
                }
                if (cast.supported) {
                    CastRow(
                        cast = cast,
                        opaque = reduceDynamicBlur,
                        liquidGlass = useLiquidGlassSurface,
                        accentColor = accentColor,
                        onClick = onOpenCast,
                    )
                }
                AutomixRow(
                    enabled = smartFadeEnabled,
                    opaque = reduceDynamicBlur,
                    liquidGlass = useLiquidGlassSurface,
                    accentColor = accentColor,
                    onToggle = { PlayerSettings.setSmartFadeEnabled(it) },
                )
                if (smartFadeEnabled) {
                    AutomixPreferences(
                        liquidGlass = useLiquidGlassSurface,
                        opaque = reduceDynamicBlur,
                        accentColor = accentColor,
                    )
                }
                if (crossfadeSeconds != null) {
                    CrossfadeRow(
                        seconds = crossfadeSeconds,
                        opaque = reduceDynamicBlur,
                        liquidGlass = useLiquidGlassSurface,
                        accentColor = accentColor,
                        onChange = { PlayerSettings.setCrossfadeSeconds(it) },
                    )
                    if (crossfadeSeconds > 0) {
                        CrossfadePreferences(
                            seconds = crossfadeSeconds,
                            liquidGlass = useLiquidGlassSurface,
                            opaque = reduceDynamicBlur,
                            accentColor = accentColor,
                            onSelect = { PlayerSettings.setCrossfadeSeconds(it) },
                        )
                    }
                }
                if (autoSwitchHqAudio != null) {
                    AutoSwitchHqRow(
                        enabled = autoSwitchHqAudio,
                        opaque = reduceDynamicBlur,
                        liquidGlass = useLiquidGlassSurface,
                        accentColor = accentColor,
                        onToggle = { PlayerSettings.setAutoSwitchHqAudio(it) },
                    )
                }
                if (onOpenSources != null) {
                    AudioSourcesRow(
                        opaque = reduceDynamicBlur,
                        liquidGlass = useLiquidGlassSurface,
                        accentColor = accentColor,
                        onClick = onOpenSources,
                    )
                }
            }
        }
        }
    }
}

/** Lightweight translucent glass capsule styling shared by all cards inside [AudioOutputSheet]. */
@Composable
private fun Modifier.audioSheetCardSurface(
    shape: Shape,
    highlighted: Boolean,
    liquidGlass: Boolean,
    opaque: Boolean,
    accentColor: Color?,
): Modifier {
    val baseFill by animateColorAsState(
        targetValue = when {
            opaque && highlighted -> Color.White.copy(alpha = 0.14f)
            opaque -> Color.White.copy(alpha = 0.06f)
            highlighted -> Color.White.copy(alpha = if (liquidGlass) 0.14f else 0.16f)
            else -> Color.White.copy(alpha = 0.07f)
        },
        animationSpec = tween(220),
        label = "audioCardBg",
    )
    if (!liquidGlass || opaque) {
        val borderAlpha by animateFloatAsState(
            targetValue = if (highlighted) 0.24f else 0.09f,
            animationSpec = tween(220),
            label = "audioCardBorder",
        )
        return clip(shape)
            .background(baseFill, shape)
            .border(0.75.dp, Color.White.copy(alpha = borderAlpha), shape)
    }

    val sheenBrush = remember(highlighted, accentColor) {
        val accentTint = accentColor?.copy(alpha = if (highlighted) 0.16f else 0.05f) ?: Color.Transparent
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (highlighted) 0.20f else 0.12f),
                accentTint,
                Color.White.copy(alpha = if (highlighted) 0.07f else 0.03f),
            ),
        )
    }
    val specularRim = remember(highlighted, accentColor) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (highlighted) 0.42f else 0.24f),
                accentColor?.copy(alpha = if (highlighted) 0.22f else 0.08f) ?: Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.09f),
            ),
        )
    }
    return clip(shape)
        .background(baseFill, shape)
        .background(sheenBrush, shape)
        .border(0.85.dp, specularRim, shape)
}

/** Shared circular icon well matching [audioSheetCardSurface] depth. */
@Composable
private fun audioSheetIconModifier(
    highlighted: Boolean,
    liquidGlass: Boolean,
): Modifier {
    val fillAlpha = when {
        highlighted -> if (liquidGlass) 0.22f else 0.20f
        else -> 0.10f
    }
    val base = Modifier
        .size(40.dp)
        .clip(CircleShape)
        .background(Color.White.copy(alpha = fillAlpha), CircleShape)
    if (!liquidGlass) return base
    val sheen = remember(highlighted) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (highlighted) 0.24f else 0.14f),
                Color.Transparent,
            ),
        )
    }
    return base
        .background(sheen, CircleShape)
        .border(0.6.dp, Color.White.copy(alpha = if (highlighted) 0.34f else 0.16f), CircleShape)
}

@Composable
private fun AutomixPreferences(
    liquidGlass: Boolean,
    opaque: Boolean,
    accentColor: Color?,
) {
    val settings = PlayerSettings
    val performanceFlow = settings.automixPerformance ?: return
    val tempoFlow = settings.automixTempoMatching ?: return
    val performance by performanceFlow.collectAsStateWithLifecycle()
    val tempoMatching by tempoFlow.collectAsStateWithLifecycle()
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
        Text(
            stringResource(Res.string.automix_analysis_performance),
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(Res.string.automix_analysis_description),
            color = Color.White.copy(alpha = 0.78f),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AutomixPerformanceMode.entries.forEach { mode ->
                val label = when (mode) {
                    AutomixPerformanceMode.EFFICIENT -> Res.string.automix_efficient
                    AutomixPerformanceMode.BALANCED -> Res.string.automix_balanced
                    AutomixPerformanceMode.PERFORMANCE -> Res.string.automix_performance
                }
                AutomixChoicePill(
                    label = stringResource(label),
                    selected = performance == mode,
                    liquidGlass = liquidGlass,
                    opaque = opaque,
                    accentColor = accentColor,
                    onClick = { settings.setAutomixPerformance(mode) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(Res.string.automix_track_speed),
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AutomixChoicePill(
                label = stringResource(Res.string.automix_original_speed),
                selected = !tempoMatching,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
                onClick = { settings.setAutomixTempoMatching(false) },
            )
            AutomixChoicePill(
                label = stringResource(Res.string.automix_tempo_matching),
                selected = tempoMatching,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
                onClick = { settings.setAutomixTempoMatching(true) },
            )
        }
    }
}

@Composable
private fun AutomixChoicePill(
    label: String,
    selected: Boolean,
    liquidGlass: Boolean,
    opaque: Boolean,
    accentColor: Color?,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "automixChoiceScale",
    )
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = CircleShape,
                highlighted = selected,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = if (selected) 1f else 0.78f),
        )
    }
}

/**
 * Opens the receiver picker. Lit like the playing output while the music is on
 * a receiver, with that receiver's name in place of the generic title.
 */
@Composable
private fun CastRow(
    cast: CastUi,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val casting = cast.connectedName != null
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "castRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = casting,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = casting, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (casting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (casting) 1f else 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = cast.connectedName ?: stringResource(Res.string.cast),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (casting) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (casting) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    when {
                        cast.connecting -> Res.string.cast_connecting
                        casting -> Res.string.cast_casting
                        else -> Res.string.cast_row_subtitle
                    },
                ),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.60f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Toggles automatic transitions directly from the player's audio output sheet.
 */
@Composable
private fun AutomixRow(
    enabled: Boolean,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onToggle: (Boolean) -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "automixRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = enabled,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onToggle(!enabled)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = enabled, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.automix_output_label),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (enabled) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(if (enabled) Res.string.automix_output_on else Res.string.automix_output_off),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.60f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IosSwitch(
            checked = enabled,
            onCheckedChange = {
                haptics.play(Haptic.Select)
                onToggle(it)
            },
            darkSurface = true,
            accentOverride = accentColor,
        )
    }
}

/**
 * Toggles fixed-length crossfade alongside Automix directly from Audio options.
 */
@Composable
private fun CrossfadeRow(
    seconds: Int,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onChange: (Int) -> Unit,
) {
    val enabled = seconds > 0
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "crossfadeRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = enabled,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onChange(if (enabled) 0 else DEFAULT_CROSSFADE_SECONDS)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = enabled, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Waves,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.crossfade_row_label),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (enabled) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (enabled) {
                    stringResource(Res.string.crossfade_row_seconds, seconds)
                } else {
                    stringResource(Res.string.crossfade_row_off)
                },
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.60f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IosSwitch(
            checked = enabled,
            onCheckedChange = {
                haptics.play(Haptic.Select)
                onChange(if (it) DEFAULT_CROSSFADE_SECONDS else 0)
            },
            darkSurface = true,
            accentOverride = accentColor,
        )
    }
}

@Composable
private fun CrossfadePreferences(
    seconds: Int,
    liquidGlass: Boolean,
    opaque: Boolean,
    accentColor: Color?,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CROSSFADE_PRESETS.forEach { preset ->
            AutomixChoicePill(
                label = "${preset}s",
                selected = seconds == preset,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
                onClick = { onSelect(preset) },
            )
        }
    }
}

private const val DEFAULT_CROSSFADE_SECONDS = 6
private val CROSSFADE_PRESETS = listOf(3, 6, 9, 12)

/**
 * Toggles whether late cold-start HQ/lossless upgrades switch automatically or wait for a tap.
 */
@Composable
private fun AutoSwitchHqRow(
    enabled: Boolean,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onToggle: (Boolean) -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "autoSwitchHqRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = enabled,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onToggle(!enabled)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = enabled, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.HighQuality,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.auto_switch_hq_label),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (enabled) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(if (enabled) Res.string.auto_switch_hq_on else Res.string.auto_switch_hq_off),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.60f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IosSwitch(
            checked = enabled,
            onCheckedChange = {
                haptics.play(Haptic.Select)
                onToggle(it)
            },
            darkSurface = true,
            accentOverride = accentColor,
        )
    }
}

/**
 * Shortcut row straight to Sources settings (Tidal/Qobuz daily verification & addons),
 * displaying live verification remaining time or "Re-verification needed" once expired.
 */
@Composable
private fun AudioSourcesRow(
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "audioSourcesRowScale",
    )

    val tidalVerified by LosslessProvider.Tidal.session.verified.collectAsStateWithLifecycle()
    val tidalExpired by LosslessProvider.Tidal.session.expired.collectAsStateWithLifecycle()
    val tidalUntil by LosslessProvider.Tidal.session.expiresAtMs.collectAsStateWithLifecycle()
    val qobuzVerified by LosslessProvider.Qobuz.session.verified.collectAsStateWithLifecycle()
    val qobuzExpired by LosslessProvider.Qobuz.session.expired.collectAsStateWithLifecycle()
    val qobuzUntil by LosslessProvider.Qobuz.session.expiresAtMs.collectAsStateWithLifecycle()
    val appleVerified by LosslessProvider.AppleMusic.session.verified.collectAsStateWithLifecycle()
    val appleExpired by LosslessProvider.AppleMusic.session.expired.collectAsStateWithLifecycle()
    val appleUntil by LosslessProvider.AppleMusic.session.expiresAtMs.collectAsStateWithLifecycle()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val hasActiveCountdown = (tidalVerified && tidalUntil != null) ||
        (qobuzVerified && qobuzUntil != null) ||
        (appleVerified && appleUntil != null)
    LaunchedEffect(hasActiveCountdown, tidalUntil, qobuzUntil, appleUntil) {
        if (!hasActiveCountdown) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val tidalNeedsReverify = tidalExpired || (tidalVerified && tidalUntil != null && tidalUntil!! <= nowMs)
    val qobuzNeedsReverify = qobuzExpired || (qobuzVerified && qobuzUntil != null && qobuzUntil!! <= nowMs)
    val appleNeedsReverify = appleExpired || (appleVerified && appleUntil != null && appleUntil!! <= nowMs)
    val anyNeedsReverify = tidalNeedsReverify || qobuzNeedsReverify || appleNeedsReverify

    val defaultSubtitle = stringResource(Res.string.audio_sources_row_subtitle)
    val reverifyLabel = stringResource(Res.string.audio_sources_reverify_needed)
    val statusSubtitle = remember(
        tidalVerified, tidalUntil, tidalNeedsReverify,
        qobuzVerified, qobuzUntil, qobuzNeedsReverify,
        appleVerified, appleUntil, appleNeedsReverify,
        nowMs, defaultSubtitle, reverifyLabel,
    ) {
        val entries = listOf(
            Triple("Tidal", tidalVerified, tidalNeedsReverify) to tidalUntil,
            Triple("Qobuz", qobuzVerified, qobuzNeedsReverify) to qobuzUntil,
            Triple("Apple", appleVerified, appleNeedsReverify) to appleUntil,
        )
        val expiredNames = entries.filter { it.first.third }.map { it.first.first }
        if (expiredNames.isNotEmpty() && entries.none { it.first.second && !it.first.third }) {
            return@remember "${expiredNames.joinToString(" & ")} · $reverifyLabel"
        }
        val parts = entries.mapNotNull { (info, until) ->
            val (name, verified, needsReverify) = info
            when {
                needsReverify -> "$name · $reverifyLabel"
                verified -> until?.let { "$name ${formatRemainingShort(it - nowMs)}" } ?: "$name OK"
                else -> null
            }
        }
        val anyUntil = entries.any { (info, until) -> info.second && !info.third && until != null }
        when {
            parts.isEmpty() -> defaultSubtitle
            parts.size == 1 && !anyNeedsReverify && anyUntil -> "${parts[0]} left"
            else -> parts.joinToString(" · ")
        }
    }
    val warningColor = Color(0xFFFFB74D)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = anyNeedsReverify,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = if (anyNeedsReverify) warningColor else accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = anyNeedsReverify, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Extension,
                contentDescription = null,
                tint = if (anyNeedsReverify) warningColor else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.audio_sources_row_label),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (anyNeedsReverify) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (anyNeedsReverify) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusSubtitle,
                style = MaterialTheme.typography.labelMedium,
                color = if (anyNeedsReverify) warningColor.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = if (anyNeedsReverify) warningColor.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun formatRemainingShort(remainingMs: Long): String {
    val totalMinutes = (remainingMs / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        totalMinutes < 1L -> "<1m"
        hours >= 24L -> {
            val days = hours / 24L
            val remHours = hours % 24L
            if (remHours > 0L) "${days}d ${remHours}h" else "${days}d"
        }
        hours > 0L -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

/**
 * One output. The playing one is lit and says so; the rest are there to be tapped.
 */
@Composable
private fun OutputRow(
    device: AudioOutputDevice,
    accountName: String?,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onSelect: () -> Unit,
) {
    val haptics = rememberHaptics()
    val active = device.isActive
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !active) 0.98f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "outputRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = active,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = !active,
            ) {
                haptics.play(Haptic.Select)
                onSelect()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = audioSheetIconModifier(highlighted = active, liquidGlass = liquidGlass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = iconFor(device.kind),
                contentDescription = null,
                tint = Color.White.copy(alpha = if (active) 1f else 0.78f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = outputLabel(device, accountName),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White.copy(alpha = if (active) 1f else 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (active) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.audio_output_playing),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.62f),
                )
            }
        }
        if (active) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Media volume inside a rounded-rectangle pill container at the top of the sheet.
 */
@Composable
private fun VolumeRow(
    routeKey: Any,
    opaque: Boolean,
    liquidGlass: Boolean,
    accentColor: Color?,
    onInteractingChange: (Boolean) -> Unit,
) {
    val system = PlayerPlatform.host.volume
    val haptics = rememberHaptics()
    val systemLevel by system.level.collectAsStateWithLifecycle()
    var level by remember(system) { mutableFloatStateOf(systemLevel) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val active = pressed || dragging

    LaunchedEffect(active) {
        onInteractingChange(active)
    }
    DisposableEffect(Unit) {
        onDispose { onInteractingChange(false) }
    }

    LaunchedEffect(systemLevel) {
        if (!dragging) level = systemLevel
    }
    LaunchedEffect(dragging) {
        if (!dragging) {
            system.refresh()
            delay(120L)
            level = system.level.value
        }
    }

    LaunchedEffect(routeKey) {
        repeat(VOLUME_REREADS) {
            if (!dragging) system.refresh()
            delay(VOLUME_REREAD_GAP_MS)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .relativeSlider(
                label = stringResource(Res.string.player_volume),
                value = level,
                steps = 99,
                onPressChange = { isDown ->
                    if (isDown && !pressed) haptics.play(Haptic.Select)
                    pressed = isDown
                },
                onValueChange = {
                    val boundary = (it == 0f || it == 1f) && level != it
                    dragging = true
                    level = it
                    system.set(it)
                    if (boundary) haptics.play(Haptic.Tick)
                },
                onFinished = { dragging = false },
            )
            .audioSheetCardSurface(
                shape = AUDIO_PILL_SHAPE,
                highlighted = active,
                liquidGlass = liquidGlass,
                opaque = opaque,
                accentColor = accentColor,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (level > 0f) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.80f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        ThinSlider(
            value = level,
            onValueChange = null,
            idleHeight = 6.dp,
            activeHeight = 18.dp,
            active = active,
            styleOverride = ProgressBarStyle.IOS,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${(level * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.72f),
        )
    }
}

private fun iconFor(kind: AudioOutputKind): ImageVector = when (kind) {
    AudioOutputKind.PHONE -> Icons.Rounded.PhoneAndroid
    AudioOutputKind.WIRED -> Icons.Rounded.Headphones
    AudioOutputKind.USB -> Icons.Rounded.Usb
    AudioOutputKind.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioOutputKind.HDMI -> Icons.Rounded.Tv
    AudioOutputKind.OTHER -> Icons.Rounded.Speaker
}

private const val VOLUME_REREADS = 4
private const val VOLUME_REREAD_GAP_MS = 250L
