package com.music.bitchord.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SHEET_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private const val DISMISS_DRAG_FRACTION = 0.25f

/**
 * In-window frosted liquid-glass bottom sheet matching YouPlay's design system.
 *
 * Rendered inside the activity root rather than a separate [androidx.compose.material3.ModalBottomSheet]
 * window so [Modifier.liquidGlass] and Haze can blur the live app content behind it.
 */
@Composable
fun GlassBottomSheetOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(requestDismiss: () -> Unit) -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primaryAccent = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 110.dp.toPx() }
    val scope = rememberCoroutineScope()

    val enterProgress = remember { Animatable(if (reduceAnimation) 1f else 0f) }
    var dismissing by remember { mutableStateOf(false) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
        label = "glassSheetDragY",
    )

    LaunchedEffect(Unit) {
        if (!reduceAnimation) {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    val requestDismiss: () -> Unit = {
        if (!dismissing) {
            dismissing = true
            if (reduceAnimation) {
                onDismiss()
            } else {
                scope.launch {
                    enterProgress.animateTo(0f, tween(durationMillis = 190))
                    onDismiss()
                }
            }
        }
    }

    val primaryWash = remember(primaryAccent, isDark) {
        Brush.verticalGradient(
            listOf(
                primaryAccent.copy(alpha = if (isDark) 0.14f else 0.08f),
                Color.Transparent,
            ),
        )
    }
    val readabilityVeil = remember(isDark, surfaceColor) {
        if (isDark) Color(0xFF0D0E12).copy(alpha = 0.42f) else surfaceColor.copy(alpha = 0.36f)
    }
    val rimBrush = remember(isDark) {
        Brush.verticalGradient(
            listOf(
                if (isDark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.72f),
                if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.08f),
            ),
        )
    }
    val handleColor = if (isDark) {
        Color.White.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
    }

    val p = enterProgress.value.coerceIn(0f, 1f)
    val dragAlpha = if (sheetHeight > 0) (1f - animatedDragY / sheetHeight).coerceIn(0f, 1f) else 1f
    val combinedAlpha = p * dragAlpha

    BackHandler(enabled = true, onBack = requestDismiss)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.44f * combinedAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = requestDismiss,
            )
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .onSizeChanged { sheetHeight = it.height }
                .offset { IntOffset(0, animatedDragY.roundToInt()) }
                .graphicsLayer {
                    alpha = p
                    if (!reduceAnimation) {
                        translationY = (1f - p) * slideOffsetPx
                        val s = lerp(0.96f, 1f, p)
                        scaleX = s
                        scaleY = s
                    }
                }
                .shadow(
                    elevation = 24.dp,
                    shape = SHEET_SHAPE,
                    ambientColor = Color.Black.copy(alpha = 0.34f),
                    spotColor = Color.Black.copy(alpha = 0.34f),
                )
                .clip(SHEET_SHAPE)
                .then(
                    if (!reduceDynamicBlur) {
                        Modifier
                            .liquidGlass(shape = SHEET_SHAPE, castsShadow = false)
                            .background(readabilityVeil, SHEET_SHAPE)
                            .background(primaryWash, SHEET_SHAPE)
                            .border(0.9.dp, rimBrush, SHEET_SHAPE)
                    } else {
                        Modifier
                            .background(surfaceColor, SHEET_SHAPE)
                            .background(primaryWash, SHEET_SHAPE)
                            .border(0.85.dp, rimBrush, SHEET_SHAPE)
                    },
                )
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(sheetHeight) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (sheetHeight > 0 && dragY > sheetHeight * DISMISS_DRAG_FRACTION) {
                                    requestDismiss()
                                } else {
                                    dragY = 0f
                                }
                            },
                            onDragCancel = { dragY = 0f },
                            onVerticalDrag = { _, delta ->
                                dragY = (dragY + delta).coerceAtLeast(0f)
                            },
                        )
                    }
                    .padding(top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(handleColor),
                )
            }

            content(requestDismiss)
        }
    }
}
