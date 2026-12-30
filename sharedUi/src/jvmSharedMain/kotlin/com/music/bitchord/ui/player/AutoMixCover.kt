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

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.Image as CoilImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Scale
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.entryIdentityAt
import com.music.bitchord.playback.AutoMixArtworkGate
import com.music.bitchord.playback.AutoMixArtworkTuning
import com.music.bitchord.playback.AutoMixVisualFeed
import com.music.bitchord.playback.AutoMixVisualPhase
import com.music.bitchord.playback.AutoMixVisualState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/*
 * AutoMix's organic artwork transition: as two songs mix, the full-player sleeve dissolves from
 * the outgoing cover to the incoming cover through a noise-masked blur-to-sharp reveal timed off
 * the audio engine's clock (see [AutoMixVisualFeed]). Outside an active AutoMix blend, the
 * existing AsyncImage renders unchanged.
 */

internal class DecodedAutoMixCover(
    val image: CoilImage,
    val cacheKey: MemoryCache.Key?,
    val painter: Painter? = null,
)

internal fun SuccessResult.decodedAutoMixCover(painter: Painter? = null): DecodedAutoMixCover =
    DecodedAutoMixCover(image, memoryCacheKey, painter)

internal object AutoMixPreparedCover {
    private var latest: Pair<Long, DecodedAutoMixCover>? = null
    var fullPrefetched: Long? = null

    fun retain(generation: Long, result: SuccessResult) {
        latest = generation to result.decodedAutoMixCover()
    }

    fun forGeneration(generation: Long): DecodedAutoMixCover? =
        latest?.takeIf { it.first == generation }?.second
}

internal fun coverOccurrence(song: Song, queue: List<Song>, index: Int): QueueEntryIdentity? {
    val current = queue.getOrNull(index) ?: return null
    if (current.videoId != song.videoId || current.queueEntryId != song.queueEntryId) return null
    return queue.entryIdentityAt(index)
}

private fun incomingArtworkUrl(state: AutoMixVisualState, queue: List<Song>): String? {
    val index = state.incoming.armedIndex
    val song = queue.getOrNull(index)?.takeIf { queue.entryIdentityAt(index) == state.incoming.identity }
    return song?.thumbnailUrl ?: state.incoming.artworkUrl
}

@Composable
internal fun AutoMixArtworkPrefetchEffect(
    queue: List<Song>,
    gate: AutoMixArtworkGate,
    artPx: Int,
) {
    val context = LocalPlatformContext.current
    val currentQueue by rememberUpdatedState(queue)
    LaunchedEffect(context, gate, artPx) {
        if (!gate.enabled) return@LaunchedEffect
        AutoMixVisualFeed.state
            .map { state -> state?.takeIf { it.phase == AutoMixVisualPhase.ARMED && gate.allows(it.generation) } }
            .distinctUntilChanged { a, b -> a?.generation == b?.generation }
            .collectLatest { state ->
                state ?: return@collectLatest
                if (AutoMixPreparedCover.fullPrefetched == state.generation) return@collectLatest
                val url = incomingArtworkUrl(state, currentQueue) ?: return@collectLatest
                try {
                    prefetchAutoMixCover(context, url, state.generation, artPx)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A cover that will not decode falls back cleanly to a plain swap.
                }
            }
    }
}

private suspend fun prefetchAutoMixCover(
    context: PlatformContext,
    url: String,
    generation: Long,
    artPx: Int,
) {
    val loader = SingletonImageLoader.get(context)
    val result = loader.execute(
        ImageRequest.Builder(context)
            .data(url.artworkAt(artPx))
            .size(artPx)
            .scale(Scale.FILL)
            .precision(Precision.INEXACT)
            .build(),
    )
    if (result is SuccessResult && AutoMixVisualFeed.pending(generation)?.phase == AutoMixVisualPhase.ARMED) {
        AutoMixPreparedCover.retain(generation, result)
        AutoMixPreparedCover.fullPrefetched = generation
    }
}

internal class AutoMixCoverState(
    private val preparedIncoming: (Long) -> DecodedAutoMixCover? = AutoMixPreparedCover::forGeneration,
) {
    private class PairFrames(
        val generation: Long,
        val outgoing: QueueEntryIdentity,
        val incoming: QueueEntryIdentity,
        val frames: AutoMixCoverFrames,
    )

    private var current: QueueEntryIdentity? = null
    private var currentArt: PlayerArtwork? = null
    private var armedArt: PlayerArtwork? = null
    private var armedCover: DecodedAutoMixCover? = null
    private var armedGeneration: Long? = null
    private var seenMix: Long? = null
    private var frozen: PairFrames? = null
    private var active by mutableStateOf<PairFrames?>(null)
    private var promoted by mutableStateOf<Pair<QueueEntryIdentity, AutoMixCoverFrames>?>(null)
    private var progress by mutableFloatStateOf(0f)
    private var latest: AutoMixVisualState? = null

    fun bind(occurrence: QueueEntryIdentity?, art: PlayerArtwork?, visual: AutoMixVisualState?) {
        if (current != occurrence) {
            if (visual?.mixActive == true && visual.outgoing.identity == current && visual.incoming.identity == occurrence &&
                seenMix != visual.generation
            ) {
                armedGeneration = visual.generation
                armedArt = currentArt
                armedCover = promoted?.takeIf { it.first == current }?.second?.base
            }
            if (promoted?.first == current) promoted = null
        }
        current = occurrence
        currentArt = art
        if (visual?.phase == AutoMixVisualPhase.ARMED && visual.outgoing.identity == current) {
            armedGeneration = visual.generation
            armedArt = art
            armedCover = promoted?.takeIf { it.first == current }?.second?.base
        }
    }

    fun update(visual: AutoMixVisualState?, gate: AutoMixArtworkGate = AutoMixArtworkGate()) {
        latest = visual
        if (visual == null || visual.phase == AutoMixVisualPhase.CANCELLED || !gate.allows(visual.generation)) {
            if (visual != null) seenMix = visual.generation
            val pair = active
            if (pair != null && visual?.generation == pair.generation) {
                val selection = current
                if (selection != null) pair.selectedFrames(selection)?.let { promoted = selection to it }
            }
            active = null
            frozen = null
            armedArt = null
            armedCover = null
            armedGeneration = null
            return
        }
        when (visual.phase) {
            AutoMixVisualPhase.ARMED -> {
                active = null
                frozen = null
                armedGeneration = visual.generation
                armedArt = currentArt.takeIf { visual.outgoing.identity == current }
                armedCover = promoted?.takeIf { it.first == visual.outgoing.identity }?.second?.base
            }
            AutoMixVisualPhase.MIXING -> {
                if (seenMix != visual.generation) {
                    seenMix = visual.generation
                    val outgoing = promoted?.takeIf { it.first == visual.outgoing.identity }?.second?.base
                        ?: armedCover.takeIf { armedGeneration == visual.generation }
                        ?: (armedArt.takeIf { armedGeneration == visual.generation }
                            ?: currentArt.takeIf { visual.outgoing.identity == current })
                            ?.decodedCoverBefore(visual.generation)
                    val incoming = preparedIncoming(visual.generation)
                    frozen = if (outgoing != null && incoming != null && visual.artworkProgress < 1f) {
                        PairFrames(
                            visual.generation, visual.outgoing.identity, visual.incoming.identity,
                            AutoMixCoverFrames(outgoing, incoming, visual.generation) {
                                AutoMixRevealClock.progress(latest?.takeIf { it.generation == visual.generation }, progress)
                            },
                        )
                    } else null
                    armedArt = null
                    armedCover = null
                }
                if (visual.swapSeconds != null && visual.artworkWindow == null) frozen = null
                val pair = frozen
                progress = visual.artworkProgress
                if (pair != null && visual.artworkWindow != null && visual.artworkProgress >= 1f) {
                    promote(pair)
                } else {
                    active = pair
                }
            }
            AutoMixVisualPhase.COMPLETED -> {
                seenMix = visual.generation
                frozen?.takeIf { it.generation == visual.generation && visual.artworkWindow != null }
                    ?.let(::promote)
                active = null
                frozen = null
                armedArt = null
                armedCover = null
            }
            AutoMixVisualPhase.CANCELLED -> Unit
        }
    }

    private fun promote(pair: PairFrames) {
        val incoming = pair.frames.incoming ?: return
        promoted = pair.incoming to AutoMixCoverFrames(incoming)
        active = null
        frozen = null
    }

    private fun PairFrames.selectedFrames(occurrence: QueueEntryIdentity?): AutoMixCoverFrames? =
        when (occurrence) {
            outgoing -> AutoMixCoverFrames(frames.base)
            incoming -> frames.incoming?.let { AutoMixCoverFrames(it) }
            else -> null
        }

    fun framesFor(occurrence: QueueEntryIdentity?, gate: AutoMixArtworkGate = AutoMixArtworkGate()): AutoMixCoverFrames? {
        val pair = active
        if (pair != null && (occurrence == pair.outgoing || occurrence == pair.incoming)) {
            return if (gate.allows(pair.generation)) pair.frames else pair.selectedFrames(occurrence)
        }
        return promoted?.takeIf { it.first == occurrence }?.second
    }
}

@Composable
internal fun rememberAutoMixCover(
    occurrence: QueueEntryIdentity?,
    art: PlayerArtwork,
    gate: AutoMixArtworkGate,
    queue: List<Song>,
    artPx: Int,
): AutoMixCoverState {
    val feed = AutoMixVisualFeed.state
    val cover = remember { AutoMixCoverState() }
    SideEffect { cover.bind(occurrence, art, feed.value?.takeIf { gate.allows(it.generation) }) }
    LaunchedEffect(cover, gate) { feed.collect { cover.update(it, gate) } }
    AutoMixRevealClockEffect()
    AutoMixArtworkPrefetchEffect(queue, gate, artPx)
    return cover
}

private fun AutoMixVisualState.dissolves(gate: AutoMixArtworkGate): Boolean =
    gate.allows(generation) && mixActive && !(swapSeconds != null && artworkWindow == null)

/**
 * Whether [entry]'s Canvas video should step aside for the AutoMix still dissolve until the
 * reveal lands.
 */
@Composable
internal fun rememberAutoMixCanvasHold(entry: QueueEntryIdentity?, gate: AutoMixArtworkGate): Boolean {
    val feed = AutoMixVisualFeed.state
    val hold by remember(entry, gate) {
        feed.map { state ->
            state != null && state.dissolves(gate) && state.artworkProgress < 1f &&
                (entry == state.outgoing.identity || entry == state.incoming.identity)
        }.distinctUntilChanged()
    }.collectAsState(false)
    return hold
}

internal class AutoMixCoverFrames(
    val base: DecodedAutoMixCover,
    val incoming: DecodedAutoMixCover? = null,
    val generation: Long = 0L,
    val progress: () -> Float = { 0f },
)

@Composable
internal fun AutoMixIncomingStill(
    result: DecodedAutoMixCover,
    eased: () -> Float,
    generation: Long,
    blur: Boolean = true,
) {
    val appReduced = PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemMotion = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reducedMotion = remember(appReduced, systemMotion) { { appReduced.value || systemMotion?.scaleFactor == 0f } }
    val soft = if (blur && !blurEffectSupported) {
        val context = LocalPlatformContext.current
        remember(result.image, context) {
            softCoverOf(softwareDrawable(result.image).asPainter(context))
        }
    } else null
    DecodedCover(
        result,
        Modifier.fillMaxSize().then(autoMixIncomingReveal(eased, reducedMotion, generation, blur, soft)),
    )
}

@Composable
internal fun DecodedCover(result: DecodedAutoMixCover, modifier: Modifier) {
    val context = LocalPlatformContext.current
    val painter = result.painter ?: remember(result.image, context) { result.image.asPainter(context) }
    Image(painter, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

/** The player's sleeve during an active AutoMix blend, or the ordinary cover otherwise. */
@Composable
internal fun AutoMixPlayerCover(
    frames: AutoMixCoverFrames,
    modifier: Modifier,
) {
    val incoming = frames.incoming
    Box(modifier) {
        DecodedCover(frames.base, Modifier.fillMaxSize())
        if (incoming != null) {
            val eased = remember(frames) { { AutoMixArtworkTuning.revealProgress(frames.progress()) } }
            AutoMixIncomingStill(incoming, eased, frames.generation, blur = true)
        }
    }
}
