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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.screens.RowDivider
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.SettingsSearchEmpty
import com.music.bitchord.ui.screens.SettingsSubPageHeader
import com.music.bitchord.ui.screens.matchesSearch

/**
 * Home feed & recommendation algorithm picker.
 *
 * One choice, two mutually exclusive feeds: YouTube Music's home shelves and
 * Up Next radio, or Spotify's home shelves with the canvas backdrop and
 * Autoplay. Bound to [AppSettings.ytmAlgorithmEnabled].
 */
@Composable
fun AlgorithmSection(
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    initialSearchQuery: String = "",
    modifier: Modifier = Modifier,
) {
    val ytmAlgorithmEnabled by AppSettings.ytmAlgorithmEnabled.collectAsStateWithLifecycle()
    var searchQuery by remember(initialSearchQuery) { mutableStateOf(initialSearchQuery) }
    val scrollState = rememberScrollState()

    val showYoutube = matchesSearch(
        searchQuery,
        stringResource(R.string.algorithm_youtube_option),
        stringResource(R.string.algorithm_youtube_option_desc),
        "youtube", "youtube music", "ytm", "home", "home page", "feed",
        "algorithm", "recommendations", "shelves", "radio", "up next",
    )
    val showSpotify = matchesSearch(
        searchQuery,
        stringResource(R.string.algorithm_spotify_option),
        stringResource(R.string.algorithm_spotify_option_desc),
        "spotify", "home", "home page", "feed",
        "algorithm", "recommendations", "shelves", "canvas", "autoplay",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(contentPadding),
    ) {
        SettingsSubPageHeader(
            title = stringResource(R.string.settings_algorithm),
            onBack = onBack,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            scrollState = scrollState,
        )

        if (searchQuery.isNotBlank() && !showYoutube && !showSpotify) {
            SettingsSearchEmpty(query = searchQuery)
        } else {
            SettingsGroup(header = null, topSpacing = 14.dp) {
                if (showYoutube) {
                    SettingsRow(
                        icon = Icons.Rounded.SmartDisplay,
                        title = stringResource(R.string.algorithm_youtube_option),
                        subtitle = stringResource(R.string.algorithm_youtube_option_desc),
                        trailing = {
                            AlgorithmRadioMark(selected = ytmAlgorithmEnabled)
                        },
                        modifier = Modifier.selectable(
                            selected = ytmAlgorithmEnabled,
                            role = Role.RadioButton,
                            onClick = { AppSettings.setYtmAlgorithmEnabled(true) },
                        ),
                    )
                }

                if (showYoutube && showSpotify) RowDivider()

                if (showSpotify) {
                    SettingsRow(
                        icon = Icons.Rounded.MusicNote,
                        title = stringResource(R.string.algorithm_spotify_option),
                        subtitle = stringResource(R.string.algorithm_spotify_option_desc),
                        trailing = {
                            AlgorithmRadioMark(selected = !ytmAlgorithmEnabled)
                        },
                        modifier = Modifier.selectable(
                            selected = !ytmAlgorithmEnabled,
                            role = Role.RadioButton,
                            onClick = { AppSettings.setYtmAlgorithmEnabled(false) },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlgorithmRadioMark(selected: Boolean) {
    Icon(
        imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}
