/*
 * Copyright (C) 2026 Shivanshu (code4nigel) <https://github.com/code4nigel/ChordPlay>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.screens.settings.sections

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.CanvasProvider
import com.music.bitchord.data.settings.CoverAnimationMode
import com.music.bitchord.data.settings.OrderedToggle
import com.music.bitchord.data.settings.PlayerLayoutMode
import com.music.bitchord.data.settings.ProgressBarStyle
import com.music.bitchord.ui.player.CometGlowState
import com.music.bitchord.ui.player.drawCometParticles
import com.music.bitchord.ui.player.drawCometVolumetricGlow
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.player.PlayerCardSlot
import com.music.bitchord.ui.player.orderPlayerCardIds
import com.music.bitchord.ui.screens.ROW_INSET
import com.music.bitchord.ui.screens.ReorderableToggleList
import com.music.bitchord.ui.screens.RowDivider
import com.music.bitchord.ui.screens.SegmentedControl
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.settings.localizedDetail
import com.music.bitchord.ui.screens.settings.localizedLabel
import kotlin.math.PI
import kotlin.math.sin

/**
 * Unified scrollable Customize Player UI bottom sheet opened from the Player's
 * bottom Customize button or Settings -> Your Preferences -> Customize Player UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerCustomizeSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    val progressBarStyle by AppSettings.progressBarStyle.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val playerLayoutMode by AppSettings.playerLayoutMode.collectAsStateWithLifecycle()
    val coverAnimation by AppSettings.coverAnimation.collectAsStateWithLifecycle()
    val hideLyricsPreview by AppSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val tapToToggleFullScreen by AppSettings.tapArtworkToToggleFullScreen.collectAsStateWithLifecycle()
    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val canvasOrder by AppSettings.canvasProviderOrder.collectAsStateWithLifecycle()
    val disabledCanvasProviders by AppSettings.disabledCanvasProviders.collectAsStateWithLifecycle()
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val playerCardOrder by AppSettings.playerCardOrder.collectAsStateWithLifecycle()
    val hiddenPlayerCards by AppSettings.hiddenPlayerCards.collectAsStateWithLifecycle()

    val orderedCards = remember(playerCardOrder) { orderPlayerCardIds(playerCardOrder) }
    val songInfoLabel = stringResource(R.string.player_card_song_info)
    val artistLabel = stringResource(R.string.player_card_artist)

    var draggingCards by remember { mutableStateOf(false) }
    var draggingCanvasSources by remember { mutableStateOf(false) }
    val isDragging = draggingCards || draggingCanvasSources
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target -> !isDragging || target != SheetValue.Hidden },
    )
    val haptics = LocalHapticFeedback.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState(), enabled = !isDragging)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.customize_player_ui),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )

            // 1. Visual 3-Style Live Progress Bar Style Picker (Samy Wave, Aurora Silk, iOS)
            Text(
                text = "Seekbar Style",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
            )
            ProgressBarStyleGrid(
                selectedStyle = progressBarStyle,
                isDark = isDark,
                reduceAnimation = reduceAnimation,
                onSelect = { style ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    AppSettings.setProgressBarStyle(style)
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Spacer(Modifier.height(14.dp))

            // 2. Player Cards (drag-to-reorder & visibility controls)
            SettingsGroup(
                header = "Player Cards",
                footer = stringResource(R.string.drag_to_reorder),
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    ReorderableToggleList(
                        items = orderedCards.map { id ->
                            OrderedToggle(item = id, enabled = id !in hiddenPlayerCards)
                        },
                        label = { id ->
                            when (id) {
                                PlayerCardSlot.SONG_INFO -> songInfoLabel
                                PlayerCardSlot.ARTIST -> artistLabel
                                else -> id
                            }
                        },
                        onChange = { updated ->
                            AppSettings.setPlayerCardOrder(updated.map { it.item })
                            updated.forEach { entry ->
                                AppSettings.setPlayerCardHidden(entry.item, !entry.enabled)
                            }
                        },
                        scrollable = false,
                        onDraggingChange = { draggingCards = it },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                if (hiddenPlayerCards.isNotEmpty()) {
                    TextButton(onClick = AppSettings::showAllPlayerCards) {
                        Text(stringResource(R.string.shelves_show_all))
                    }
                }
                OutlinedButton(
                    onClick = AppSettings::resetPlayerCards,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.reset_to_default))
                }
            }

            // 3. Cover (Cover Animation, Animated Cover Art & Source Priority, synced with Settings -> Appearance -> Cover)
            SettingsGroup(header = stringResource(R.string.settings_cover)) {
                SettingsRow(
                    icon = Icons.Rounded.Animation,
                    title = stringResource(R.string.cover_animation),
                )
                val coverModes = CoverAnimationMode.entries
                SegmentedControl(
                    options = coverModes.map { option ->
                        stringResource(
                            when (option) {
                                CoverAnimationMode.NONE -> R.string.cover_animation_none
                                CoverAnimationMode.DIRECTIONAL_SWEEP -> R.string.cover_animation_sweep
                                CoverAnimationMode.DISINTEGRATE -> R.string.cover_animation_disintegrate
                            },
                        )
                    },
                    selectedIndex = coverModes.indexOf(coverAnimation).coerceAtLeast(0),
                    onSelect = { index -> AppSettings.setCoverAnimation(coverModes[index]) },
                    modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Animation,
                    title = stringResource(R.string.animated_cover_art),
                    subtitle = stringResource(R.string.animated_cover_art_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = animatedCanvas,
                            onCheckedChange = AppSettings::setAnimatedCanvas,
                        )
                    },
                    onClick = { AppSettings.setAnimatedCanvas(!animatedCanvas) },
                )
                if (animatedCanvas) {
                    RowDivider()
                    CoverPriorityHeader(
                        canReset = canvasOrder != CanvasProvider.defaultOrder || disabledCanvasProviders.isNotEmpty(),
                        onReset = AppSettings::resetCanvasProviderOrder,
                    )
                    CoverPriorityList(
                        order = canvasOrder,
                        disabledProviders = disabledCanvasProviders,
                        spotifyConfigured = spotifyToken.isNotBlank(),
                        onReorder = AppSettings::setCanvasProviderOrder,
                        onToggleProvider = AppSettings::setCanvasProviderEnabled,
                        onDraggingChange = { draggingCanvasSources = it },
                    )
                }
            }

            // 4. Player UI Options (synced with Settings -> Appearance -> Player UI)
            SettingsGroup(header = "Player UI") {
                SettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.player_layout),
                    subtitle = playerLayoutMode.localizedDetail(),
                )
                SegmentedControl(
                    options = PlayerLayoutMode.entries.map { it.localizedLabel() },
                    selectedIndex = PlayerLayoutMode.entries.indexOf(playerLayoutMode),
                    onSelect = { AppSettings.setPlayerLayoutMode(PlayerLayoutMode.entries[it]) },
                    modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = stringResource(R.string.hide_lyrics_on_player),
                    subtitle = stringResource(R.string.hide_lyrics_on_player_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = hideLyricsPreview,
                            onCheckedChange = AppSettings::setHideLyricsPreview,
                        )
                    },
                    onClick = { AppSettings.setHideLyricsPreview(!hideLyricsPreview) },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = stringResource(R.string.hide_song_status),
                    subtitle = stringResource(R.string.hide_song_status_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = hideSongStatus,
                            onCheckedChange = AppSettings::setHideSongStatus,
                        )
                    },
                    onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.TouchApp,
                    title = stringResource(R.string.tap_artwork_toggle_fullscreen),
                    subtitle = stringResource(R.string.tap_artwork_toggle_fullscreen_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = tapToToggleFullScreen,
                            onCheckedChange = AppSettings::setTapArtworkToToggleFullScreen,
                        )
                    },
                    onClick = { AppSettings.setTapArtworkToToggleFullScreen(!tapToToggleFullScreen) },
                )
            }
        }
    }
}

@Composable
internal fun ProgressBarStyleGrid(
    selectedStyle: ProgressBarStyle,
    isDark: Boolean,
    reduceAnimation: Boolean,
    onSelect: (ProgressBarStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstRow = remember {
        listOf(
            ProgressBarStyle.SAMY_WAVE,
            ProgressBarStyle.AURORA_SILK,
            ProgressBarStyle.IOS,
        )
    }
    val secondRow = remember {
        listOf(
            ProgressBarStyle.COLOR_OS,
            ProgressBarStyle.ONE_UI,
        )
    }
    val phase = if (!reduceAnimation) {
        val transition = rememberInfiniteTransition(label = "progressStylePreview")
        val animPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "progressStylePhase",
        )
        animPhase
    } else {
        0f
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            firstRow.forEach { style ->
                ProgressBarStyleCard(
                    style = style,
                    selected = selectedStyle == style,
                    isDark = isDark,
                    phase = phase,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            secondRow.forEach { style ->
                ProgressBarStyleCard(
                    style = style,
                    selected = selectedStyle == style,
                    isDark = isDark,
                    phase = phase,
                    onClick = { onSelect(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ProgressBarStyleCard(
    style: ProgressBarStyle,
    selected: Boolean,
    isDark: Boolean,
    phase: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val cardBg = if (isDark) Color(0xFF252529) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val selectedBorder = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground
    val unselectedBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val border = BorderStroke(
        width = if (selected) 2.dp else 1.dp,
        color = if (selected) selectedBorder else unselectedBorder,
    )
    val contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val accentColor = MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier
            .height(92.dp)
            .clickable(role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = cardBg,
        border = border,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val cometGlowState = remember { CometGlowState() }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp),
                ) {
                    drawProgressStylePreview(
                        style = style,
                        phase = phase,
                        isDark = isDark,
                        accent = accentColor,
                        cometGlowState = cometGlowState,
                    )
                }
            }
            Text(
                text = style.label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.5.sp,
                ),
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

private fun DrawScope.drawProgressStylePreview(
    style: ProgressBarStyle,
    phase: Float,
    isDark: Boolean,
    accent: Color,
    cometGlowState: CometGlowState,
) {
    val w = size.width
    val h = size.height
    val midY = h / 2f
    val active = if (isDark) Color.White else accent
    val track = if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.16f)
    val splitBase = w * 0.54f
    val glowAccent = if (isDark) Color(0xFFFF7AA2) else accent

    when (style) {
        ProgressBarStyle.SAMY_WAVE -> {
            val split = splitBase
            val steps = 40
            // Unplayed dual intertwined waves
            for (strand in 0..1) {
                val sign = if (strand == 0) 1f else -1f
                val unplayedPath = Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = split + t * (w - split)
                    val env = (t * 4f).coerceAtMost(1f) * ((1f - t) * 4f).coerceAtMost(1f)
                    val y = midY + sign * sin(t * 2f * Math.PI.toFloat() * 1.4f + phase) * 3.2.dp.toPx() * env
                    if (i == 0) unplayedPath.moveTo(x, y) else unplayedPath.lineTo(x, y)
                }
                drawPath(
                    path = unplayedPath,
                    color = track,
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            // Played 2-color intertwining Samy waves
            val span = (split - 2.dp.toPx()).coerceAtLeast(1f)
            val strandColors = listOf(glowAccent, active)
            strandColors.forEachIndexed { idx, strandColor ->
                val sign = if (idx == 0) 1f else -1f
                val strandPath = Path()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = t * span
                    val env = (t * 4.5f).coerceAtMost(1f) * ((1f - t) * 4.5f).coerceAtMost(1f)
                    val y = midY + sign * sin(t * 2f * Math.PI.toFloat() * 1.35f - phase) * 4.4.dp.toPx() * env
                    if (i == 0) strandPath.moveTo(x, y) else strandPath.lineTo(x, y)
                }
                drawPath(
                    path = strandPath,
                    color = strandColor.copy(alpha = 0.35f),
                    style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    path = strandPath,
                    color = strandColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowAccent.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(split, midY),
                    radius = 8.dp.toPx(),
                ),
                radius = 8.dp.toPx(),
                center = Offset(split, midY),
            )
            drawCircle(
                color = Color.White,
                radius = 4.0.dp.toPx(),
                center = Offset(split, midY),
            )
        }

        ProgressBarStyle.AURORA_SILK -> {
            val split = splitBase
            val unplayedPath = Path()
            val unplayedSteps = 26
            for (i in 0..unplayedSteps) {
                val t = i.toFloat() / unplayedSteps
                val x = split + t * (w - split)
                val y = midY + sin(t * Math.PI.toFloat() * 2f + phase) * 2.dp.toPx()
                if (i == 0) unplayedPath.moveTo(x, y) else unplayedPath.lineTo(x, y)
            }
            drawPath(
                path = unplayedPath,
                color = track,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
            )

            val silkColors = listOf(
                glowAccent.copy(alpha = 0.42f),
                accent.copy(alpha = 0.65f),
                active.copy(alpha = 0.95f),
            )
            val steps = 40
            val span = (split - 2.dp.toPx()).coerceAtLeast(1f)
            silkColors.forEachIndexed { layerIndex, layerColor ->
                val layerPath = Path()
                val layerPhase = phase + layerIndex * 0.95f
                val amp = (4.8f - layerIndex * 0.7f).dp.toPx()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = t * span
                    val env = (t * 4f).coerceAtMost(1f) * ((1f - t) * 4f).coerceAtMost(1f)
                    val y = midY + sin(t * 2f * Math.PI.toFloat() * 1.4f - layerPhase) * amp * env
                    if (i == 0) layerPath.moveTo(x, y) else layerPath.lineTo(x, y)
                }
                drawPath(
                    path = layerPath,
                    color = layerColor,
                    style = Stroke(
                        width = (3.4f - layerIndex * 0.6f).dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(split, midY),
                    radius = 8.dp.toPx(),
                ),
                radius = 8.dp.toPx(),
                center = Offset(split, midY),
            )
            drawCircle(
                color = Color.White,
                radius = 4.2.dp.toPx(),
                center = Offset(split, midY),
            )
            drawCircle(
                color = accent,
                radius = 2.2.dp.toPx(),
                center = Offset(split, midY),
            )
        }

        ProgressBarStyle.IOS -> {
            val barH = 4.8.dp.toPx()
            val travel = ((sin(phase) + 1f) * 0.5f) * (w * 0.08f)
            val split = (w * 0.52f + travel).coerceIn(barH, w - barH)
            drawRoundRect(
                color = track,
                topLeft = Offset(0f, midY - barH / 2f),
                size = Size(w, barH),
                cornerRadius = CornerRadius(barH / 2f),
            )
            drawRoundRect(
                color = active,
                topLeft = Offset(0f, midY - barH / 2f),
                size = Size(split, barH),
                cornerRadius = CornerRadius(barH / 2f),
            )
            drawCircle(
                color = Color.White,
                radius = 4.2.dp.toPx(),
                center = Offset(split, midY),
            )
        }

        ProgressBarStyle.COLOR_OS -> {
            val barH = 4.6.dp.toPx()
            val halfBar = barH / 2f
            val barColor = Color(0xFF7CB8FF)
            val travel = ((sin(phase) + 1f) * 0.5f) * (w * 0.08f)
            val split = (w * 0.56f + travel).coerceIn(barH, w - barH)
            val coneTipX = (split - halfBar * 0.65f).coerceAtLeast(1f)
            val tailStartX = (coneTipX - w * 0.45f).coerceAtLeast(0f)
            drawRoundRect(
                color = track,
                topLeft = Offset(0f, midY - halfBar),
                size = Size(w, barH),
                cornerRadius = CornerRadius(halfBar, halfBar),
            )
            drawCometVolumetricGlow(
                tipX = coneTipX,
                tailStartX = tailStartX,
                centerY = midY,
                halfTrackPx = halfBar,
                outerSpreadPx = 12.dp.toPx(),
                glowColor = barColor,
                tipColor = Color.White,
                intensity = 1f,
                state = cometGlowState,
            )
            drawCometParticles(
                tipX = coneTipX,
                tailStartX = tailStartX,
                centerY = midY,
                halfTrackPx = halfBar,
                outerSpreadPx = 12.dp.toPx(),
                glowColor = barColor,
                tipColor = Color.White,
                phase = phase,
                visibility = 0.95f,
                count = 10,
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.00f to barColor,
                    0.62f to barColor,
                    1.00f to Color.White,
                    startX = 0f,
                    endX = split.coerceAtLeast(1f),
                ),
                topLeft = Offset(0f, midY - halfBar),
                size = Size(split, barH),
                cornerRadius = CornerRadius(halfBar, halfBar),
            )
        }

        ProgressBarStyle.ONE_UI -> {
            val barH = 3.4.dp.toPx()
            val baseY = midY + 5.dp.toPx()
            val split = w * 0.56f
            val richColor = Color(0xFFD84A38)
            val peachColor = Color(0xFFF6A57F)
            val creamColor = Color(0xFFFFE4D0)
            drawRoundRect(
                color = track,
                topLeft = Offset(split + 5.dp.toPx(), baseY - barH / 2f),
                size = Size((w - split - 5.dp.toPx()).coerceAtLeast(0f), barH),
                cornerRadius = CornerRadius(barH / 2f),
            )
            val steps = 36
            fun miniChord(freq: Float, offset: Float, ampDp: Float, color: Color) {
                val p = Path()
                p.moveTo(0f, baseY)
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = t * split
                    val env = (t / 0.18f).coerceAtMost(1f) * ((1f - t) / 0.18f).coerceAtMost(1f)
                    val s = (0.5f + 0.5f * sin(t * 2f * Math.PI.toFloat() * freq + phase + offset))
                    val y = baseY - (ampDp.dp.toPx() * (0.2f + 0.8f * s) * env)
                    p.lineTo(x, y)
                }
                p.lineTo(split, baseY)
                p.close()
                drawPath(path = p, color = color)
            }
            miniChord(1.6f, 0.2f, 11.5f, richColor.copy(alpha = 0.88f))
            miniChord(2.1f, 2.0f, 9.2f, peachColor.copy(alpha = 0.78f))
            miniChord(2.6f, 3.8f, 7.0f, creamColor.copy(alpha = 0.76f))
            drawRoundRect(
                color = richColor,
                topLeft = Offset(0f, baseY - barH / 2f),
                size = Size(split, barH),
                cornerRadius = CornerRadius(barH / 2f),
            )
            drawCircle(color = richColor, radius = 4.6.dp.toPx(), center = Offset(split, baseY))
            drawCircle(
                color = Color.White,
                radius = 4.6.dp.toPx(),
                center = Offset(split, baseY),
                style = Stroke(width = 1.8.dp.toPx()),
            )
        }
    }
}
