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
package com.music.bitchord.data.settings

import com.music.bitchord.data.sponsorblock.SponsorBlockCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsDefaultsTest {
    @Test
    fun defaultsKeepAuroraSilkMiniPlayerSamyWaveLiquidGlassAndLivePreviewsOnWithAmoledOff() {
        assertEquals(MiniPlayerTimelineStyle.AURORA_SILK, AppSettings.miniPlayerTimelineStyle.value)
        assertEquals(PlayerWaveStyle.SAMY_WAVE, AppSettings.playerWaveStyle.value)
        assertEquals(ProgressBarStyle.SAMY_WAVE, AppSettings.progressBarStyle.value)
        assertNull("Expected lock screen seekbar style to follow player by default", AppSettings.lockScreenSeekbarStyle.value)
        assertFalse("Expected AMOLED dark mode disabled by default", AppSettings.amoledDarkMode.value)
        assertTrue("Expected Liquid Glass enabled by default", AppSettings.liquidGlass.value)
        assertEquals(0.20f, AppSettings.liquidGlassIntensity.value, 0.0001f)
        assertFalse("Expected seasonal theme disabled", AppSettings.seasonalThemeEnabled.value)
        assertTrue("Expected Quick picks hidden by default", "Quick picks" in AppSettings.hiddenHomeShelves.value)
        assertTrue("Expected Settings live previews enabled by default", AppSettings.showSettingsLivePreviews.value)
        assertFalse("Expected offline lyrics disabled by default", AppSettings.downloadLyricsOffline.value)
        assertFalse("Expected offline lyrics never-ask flag false by default", AppSettings.neverAskDownloadLyricsOffline.value)
        assertFalse("Expected keepScreenOn false by default", AppSettings.keepScreenOn.value)
        assertEquals(KeepScreenOnDuration.FIVE_MINUTES, AppSettings.keepScreenOnDuration.value)
        assertFalse("Expected hideAiMusic false by default", AppSettings.hideAiMusic.value)
        assertEquals(0.8f, AppSettings.DEFAULT_PLAYER_ANIMATION_SPEED, 0.0001f)
        assertEquals(0.7f, AppSettings.DEFAULT_MINIPLAYER_ANIMATION_SPEED, 0.0001f)
        assertEquals(AppSettings.DEFAULT_PLAYER_ANIMATION_SPEED, AppSettings.playerAnimationSpeed.value, 0.0001f)
        assertEquals(AppSettings.DEFAULT_MINIPLAYER_ANIMATION_SPEED, AppSettings.miniplayerAnimationSpeed.value, 0.0001f)
        assertEquals(ReplayDurationFormat.MINUTES, AppSettings.replayDurationFormat.value)
        assertEquals(DownloadFormat.AUTO, AppSettings.downloadFormat.value)
        assertFalse("Expected SponsorBlock disabled by default", AppSettings.sponsorBlockEnabled.value)
        assertEquals(emptySet<SponsorBlockCategory>(), AppSettings.sponsorBlockCategories.value)
    }

    @Test
    fun sponsorBlockToggleAndCategoriesUpdateInMemoryWithoutPrefs() {
        val originalEnabled = AppSettings.sponsorBlockEnabled.value
        val originalCategories = AppSettings.sponsorBlockCategories.value
        try {
            AppSettings.setSponsorBlockEnabled(true)
            assertTrue(AppSettings.sponsorBlockEnabled.value)
            AppSettings.setSponsorBlockCategoryEnabled(SponsorBlockCategory.MUSIC_OFFTOPIC, true)
            AppSettings.setSponsorBlockCategoryEnabled(SponsorBlockCategory.SPONSOR, true)
            assertEquals(
                setOf(SponsorBlockCategory.MUSIC_OFFTOPIC, SponsorBlockCategory.SPONSOR),
                AppSettings.sponsorBlockCategories.value,
            )
            AppSettings.setSponsorBlockCategoryEnabled(SponsorBlockCategory.SPONSOR, false)
            assertEquals(setOf(SponsorBlockCategory.MUSIC_OFFTOPIC), AppSettings.sponsorBlockCategories.value)
        } finally {
            AppSettings.setSponsorBlockEnabled(originalEnabled)
            AppSettings.setSponsorBlockCategories(originalCategories)
        }
    }

    @Test
    fun downloadFormatUpdatesInMemoryWithoutPrefs() {
        val original = AppSettings.downloadFormat.value
        try {
            AppSettings.setDownloadFormat(DownloadFormat.M4A)
            assertEquals(DownloadFormat.M4A, AppSettings.downloadFormat.value)
            AppSettings.setDownloadFormat(DownloadFormat.MP3)
            assertEquals(DownloadFormat.MP3, AppSettings.downloadFormat.value)
            AppSettings.setDownloadFormat(DownloadFormat.AUTO)
            assertEquals(DownloadFormat.AUTO, AppSettings.downloadFormat.value)
        } finally {
            AppSettings.setDownloadFormat(original)
        }
    }

    @Test
    fun colorOsAndOneUiSeekbarStylesRoundTripAndOverrideLockScreen() {
        assertEquals(ProgressBarStyle.COLOR_OS, ProgressBarStyle.fromStorage("color_os"))
        assertEquals(ProgressBarStyle.ONE_UI, ProgressBarStyle.fromStorage("one_ui"))
        assertEquals(PlayerWaveStyle.COLOR_OS, ProgressBarStyle.COLOR_OS.toPlayerWaveStyle())
        assertEquals(PlayerWaveStyle.ONE_UI, ProgressBarStyle.ONE_UI.toPlayerWaveStyle())
        assertEquals(ProgressBarStyle.COLOR_OS, ProgressBarStyle.fromPlayerWaveStyle(PlayerWaveStyle.COLOR_OS))
        assertEquals(ProgressBarStyle.ONE_UI, ProgressBarStyle.fromPlayerWaveStyle(PlayerWaveStyle.ONE_UI))

        val original = AppSettings.lockScreenSeekbarStyle.value
        try {
            AppSettings.setLockScreenSeekbarStyle(ProgressBarStyle.COLOR_OS)
            assertEquals(ProgressBarStyle.COLOR_OS, AppSettings.lockScreenSeekbarStyle.value)
            AppSettings.setLockScreenSeekbarStyle(ProgressBarStyle.ONE_UI)
            assertEquals(ProgressBarStyle.ONE_UI, AppSettings.lockScreenSeekbarStyle.value)
            AppSettings.setLockScreenSeekbarStyle(null)
            assertNull(AppSettings.lockScreenSeekbarStyle.value)
        } finally {
            AppSettings.setLockScreenSeekbarStyle(original)
        }
    }

    @Test
    fun replayDurationFormatUpdatesInMemoryWithoutPrefs() {
        val original = AppSettings.replayDurationFormat.value
        try {
            AppSettings.setReplayDurationFormat(ReplayDurationFormat.HOURS_AND_MINUTES)
            assertEquals(ReplayDurationFormat.HOURS_AND_MINUTES, AppSettings.replayDurationFormat.value)
            AppSettings.setReplayDurationFormat(ReplayDurationFormat.MINUTES)
            assertEquals(ReplayDurationFormat.MINUTES, AppSettings.replayDurationFormat.value)
        } finally {
            AppSettings.setReplayDurationFormat(original)
        }
    }

    @Test
    fun miniplayerAndPlayerAnimationSpeedsAreIndependentAndClamped() {
        val originalPlayer = AppSettings.playerAnimationSpeed.value
        val originalMini = AppSettings.miniplayerAnimationSpeed.value
        try {
            AppSettings.setPlayerAnimationSpeed(1.6f)
            AppSettings.setMiniplayerAnimationSpeed(0.7f)
            assertEquals(1.6f, AppSettings.playerAnimationSpeed.value, 0.001f)
            assertEquals(0.7f, AppSettings.miniplayerAnimationSpeed.value, 0.001f)

            AppSettings.setMiniplayerAnimationSpeed(9.9f)
            assertEquals(AppSettings.MAX_MINIPLAYER_ANIMATION_SPEED, AppSettings.miniplayerAnimationSpeed.value, 0.001f)
            assertEquals(1.6f, AppSettings.playerAnimationSpeed.value, 0.001f)

            AppSettings.setMiniplayerAnimationSpeed(0.1f)
            assertEquals(AppSettings.MIN_MINIPLAYER_ANIMATION_SPEED, AppSettings.miniplayerAnimationSpeed.value, 0.001f)
        } finally {
            AppSettings.setPlayerAnimationSpeed(originalPlayer)
            AppSettings.setMiniplayerAnimationSpeed(originalMini)
        }
    }
}
