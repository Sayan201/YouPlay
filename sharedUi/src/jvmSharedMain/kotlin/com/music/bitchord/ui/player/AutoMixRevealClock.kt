/*
 * Ported from Laya (https://github.com/impin2rex/Laya) / BitChord.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import com.music.bitchord.playback.AutoMixVisualFeed
import com.music.bitchord.playback.AutoMixVisualPhase
import com.music.bitchord.playback.AutoMixVisualState
import com.music.bitchord.playback.autoMixClockNanos
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A display-frame clock for the AutoMix reveal. Readers of [progress] in a draw or layer scope
 * are invalidated on every frame while a reveal window is running, carrying the engine's sample
 * forward on [autoMixClockNanos]. Main thread only.
 */
internal object AutoMixRevealClock {
    private val frame = mutableLongStateOf(0L)
    private var shownGeneration = Long.MIN_VALUE
    private var shown = 0f

    fun progress(state: AutoMixVisualState?, sampled: Float): Float {
        val ticking = frame.longValue != 0L
        if (!ticking || state == null || !state.mixActive || state.artworkWindow == null) return sampled
        val at = maxOf(sampled, state.artworkProgressAt(autoMixClockNanos()))
        if (state.generation != shownGeneration) {
            shownGeneration = state.generation
            shown = 0f
        }
        shown = maxOf(shown, at)
        return shown
    }

    fun revealing(state: AutoMixVisualState?): Boolean =
        state != null && state.phase == AutoMixVisualPhase.MIXING && state.artworkWindow != null &&
            state.artworkProgress < 1f

    suspend fun tick() {
        while (true) withFrameNanos { frame.longValue = it }
    }
}

/** Run the reveal's frame clock while a window is open. No recomposition per sample. */
@Composable
internal fun AutoMixRevealClockEffect() {
    LaunchedEffect(Unit) {
        AutoMixVisualFeed.state.map { AutoMixRevealClock.revealing(it) }.distinctUntilChanged().collectLatest { running ->
            if (running) AutoMixRevealClock.tick()
        }
    }
}
