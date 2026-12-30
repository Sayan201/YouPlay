/*
 * Copyright (C) 2024-2026 Kushagra Singh and BitChord contributors <https://github.com/kushagrasinghx/BitChord>
 * Copyright (C) 2026 Shivanshu (code4nigel) <https://github.com/code4nigel/ChordPlay>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sponsorblock.SponsorBlockCategory
import com.music.bitchord.data.sponsorblock.SponsorBlockSkipNotice
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.sponsor_block_cat_filler
import com.music.bitchord.sharedui.resources.sponsor_block_cat_interaction
import com.music.bitchord.sharedui.resources.sponsor_block_cat_intro
import com.music.bitchord.sharedui.resources.sponsor_block_cat_music_offtopic
import com.music.bitchord.sharedui.resources.sponsor_block_cat_outro
import com.music.bitchord.sharedui.resources.sponsor_block_cat_preview
import com.music.bitchord.sharedui.resources.sponsor_block_cat_selfpromo
import com.music.bitchord.sharedui.resources.sponsor_block_cat_sponsor
import com.music.bitchord.sharedui.resources.sponsor_block_skip_action
import com.music.bitchord.sharedui.resources.sponsor_block_skip_prompt
import com.music.bitchord.sharedui.resources.sponsor_block_skipped
import com.music.bitchord.sharedui.resources.sponsor_block_unskip
import com.music.bitchord.ui.LyricsProviderState
import androidx.compose.ui.geometry.Rect
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.stringResource

/**
 * Which of the drawers and dialogs the player raises over itself are up.
 */
@Stable
internal class PlayerOverlayState {
    var queueSearch by mutableStateOf(false)
    var audioOutput by mutableStateOf(false)
    var audioOutputAnchor by mutableStateOf<Rect?>(null)
    var audioPipeline by mutableStateOf(false)
    var cast by mutableStateOf(false)
    var lyricsProviders by mutableStateOf(false)
    var listenTogetherMembers by mutableStateOf(false)
    var lyricsStyle by mutableStateOf(false)
    var videoQuality by mutableStateOf(false)
    var comments by mutableStateOf(false)
    var lyricsShare by mutableStateOf<LyricsShareRequest?>(null)

    val openListenTogetherMembers: () -> Unit = { listenTogetherMembers = true }
}

/**
 * The drawers and dialogs the player raises over itself. Mounted by whichever
 * layout is on screen — they are overlays over the player, not part of either
 * shape of it.
 */
@Composable
internal fun PlayerOverlays(
    overlays: PlayerOverlayState,
    song: Song,
    playerHaze: HazeState,
    accountName: String?,
    accentColor: Color?,
    isVideo: Boolean,
    isPlaying: Boolean,
    onListenTogether: () -> Unit,
    lyricsSource: LyricsSource?,
    lyricsProviderStates: Map<LyricsSource, LyricsProviderState>,
    onSelectLyricsProvider: (LyricsSource) -> Unit,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
) {
    if (overlays.audioOutput) {
        AudioOutputSheet(
            hazeState = playerHaze,
            accountName = accountName,
            onDismiss = { overlays.audioOutput = false },
            onOpenCast = {
                overlays.audioOutput = false
                overlays.cast = true
            },
            onOpenSources = if (PlayerPlatform.host.audioSourcesSupported) {
                {
                    overlays.audioOutput = false
                    PlayerPlatform.host.openAudioSources()
                }
            } else {
                null
            },
            accentColor = accentColor,
            anchor = overlays.audioOutputAnchor,
        )
    }
    if (overlays.lyricsProviders) {
        LyricsProviderSheet(
            hazeState = playerHaze,
            currentSource = lyricsSource,
            states = lyricsProviderStates,
            onSelect = onSelectLyricsProvider,
            onDismiss = { overlays.lyricsProviders = false },
        )
    }
    if (overlays.lyricsStyle) {
        LyricsStyleSheet(
            hazeState = playerHaze,
            onDismiss = { overlays.lyricsStyle = false },
            accentColor = accentColor,
        )
    }
    if (overlays.audioPipeline) {
        AudioPipelineDialog(
            hazeState = playerHaze,
            isPlaying = isPlaying,
            onDismiss = { overlays.audioPipeline = false },
            accentColor = accentColor,
        )
    }
    if (overlays.videoQuality) {
        VideoQualitySheet(
            hazeState = playerHaze,
            onDismiss = { overlays.videoQuality = false },
            accentColor = accentColor,
        )
    }
    if (overlays.cast) {
        CastDialog(
            hazeState = playerHaze,
            onDismiss = { overlays.cast = false },
            accentColor = accentColor,
        )
    }
    if (overlays.comments) {
        CommentsSheet(
            song = song,
            hazeState = playerHaze,
            accentColor = accentColor,
            onDismiss = { overlays.comments = false },
        )
    }
    if (overlays.listenTogetherMembers) {
        ListenTogetherMembersSheet(
            hazeState = playerHaze,
            onDismiss = { overlays.listenTogetherMembers = false },
            onManage = {
                overlays.listenTogetherMembers = false
                onListenTogether()
            },
        )
    }
    if (lyricsOffsetOpen) {
        LyricsOffsetSheet(
            hazeState = playerHaze,
            onDismiss = onDismissLyricsOffset,
        )
    }
    overlays.lyricsShare?.let { request ->
        PlayerPlatform.host.LyricsShareSheet(
            hazeState = playerHaze,
            request = request,
            onDismiss = { overlays.lyricsShare = null },
        )
    }
}

/**
 * Back, for everything the player raises over itself. Registered bottom layer
 * first: the panels, then the drawers and dialogs drawn over them.
 */
@Composable
internal fun PlayerBackHandlers(
    sideways: Boolean,
    videoMode: Boolean,
    fullscreenRequested: Boolean,
    onExitFullscreen: () -> Unit,
    panels: PlayerPanelState,
    overlays: PlayerOverlayState,
    lyricsOffsetOpen: Boolean,
    onDismissLyricsOffset: () -> Unit,
    lyricPicker: LyricsPicker,
) {
    PlayerBackHandler(enabled = sideways && fullscreenRequested, onBack = onExitFullscreen)
    PlayerBackHandler(enabled = panels.lyricsOpen, onBack = panels.closeLyrics)
    PlayerBackHandler(enabled = panels.queueOpen) { panels.queueOpen = false }
    PlayerBackHandler(enabled = overlays.audioOutput) { overlays.audioOutput = false }
    PlayerBackHandler(enabled = overlays.lyricsProviders) { overlays.lyricsProviders = false }
    PlayerBackHandler(enabled = overlays.lyricsStyle) { overlays.lyricsStyle = false }
    PlayerBackHandler(enabled = overlays.listenTogetherMembers) { overlays.listenTogetherMembers = false }
    PlayerBackHandler(enabled = overlays.audioPipeline) { overlays.audioPipeline = false }
    PlayerBackHandler(enabled = overlays.videoQuality) { overlays.videoQuality = false }
    PlayerBackHandler(enabled = overlays.cast) { overlays.cast = false }
    PlayerBackHandler(enabled = overlays.comments) { overlays.comments = false }
    PlayerBackHandler(enabled = lyricsOffsetOpen, onBack = onDismissLyricsOffset)
    PlayerBackHandler(enabled = overlays.lyricsShare != null) { overlays.lyricsShare = null }
    PlayerBackHandler(enabled = lyricPicker.picking) { lyricPicker.cancel() }
}

/**
 * Floating Liquid Glass prompt pill shown when SponsorBlock either auto-skips a
 * segment (offering [onUnskip]) or detects one in manual mode (offering [onSkip]).
 */
@Composable
internal fun SponsorBlockSkipPromptOverlay(
    notice: SponsorBlockSkipNotice?,
    visible: Boolean,
    hazeState: HazeState,
    accentColor: Color?,
    onSkip: (SponsorBlockSkipNotice) -> Unit,
    onUnskip: (SponsorBlockSkipNotice) -> Unit,
    onDismiss: (SponsorBlockSkipNotice) -> Unit,
) {
    var displayed by remember { mutableStateOf(notice) }
    if (notice != null) {
        displayed = notice
    }
    val active = displayed ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 60.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
        ) {
            val categoryLabel = stringResource(active.category.labelRes())
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .playerLiquidGlassSurface(
                        shape = CircleShape,
                        hazeState = hazeState,
                        accentColor = accentColor,
                    )
                    .background(Color.Black.copy(alpha = 0.48f), CircleShape)
                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (active.manual) {
                        stringResource(Res.string.sponsor_block_skip_prompt, categoryLabel)
                    } else {
                        stringResource(Res.string.sponsor_block_skipped, categoryLabel)
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (active.manual) (accentColor ?: Color.White).copy(alpha = 0.34f)
                            else Color.White.copy(alpha = 0.18f),
                            CircleShape,
                        )
                        .clickable {
                            if (active.manual) onSkip(active) else onUnskip(active)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (active.manual) {
                            stringResource(Res.string.sponsor_block_skip_action)
                        } else {
                            stringResource(Res.string.sponsor_block_unskip)
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onDismiss(active) }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private fun SponsorBlockCategory.labelRes() = when (this) {
    SponsorBlockCategory.MUSIC_OFFTOPIC -> Res.string.sponsor_block_cat_music_offtopic
    SponsorBlockCategory.SPONSOR -> Res.string.sponsor_block_cat_sponsor
    SponsorBlockCategory.SELFPROMO -> Res.string.sponsor_block_cat_selfpromo
    SponsorBlockCategory.INTERACTION -> Res.string.sponsor_block_cat_interaction
    SponsorBlockCategory.INTRO -> Res.string.sponsor_block_cat_intro
    SponsorBlockCategory.OUTRO -> Res.string.sponsor_block_cat_outro
    SponsorBlockCategory.PREVIEW -> Res.string.sponsor_block_cat_preview
    SponsorBlockCategory.FILLER -> Res.string.sponsor_block_cat_filler
}
