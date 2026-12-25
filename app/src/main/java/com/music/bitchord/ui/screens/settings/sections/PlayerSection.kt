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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.PlayerLayoutMode
import com.music.bitchord.data.settings.LandscapeFontScale
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sponsorblock.SponsorBlockCategory
import com.music.bitchord.data.sponsorblock.SponsorBlockSkipMode
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.screens.*
import com.music.bitchord.ui.screens.settings.localizedLabel
import com.music.bitchord.ui.screens.settings.localizedDetail
import com.music.bitchord.ui.screens.settings.previews.PlayerLivePreview

/**
 * Player & Visuals customization sub-page with a pinned live interactive preview card.
 */
@Composable
fun PlayerSection(
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    initialSearchQuery: String = "",
    modifier: Modifier = Modifier,
) {
    val playerLayoutMode by AppSettings.playerLayoutMode.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val playerAnimationSpeed by AppSettings.playerAnimationSpeed.collectAsStateWithLifecycle()
    val miniplayerAnimationSpeed by AppSettings.miniplayerAnimationSpeed.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val hideLyricsPreview by AppSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val ytmAlgorithmEnabled by AppSettings.ytmAlgorithmEnabled.collectAsStateWithLifecycle()
    val sponsorBlockEnabled by AppSettings.sponsorBlockEnabled.collectAsStateWithLifecycle()
    val sponsorBlockCategories by AppSettings.sponsorBlockCategories.collectAsStateWithLifecycle()
    val sponsorBlockSkipMode by AppSettings.sponsorBlockSkipMode.collectAsStateWithLifecycle()
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val smartVersionAlignment by AppSettings.smartVersionAlignment.collectAsStateWithLifecycle()
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val landscapeFontScale by AppSettings.landscapeFontScale.collectAsStateWithLifecycle()

    var searchQuery by remember(initialSearchQuery) { mutableStateOf(initialSearchQuery) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(contentPadding),
    ) {
        SettingsSubPageHeader(
            title = stringResource(R.string.playback),
            onBack = onBack,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            scrollState = scrollState,
        )

        val showPlayerLayout = matchesSearch(
            searchQuery,
            stringResource(R.string.player_layout),
            playerLayoutMode.localizedDetail(),
            "layout", "compact", "normal",
        )
        val showPlayerAnimationSpeed = matchesSearch(
            searchQuery,
            stringResource(R.string.player_animation_speed),
            stringResource(R.string.player_animation_speed_subtitle),
            "animation", "speed", "player", "queue", "lyrics", "fast", "smooth", "motion",
        )
        val showMiniplayerAnimationSpeed = matchesSearch(
            searchQuery,
            stringResource(R.string.miniplayer_animation_speed),
            stringResource(R.string.miniplayer_animation_speed_subtitle),
            "animation", "speed", "miniplayer", "mini player", "expand", "minimize", "fast", "smooth", "motion",
        )
        val showHideSongStatus = matchesSearch(
            searchQuery,
            stringResource(R.string.hide_song_status),
            stringResource(R.string.hide_song_status_subtitle),
            "song status", "playing from", "played by",
        )
        val showHideLyricsPreview = matchesSearch(
            searchQuery,
            stringResource(R.string.hide_lyrics_on_player),
            stringResource(R.string.hide_lyrics_on_player_subtitle),
            "hide lyrics", "lyrics preview", "one line", "chip", "player",
        )
        val showPlayNextOnSwipe = matchesSearch(
            searchQuery,
            stringResource(R.string.play_next_on_swipe),
            stringResource(R.string.swipe_plays_next),
            stringResource(R.string.swipe_adds_to_queue),
            "swipe", "queue", "next",
        )
        val showYtmAlgorithm = matchesSearch(
            searchQuery,
            stringResource(R.string.ytm_algorithm_title),
            stringResource(R.string.ytm_algorithm_desc),
            "youtube music", "algorithm", "ytm", "radio", "suggestions", "autoplay",
        )
        val showSponsorBlock = matchesSearch(
            searchQuery,
            stringResource(R.string.sponsor_block_title),
            stringResource(R.string.sponsor_block_subtitle),
            "sponsorblock", "sponsor", "skip", "non-music", "music_offtopic", "intro", "outro",
            "self-promotion", "interaction", "preview", "filler",
        )
        val showStopMusicOnClose = matchesSearch(
            searchQuery,
            stringResource(R.string.stop_music_on_close),
            stringResource(R.string.stop_music_on_close_subtitle),
            "stop", "recents", "close", "task",
        )
        val showSmartAlignment = matchesSearch(
            searchQuery,
            stringResource(R.string.smart_version_alignment),
            stringResource(R.string.smart_version_alignment_subtitle),
            "smart", "audio", "alignment", "waveform",
        )
        val showNerdStats = matchesSearch(
            searchQuery,
            stringResource(R.string.show_nerd_stats),
            stringResource(R.string.show_nerd_stats_subtitle),
            "nerd", "stats", "codec", "bitrate",
        )
        val showLandscapeFontScale = matchesSearch(
            searchQuery,
            stringResource(R.string.landscape_font_size),
            landscapeFontScale.detail,
            "landscape", "car", "in-car", "font", "size", "auto", "text", "auto",
        )

        val anyPlayerMatch = showPlayerLayout || showPlayerAnimationSpeed ||
            showMiniplayerAnimationSpeed ||
            showHideSongStatus || showHideLyricsPreview || showPlayNextOnSwipe || showYtmAlgorithm ||
            showSponsorBlock || showStopMusicOnClose ||
            showLandscapeFontScale || showSmartAlignment || showNerdStats

        // Pinned Live Preview (hidden during active search)
        if (searchQuery.isBlank()) {
            PlayerLivePreview()
        }

        if (searchQuery.isNotBlank() && !anyPlayerMatch) {
            SettingsSearchEmpty(query = searchQuery)
        } else {
            // Single Unified Playback Settings Block
            SettingsGroup(header = null) {
                if (showPlayerLayout) {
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
                }

                if (showPlayerAnimationSpeed || showMiniplayerAnimationSpeed) {
                    AnimatedVisibility(
                        visible = !reduceAnimation,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Column {
                            if (showPlayerAnimationSpeed) {
                                if (showPlayerLayout) RowDivider()
                                SliderRow(
                                    icon = Icons.Rounded.Speed,
                                    title = stringResource(R.string.player_animation_speed),
                                    subtitle = stringResource(R.string.player_animation_speed_subtitle),
                                    value = playerAnimationSpeedLabel(playerAnimationSpeed),
                                    sliderValue = playerAnimationSpeed,
                                    onSliderValue = AppSettings::setPlayerAnimationSpeed,
                                    valueRange = AppSettings.MIN_PLAYER_ANIMATION_SPEED..AppSettings.MAX_PLAYER_ANIMATION_SPEED,
                                    steps = 14,
                                )
                            }
                            if (showMiniplayerAnimationSpeed) {
                                if (showPlayerLayout || showPlayerAnimationSpeed) RowDivider()
                                SliderRow(
                                    icon = Icons.Rounded.Speed,
                                    title = stringResource(R.string.miniplayer_animation_speed),
                                    subtitle = stringResource(R.string.miniplayer_animation_speed_subtitle),
                                    value = playerAnimationSpeedLabel(miniplayerAnimationSpeed),
                                    sliderValue = miniplayerAnimationSpeed,
                                    onSliderValue = AppSettings::setMiniplayerAnimationSpeed,
                                    valueRange = AppSettings.MIN_MINIPLAYER_ANIMATION_SPEED..AppSettings.MAX_MINIPLAYER_ANIMATION_SPEED,
                                    steps = 14,
                                )
                            }
                        }
                    }
                }

                val hasTopVisuals = showPlayerLayout || ((showPlayerAnimationSpeed || showMiniplayerAnimationSpeed) && !reduceAnimation)

                // Preferences Section Divider
                val hasPreferences = showHideSongStatus || showHideLyricsPreview || showPlayNextOnSwipe || showYtmAlgorithm || showSponsorBlock || showStopMusicOnClose
                if (hasPreferences) {
                    if (hasTopVisuals) {
                        SettingsSectionDivider(title = stringResource(R.string.preferences_header))
                    }

                    if (showHideSongStatus) {
                        val hideSongStatusTitle = stringResource(R.string.hide_song_status)
                        SettingsRow(
                            icon = Icons.Rounded.VisibilityOff,
                            title = hideSongStatusTitle,
                            subtitle = stringResource(R.string.hide_song_status_subtitle),
                            trailing = {
                                IosSwitch(
                                    checked = hideSongStatus,
                                    onCheckedChange = AppSettings::setHideSongStatus,
                                )
                            },
                            onClick = { AppSettings.setHideSongStatus(!hideSongStatus) },
                        )
                    }

                    if (showHideLyricsPreview) {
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
                    }

                    if (showPlayNextOnSwipe) {
                        val playNextOnSwipeTitle = stringResource(R.string.play_next_on_swipe)
                        SettingsRow(
                            icon = Icons.Rounded.PlaylistPlay,
                            title = playNextOnSwipeTitle,
                            subtitle = if (swipeToPlayNext) {
                                stringResource(R.string.swipe_plays_next)
                            } else {
                                stringResource(R.string.swipe_adds_to_queue)
                            },
                            trailing = {
                                IosSwitch(
                                    checked = swipeToPlayNext,
                                    onCheckedChange = AppSettings::setSwipeToPlayNext,
                                )
                            },
                            onClick = { AppSettings.setSwipeToPlayNext(!swipeToPlayNext) },
                        )
                    }

                    if (showYtmAlgorithm) {
                        SettingsRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.ytm_algorithm_title),
                            subtitle = stringResource(R.string.ytm_algorithm_desc),
                            trailing = {
                                IosSwitch(
                                    checked = ytmAlgorithmEnabled,
                                    onCheckedChange = AppSettings::setYtmAlgorithmEnabled,
                                )
                            },
                            onClick = { AppSettings.setYtmAlgorithmEnabled(!ytmAlgorithmEnabled) },
                        )
                    }

                    if (showSponsorBlock) {
                        val sponsorSubtitle = when {
                            !sponsorBlockEnabled -> stringResource(R.string.sponsor_block_subtitle)
                            sponsorBlockCategories.isEmpty() -> stringResource(R.string.sponsor_block_choose_categories)
                            sponsorBlockSkipMode == SponsorBlockSkipMode.MANUAL_SKIP ->
                                stringResource(R.string.sponsor_block_active_manual_count, sponsorBlockCategories.size)
                            else -> stringResource(R.string.sponsor_block_active_count, sponsorBlockCategories.size)
                        }
                        SettingsRow(
                            icon = Icons.Rounded.FastForward,
                            title = stringResource(R.string.sponsor_block_title),
                            subtitle = sponsorSubtitle,
                            trailing = {
                                IosSwitch(
                                    checked = sponsorBlockEnabled,
                                    onCheckedChange = AppSettings::setSponsorBlockEnabled,
                                )
                            },
                            onClick = { AppSettings.setSponsorBlockEnabled(!sponsorBlockEnabled) },
                        )
                        AnimatedVisibility(
                            visible = sponsorBlockEnabled,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            Column {
                                RowDivider()
                                val autoSkip = sponsorBlockSkipMode == SponsorBlockSkipMode.AUTO_SKIP
                                SettingsRow(
                                    icon = null,
                                    title = stringResource(R.string.sponsor_block_skip_mode_title),
                                    subtitle = stringResource(
                                        if (autoSkip) R.string.sponsor_block_skip_mode_auto
                                        else R.string.sponsor_block_skip_mode_manual,
                                    ),
                                    trailing = {
                                        IosSwitch(
                                            checked = autoSkip,
                                            onCheckedChange = { checked ->
                                                AppSettings.setSponsorBlockSkipMode(
                                                    if (checked) SponsorBlockSkipMode.AUTO_SKIP
                                                    else SponsorBlockSkipMode.MANUAL_SKIP,
                                                )
                                            },
                                        )
                                    },
                                    onClick = {
                                        AppSettings.setSponsorBlockSkipMode(
                                            if (autoSkip) SponsorBlockSkipMode.MANUAL_SKIP
                                            else SponsorBlockSkipMode.AUTO_SKIP,
                                        )
                                    },
                                )
                                SettingsSectionDivider(title = stringResource(R.string.sponsor_block_categories_header))
                                SponsorBlockCategory.entries.forEachIndexed { index, category ->
                                    if (index > 0) RowDivider()
                                    val checked = category in sponsorBlockCategories
                                    SettingsRow(
                                        icon = null,
                                        title = stringResource(category.titleRes()),
                                        subtitle = stringResource(category.subtitleRes()),
                                        trailing = {
                                            IosSwitch(
                                                checked = checked,
                                                onCheckedChange = { enabled ->
                                                    AppSettings.setSponsorBlockCategoryEnabled(category, enabled)
                                                },
                                            )
                                        },
                                        onClick = {
                                            AppSettings.setSponsorBlockCategoryEnabled(category, !checked)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (showStopMusicOnClose) {
                        val stopMusicOnCloseTitle = stringResource(R.string.stop_music_on_close)
                        SettingsRow(
                            icon = Icons.Rounded.MusicOff,
                            title = stopMusicOnCloseTitle,
                            subtitle = stringResource(R.string.stop_music_on_close_subtitle),
                            trailing = {
                                IosSwitch(
                                    checked = stopOnTaskRemoved,
                                    onCheckedChange = AppSettings::setStopOnTaskRemoved,
                                )
                            },
                            onClick = { AppSettings.setStopOnTaskRemoved(!stopOnTaskRemoved) },
                        )
                    }
                }

                // Landscape & In-Car Display Section
                if (showLandscapeFontScale) {
                    if (hasTopVisuals || hasPreferences) {
                        SettingsSectionDivider(title = stringResource(R.string.landscape_display_header))
                    }
                    SettingsRow(
                        icon = Icons.Rounded.FormatSize,
                        title = stringResource(R.string.landscape_font_size),
                        subtitle = landscapeFontScale.detail,
                    )
                    SegmentedControl(
                        options = LandscapeFontScale.entries.map { it.label },
                        selectedIndex = LandscapeFontScale.entries.indexOf(landscapeFontScale),
                        onSelect = { AppSettings.setLandscapeFontScale(LandscapeFontScale.entries[it]) },
                        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
                    )
                }

                // Advanced & Stats Section Divider
                val hasAdvanced = showSmartAlignment || showNerdStats
                if (hasAdvanced) {
                    if (hasTopVisuals || hasPreferences || showLandscapeFontScale) {
                        SettingsSectionDivider(title = stringResource(R.string.advanced_options))
                    }

                    if (showSmartAlignment) {
                        val smartAlignmentTitle = stringResource(R.string.smart_version_alignment)
                        SettingsRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = smartAlignmentTitle,
                            subtitle = stringResource(R.string.smart_version_alignment_subtitle),
                            trailing = {
                                IosSwitch(
                                    checked = smartVersionAlignment,
                                    onCheckedChange = AppSettings::setSmartVersionAlignment,
                                )
                            },
                            onClick = { AppSettings.setSmartVersionAlignment(!smartVersionAlignment) },
                        )
                    }

                    if (showNerdStats) {
                        val showNerdStatsTitle = stringResource(R.string.show_nerd_stats)
                        SettingsRow(
                            icon = Icons.Rounded.BarChart,
                            title = showNerdStatsTitle,
                            subtitle = stringResource(R.string.show_nerd_stats_subtitle),
                            trailing = {
                                IosSwitch(
                                    checked = nerdStats,
                                    onCheckedChange = AppSettings::setShowNerdStats,
                                )
                            },
                            onClick = { AppSettings.setShowNerdStats(!nerdStats) },
                        )
                    }
                }
            }
        }
    }
}

internal fun playerAnimationSpeedLabel(speed: Float): String {
    val rounded = (kotlin.math.round(speed * 10f) / 10f)
    return when {
        rounded <= 0.55f -> "0.5x · Slow"
        rounded in 0.95f..1.05f -> "1.0x · Default"
        rounded in 1.45f..1.55f -> "1.5x · Fast"
        rounded >= 1.95f -> "2.0x · Instant"
        else -> String.format(Locale.US, "%.1fx", rounded)
    }
}

private fun SponsorBlockCategory.titleRes(): Int = when (this) {
    SponsorBlockCategory.MUSIC_OFFTOPIC -> R.string.sponsor_block_cat_music_offtopic
    SponsorBlockCategory.SPONSOR -> R.string.sponsor_block_cat_sponsor
    SponsorBlockCategory.SELFPROMO -> R.string.sponsor_block_cat_selfpromo
    SponsorBlockCategory.INTERACTION -> R.string.sponsor_block_cat_interaction
    SponsorBlockCategory.INTRO -> R.string.sponsor_block_cat_intro
    SponsorBlockCategory.OUTRO -> R.string.sponsor_block_cat_outro
    SponsorBlockCategory.PREVIEW -> R.string.sponsor_block_cat_preview
    SponsorBlockCategory.FILLER -> R.string.sponsor_block_cat_filler
}

private fun SponsorBlockCategory.subtitleRes(): Int = when (this) {
    SponsorBlockCategory.MUSIC_OFFTOPIC -> R.string.sponsor_block_cat_music_offtopic_desc
    SponsorBlockCategory.SPONSOR -> R.string.sponsor_block_cat_sponsor_desc
    SponsorBlockCategory.SELFPROMO -> R.string.sponsor_block_cat_selfpromo_desc
    SponsorBlockCategory.INTERACTION -> R.string.sponsor_block_cat_interaction_desc
    SponsorBlockCategory.INTRO -> R.string.sponsor_block_cat_intro_desc
    SponsorBlockCategory.OUTRO -> R.string.sponsor_block_cat_outro_desc
    SponsorBlockCategory.PREVIEW -> R.string.sponsor_block_cat_preview_desc
    SponsorBlockCategory.FILLER -> R.string.sponsor_block_cat_filler_desc
}
