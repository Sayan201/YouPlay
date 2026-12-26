/*
 * Ported from TeamBitChord/BitChord v1.12 (https://github.com/TeamBitChord/BitChord)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.ImageRequest
import coil3.size.Precision
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.close_lyrics
import com.music.bitchord.sharedui.resources.ic_player_next
import com.music.bitchord.sharedui.resources.ic_player_pause
import com.music.bitchord.sharedui.resources.ic_player_play
import com.music.bitchord.sharedui.resources.ic_player_previous
import com.music.bitchord.sharedui.resources.like
import com.music.bitchord.sharedui.resources.open_lyrics
import com.music.bitchord.sharedui.resources.pause
import com.music.bitchord.sharedui.resources.play
import com.music.bitchord.sharedui.resources.remove_from_liked
import com.music.bitchord.sharedui.resources.widget_next
import com.music.bitchord.sharedui.resources.widget_previous
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import java.util.Locale

/** Re-exported ink token for lock screen chrome drawn outside `:sharedUi`. */
val LockScreenVibrantChromeInk: Color = VibrantChromeInk

/** Re-exported colour-dodge modifier for lock screen chrome drawn outside `:sharedUi`. */
fun Modifier.lockScreenVibrantChrome(enabled: Boolean): Modifier = vibrantChrome(enabled)

/** Public wrapper around the shared Canvas lookup for the lock screen player. */
@Composable
fun rememberLockScreenCanvasArtwork(song: Song, enabled: Boolean = true): CanvasArtwork? =
    rememberCanvasArtwork(song, enabled)

/**
 * The lock screen card's contents, using YouPlay's own credits marquee, thin
 * scrubber, transport glyphs, heart toggle, lyrics toggle, and additive/dodge
 * chrome blending.
 */
@Composable
fun LockScreenNowPlaying(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    swipe: LockScreenTrackSwipe,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalPlayerChrome provides true) {
        Column(modifier.fillMaxWidth()) {
            AnimatedContent(
                targetState = song,
                contentKey = { it.videoId },
                transitionSpec = {
                    val dir = if (swipe.lastDirection >= 0) 1 else -1
                    (slideInHorizontally(tween(240)) { it * dir / 3 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(tween(200)) { -it * dir / 3 } + fadeOut(tween(150)))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = swipe.dragOffset }
                    .additiveChrome(true),
                label = "lockCredits",
            ) { infoSong ->
                LockCredits(infoSong)
            }
            Spacer(Modifier.height(10.dp))
            LockScrubber(positionMs = positionMs, durationMs = durationMs, onSeek = onSeek)
            Spacer(Modifier.height(4.dp))
            LockTransport(
                isPlaying = isPlaying,
                isLoading = isLoading,
                liked = liked,
                canLike = canLike,
                hasNext = hasNext,
                onToggleLike = onToggleLike,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                lyricsOpen = lyricsOpen,
                onToggleLyrics = onToggleLyrics,
            )
        }
    }
}

@Composable
private fun LockCredits(song: Song) {
    var titleOverflowing by remember(song.videoId) { mutableStateOf(false) }
    val artistColor = chromeWhite(0.55f)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MarqueeText(
            text = song.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = LOCK_CREDIT_SIZE),
            color = Color.White,
            leading = if (song.isExplicit == true) {
                { ExplicitBadge(color = artistColor) }
            } else {
                null
            },
            onOverflowChange = { titleOverflowing = it },
        )
        MarqueeText(
            text = song.artist,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.W500, fontSize = LOCK_CREDIT_SIZE),
            color = artistColor,
            startDelayMillis = if (titleOverflowing) 1200L else 0L,
        )
    }
}

private val LOCK_CREDIT_SIZE = 18.sp

@Composable
private fun LockScrubber(positionMs: () -> Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(0L)
    val played = scrub?.let { (it * duration).toLong() } ?: positionMs().coerceIn(0L, duration)
    val fraction = scrub ?: if (duration > 0) played.toFloat() / duration else 0f
    val timeStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val timeColor = Color.White.copy(alpha = 0.72f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = lockTime(played),
            style = timeStyle,
            color = timeColor,
            modifier = Modifier.widthIn(min = 36.dp).additiveChrome(true),
        )
        ThinSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.takeIf { duration > 0 }?.let { onSeek((it * duration).toLong()) }
                scrub = null
            },
            idleHeight = 6.dp,
            activeHeight = 11.dp,
            activeColor = Color.White.copy(alpha = 0.92f),
            inactiveColor = Color.White.copy(alpha = 0.26f),
            markerColor = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(
            text = "-" + lockTime((duration - played).coerceAtLeast(0L)),
            style = timeStyle.copy(textAlign = TextAlign.End),
            color = timeColor,
            modifier = Modifier.widthIn(min = 40.dp).additiveChrome(true),
        )
    }
}

private fun lockTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
}

@Composable
private fun LockTransport(
    isPlaying: Boolean,
    isLoading: Boolean,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canLike) {
            LockIconGlyph(
                icon = if (liked) BitChordIcons.HeartFilled else BitChordIcons.Heart,
                contentDescription = stringResource(if (liked) Res.string.remove_from_liked else Res.string.like),
                onClick = onToggleLike,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                iconSize = 24.dp,
                highlighted = liked,
            )
        } else {
            Spacer(Modifier.size(34.dp))
        }
        LockDrawableGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            onClick = onPrevious,
            haptic = Haptic.SkipPrevious,
        )
        if (isLoading && !isPlaying) {
            Box(Modifier.size(LOCK_TOUCH_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            LockDrawableGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = LOCK_PLAY_SIZE,
                touchSize = LOCK_TOUCH_SIZE,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
            )
        }
        LockDrawableGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            onClick = onNext,
            enabled = hasNext,
            haptic = Haptic.SkipNext,
        )
        LockIconGlyph(
            icon = BitChordIcons.LyricsQuote,
            contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
            onClick = onToggleLyrics,
            highlighted = lyricsOpen,
            iconSize = 22.dp,
        )
    }
}

@Composable
private fun LockDrawableGlyph(
    icon: DrawableResource,
    contentDescription: String,
    size: Dp,
    touchSize: Dp,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = Color.White),
                onClick = {
                    haptics.play(haptic)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (enabled) 0.94f else 0.35f),
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun LockIconGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    haptic: Haptic = Haptic.Tap,
    iconSize: Dp = 22.dp,
    highlighted: Boolean = false,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = Color.White),
                onClick = {
                    haptics.play(haptic)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (highlighted) Color.White else VibrantChromeInk,
            modifier = Modifier
                .size(iconSize)
                .vibrantChrome(!highlighted),
        )
    }
}

/** Sideways swipe state for skipping tracks directly from the lock screen player. */
@Stable
class LockScreenTrackSwipe internal constructor() {
    internal var dragOffset by mutableFloatStateOf(0f)
    internal var lastDirection by mutableIntStateOf(1)
}

@Composable
fun rememberLockScreenTrackSwipe(song: Song): LockScreenTrackSwipe =
    remember { LockScreenTrackSwipe() }

@Composable
fun Modifier.lockScreenTrackSwipe(
    swipe: LockScreenTrackSwipe,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
): Modifier {
    val haptics = rememberHaptics()
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val currentHasPrevious by rememberUpdatedState(hasPrevious)
    val currentHasNext by rememberUpdatedState(hasNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentOnNext by rememberUpdatedState(onNext)
    return pointerInput(swipe) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { swipe.dragOffset = 0f },
            onDragEnd = {
                when {
                    total <= -threshold && currentHasNext -> {
                        swipe.lastDirection = 1
                        haptics.play(Haptic.SkipNext)
                        currentOnNext()
                    }
                    total >= threshold && currentHasPrevious -> {
                        swipe.lastDirection = -1
                        haptics.play(Haptic.SkipPrevious)
                        currentOnPrevious()
                    }
                }
                swipe.dragOffset = 0f
            },
            onHorizontalDrag = { change, delta ->
                change.consume()
                total += delta
                swipe.dragOffset = (total * 0.25f).coerceIn(-64f, 64f)
            },
        )
    }
}

/** Picks the best Canvas rendition for the lock screen width (portrait when available). */
fun CanvasArtwork.lockScreenRendition(windowWidth: Dp): CanvasArtwork {
    val tall = portraitUrl?.takeIf { it.isNotBlank() }
    return if (tall != null && playerFillsWindow(windowWidth)) copy(url = tall) else this
}

/** Shared artwork request so Coil hits the main player's memory cache without a second decode. */
fun lockScreenCoverRequest(context: Context, artworkUrl: String?): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(artworkUrl.artworkAt(PLAYER_ART_PX))
        .size(PLAYER_ART_PX)
        .precision(Precision.INEXACT)

/** Shared synced lyrics panel wired to the lock screen player's playhead and offset. */
@Composable
fun LockScreenLyrics(
    lines: List<LyricLine>?,
    trackKey: String,
    looking: Boolean,
    position: PlaybackPosition,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playhead = rememberLyricPlayhead(position)
    val offsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    LyricsPanel(
        lines = lines.orEmpty(),
        trackKey = trackKey,
        playhead = playhead,
        looking = looking,
        isPlaying = isPlaying && position.advancing,
        onSeekToLine = { onSeek(adjustedLyricsSeekTarget(it, offsetMs)) },
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        modifier = modifier,
    )
}

private val LOCK_SKIP_SIZE = 37.dp
private val LOCK_PLAY_SIZE = 52.dp
private val LOCK_TOUCH_SIZE = 56.dp
