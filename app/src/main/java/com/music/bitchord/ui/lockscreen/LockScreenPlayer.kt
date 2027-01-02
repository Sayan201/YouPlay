package com.music.bitchord.ui.lockscreen

import android.app.PendingIntent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import com.music.bitchord.ui.player.lockScreenCoverRequest
import com.music.bitchord.ui.player.lockScreenRendition
import androidx.compose.ui.geometry.Size
import kotlin.math.ceil
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.graphics.asComposePath
import android.graphics.Typeface
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithCache
import com.music.bitchord.ui.player.rememberLockScreenTrackSwipe
import com.music.bitchord.ui.player.LockScreenTrackSwipe
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import kotlin.math.roundToInt
import com.music.bitchord.ui.player.lockScreenVibrantChrome
import com.music.bitchord.ui.player.LockScreenVibrantChromeInk
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.foundation.Canvas
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.music.bitchord.ui.player.LockScreenLyrics
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.EmbeddedLyrics
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.material3.MaterialTheme
import com.music.bitchord.ui.player.additiveChrome
import com.music.bitchord.ui.player.LockScreenNowPlaying
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import coil3.compose.AsyncImage
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Notifications
import com.music.bitchord.R
import com.music.bitchord.BitChordApplication
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.canvas.CanvasSource
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ProgressBarStyle
import com.music.bitchord.playback.ACTION_TOGGLE_FAVORITE
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.ui.components.CastDialog
import com.music.bitchord.ui.components.LocalAppBackdrop
import com.music.bitchord.ui.components.LocalAppHazeState
import com.music.bitchord.ui.components.LocalPlayerOverlayBackdrop
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.backdrop.drawBackdrop
import com.music.bitchord.ui.components.backdrop.effects.blur
import com.music.bitchord.ui.components.backdrop.effects.colorControls
import com.music.bitchord.ui.components.backdrop.effects.lens
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.highlight.HighlightStyle
import com.music.bitchord.ui.components.glass.LocalGlassLight
import com.music.bitchord.ui.components.glass.rememberGlassLight
import com.music.bitchord.ui.components.glass.specularRim
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.graphics.FADE_CURVE_STOPS
import com.music.bitchord.ui.graphics.smootherStep
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.player.CanvasContentMode
import com.music.bitchord.ui.player.FullArtworkBlurBackdrop
import com.music.bitchord.ui.player.LockScreenAudioOutputSheet
import com.music.bitchord.ui.player.MeshPalette
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.rememberArtworkColors
import com.music.bitchord.ui.player.rememberLockScreenCanvasArtwork
import com.music.bitchord.ui.player.rememberFullArtworkBlurImage
import androidx.compose.runtime.CompositionLocalProvider
import dev.chrisbanes.haze.HazeSourceSelection
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeBlurStyleScope
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.hazeSource
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How much of the sleeve's height melts into the blurred cover below it — the main player's hero fade. */
private const val ART_FADE_FRACTION = 0.42f

/** How much of the sleeve's height melts into the blurred cover above it. */
private const val ART_TOP_FADE_FRACTION = 0.2f

/**
 * Where the sleeve's centre sits: halfway between the top of the screen and
 * the top of the card, so it fills the space above the player rather than the
 * screen as a whole. [cardTop] is 0 until the card has been laid out, and the
 * sleeve then sits on the screen's centre line.
 */
private fun artTop(cardTop: Dp, screen: Dp, art: Dp): Dp {
    val centre = if (cardTop > 0.dp) cardTop / 2 else screen / 2
    return (centre - art / 2).coerceIn(0.dp, (screen - art).coerceAtLeast(0.dp))
}

/** The lyrics' inset from the screen's sides, as in the main player's column. */
private val LYRICS_SIDE_PADDING = 26.dp

/** How far the lyrics take to dissolve, under the status bar and into the card. */
private val LYRICS_FADE_TOP = 120.dp
private val LYRICS_FADE_BOTTOM = 80.dp

/** How often a playing motion cover hands a frame to the backdrop, so its colour follows the clip. */
private const val LIVE_BACKDROP_REFRESH_MS = 100L

/** The longest edge of those frames: nothing finer survives the blur. */
private const val LIVE_BACKDROP_CAPTURE_PX = 64

/** The share of a lift the swipe has to cover before letting go unlocks. */
private val UNLOCK_DISTANCE = 80.dp

/** A flick upward this fast unlocks however short it was, in dp per second. */
private const val UNLOCK_FLING_DP_S = 650f

private val CardShape = RoundedCornerShape(32.dp)
private const val DOCK_GLASS_SCALE = 0.35f

/**
 * The lock screen player: a clock over the full-bleed sleeve, the media card
 * near the foot of the screen, the flashlight and camera either side below it
 * and a home indicator to swipe up from.
 *
 * The sleeve is the main player's: a still cover full-width from the top edge,
 * melting into its own pre-blurred copy below and blurred again under the
 * status bar and clock; a motion cover the same, in the portrait rendition
 * where the provider has one; a Spotify Canvas across the whole screen, the
 * blur then at both ends.
 */
@Composable
internal fun LockScreenPlayer(
    /** Bumps each time an unlock that was asked for is called off. */
    unlockCancels: Int,
    onUnlock: () -> Unit,
    /** The flashlight and camera buttons are wanted at all. */
    quickActions: Boolean,
    torchAvailable: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onOpenApp: () -> Unit,
    onOpenNotification: (PendingIntent) -> Unit = {},
) {
    val largeClock by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val showNotifications by AppSettings.lockScreenNotifications.collectAsStateWithLifecycle()
    val notifications by LockScreenNotifications.items.collectAsStateWithLifecycle()
    val listenerConnected by LockScreenNotifications.connected.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val hasNotifAccess = remember(showNotifications) { LockScreenNotifications.hasAccess(context) }
    LaunchedEffect(showNotifications, hasNotifAccess, listenerConnected) {
        if (!showNotifications || !hasNotifAccess || listenerConnected) return@LaunchedEffect
        val waitMs = LockScreenNotifications.ensureBound(context)
        if (waitMs > 0L) {
            kotlinx.coroutines.delay(waitMs)
            LockScreenNotifications.ensureBound(context)
        }
    }
    val visibleNotifications = if (showNotifications && hasNotifAccess) {
        notifications
    } else {
        emptyList()
    }
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val song = player.song

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val lift = remember { Animatable(0f) }
    val unlockPx = with(density) { UNLOCK_DISTANCE.toPx() }
    var unlocking by remember { mutableStateOf(false) }
    // The card's top edge, in the sleeve's own coordinates: the sleeve centres
    // in the space above it.
    var cardTop by remember { mutableStateOf(0.dp) }
    // Kept for the rest of the session, so lyrics opened on one lock are
    // still up on the next.
    var lyricsOpen by remember { mutableStateOf(LockScreenController.lyricsOpen) }
    var audioOutputOpen by remember { mutableStateOf(false) }
    var castOpen by remember { mutableStateOf(false) }
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val lockScreenSeekbarStyle by AppSettings.lockScreenSeekbarStyle.collectAsStateWithLifecycle()
    val playerProgressBarStyle by AppSettings.progressBarStyle.collectAsStateWithLifecycle()
    val effectiveSeekbarStyle = lockScreenSeekbarStyle ?: playerProgressBarStyle
    val glassLight = rememberGlassLight(enabled = !reduceDynamicBlur)
    val toggleLyrics = {
        lyricsOpen = !lyricsOpen
        LockScreenController.lyricsOpen = lyricsOpen
    }
    LaunchedEffect(song?.videoId) {
        if (song == null) {
            audioOutputOpen = false
            castOpen = false
        }
    }

    // An unlock called off (Cancel on the PIN pad): settle back into place.
    LaunchedEffect(unlockCancels) {
        if (unlockCancels == 0) return@LaunchedEffect
        unlocking = false
        lift.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 380f))
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(unlockPx) {
                // Anywhere on the screen, as long as the drag is mostly upward
                // and nothing under it (the scrubber) has taken it first.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (unlocking || audioOutputOpen || castOpen) return@awaitEachGesture
                    val velocity = VelocityTracker()
                    velocity.addPosition(down.uptimeMillis, down.position)
                    var dx = 0f
                    var dy = 0f
                    var claimed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (!claimed && change.isConsumed) return@awaitEachGesture
                        val delta = change.positionChangeIgnoreConsumed()
                        dx += delta.x
                        dy += delta.y
                        velocity.addPosition(change.uptimeMillis, change.position)
                        if (!claimed && -dy > touchSlop && abs(dy) > abs(dx) * 0.8f) claimed = true
                        if (claimed) {
                            change.consume()
                            scope.launch { lift.snapTo(dy.coerceAtMost(0f)) }
                        }
                    }
                    if (!claimed) return@awaitEachGesture
                    val flingUp = -velocity.calculateVelocity().y / density.density > UNLOCK_FLING_DP_S
                    if (-lift.value >= unlockPx || flingUp) {
                        unlocking = true
                        scope.launch { lift.animateTo(-size.height * 0.22f, tween(220, easing = FastOutSlowInEasing)) }
                        onUnlock()
                    } else {
                        scope.launch { lift.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 420f)) }
                    }
                }
            },
    ) {
        val width = maxWidth
        val height = maxHeight
        val isLandscape = width > height && width >= 560.dp
        val heightPx = constraints.maxHeight.toFloat()
        val liftShare = { (-lift.value / (heightPx * 0.35f)).coerceIn(0f, 1f) }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = lift.value
                    alpha = 1f - liftShare() * 0.75f
                },
        ) {
            if (song != null) {
                val swipe = rememberLockScreenTrackSwipe(song)
                Box(Modifier.fillMaxSize()) {
                    LockScreenSleeve(
                        song = song,
                        isPlaying = player.isPlaying,
                        width = width,
                        height = height,
                        isLandscape = isLandscape,
                        largeClock = largeClock,
                        lyricsOpen = lyricsOpen,
                        cardTop = cardTop,
                        reduceDynamicBlur = reduceDynamicBlur,
                        glassLight = glassLight,
                    ) { haze, backdrop, spotify, palette ->
                        CompositionLocalProvider(
                            LocalAppBackdrop provides backdrop,
                            LocalPlayerOverlayBackdrop provides backdrop,
                            LocalAppHazeState provides haze,
                            LocalGlassLight provides glassLight,
                        ) {
                            LockScreenChrome(
                                song = song,
                                controller = controller,
                                isPlaying = player.isPlaying,
                                isLoading = player.isLoading,
                                position = player.position,
                                durationMs = player.durationMs,
                                hasNext = player.hasNext,
                                lyricsOpen = lyricsOpen,
                                onToggleLyrics = toggleLyrics,
                                onOpenAudioOutput = { audioOutputOpen = true },
                                haze = haze,
                                backdrop = backdrop,
                                palette = palette,
                                seekbarStyle = effectiveSeekbarStyle,
                                reduceDynamicBlur = reduceDynamicBlur,
                                freezeGlassGeometry = { abs(lift.value) > 1f || audioOutputOpen || castOpen },
                                isLandscape = isLandscape,
                                spotify = spotify,
                                largeClock = largeClock,
                                quickActions = quickActions,
                                torchAvailable = torchAvailable,
                                torchOn = torchOn,
                                onToggleTorch = onToggleTorch,
                                onOpenApp = onOpenApp,
                                notifications = visibleNotifications,
                                onOpenNotification = onOpenNotification,
                                onCardTop = { cardTop = it },
                                swipe = swipe,
                            )
                            if (audioOutputOpen) {
                                LockScreenAudioOutputSheet(
                                    hazeState = haze,
                                    accountName = null,
                                    accentColor = palette.colors.firstOrNull(),
                                    onDismiss = { audioOutputOpen = false },
                                    onOpenCast = {
                                        audioOutputOpen = false
                                        castOpen = true
                                    },
                                )
                            }
                            if (castOpen) {
                                CastDialog(
                                    hazeState = haze,
                                    onDismiss = { castOpen = false },
                                    accentColor = palette.colors.firstOrNull(),
                                )
                            }
                        }
                    }
                }
            } else {
                LockScreenClock(largeClock, haze = null, Modifier.align(Alignment.TopCenter).padding(top = clockTop()))
            }
        }

        HomeIndicator(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .graphicsLayer {
                    translationY = lift.value * 0.4f
                    alpha = if (audioOutputOpen || castOpen) 0f else 1f
                },
        )
    }
}

@Composable
private fun clockTop(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 42.dp

/**
 * The artwork layers, recorded for the blurs drawn over them, with [chrome]
 * laid on top. [chrome] is told whether a full-screen Spotify Canvas is showing.
 */
@Composable
private fun LockScreenSleeve(
    song: Song,
    isPlaying: Boolean,
    width: Dp,
    height: Dp,
    isLandscape: Boolean = false,
    largeClock: Boolean,
    /** Lyrics are up: the whole sleeve goes behind a blur for them to sit on. */
    lyricsOpen: Boolean,
    cardTop: Dp,
    reduceDynamicBlur: Boolean,
    glassLight: () -> Float,
    chrome: @Composable (haze: HazeState, backdrop: Backdrop, spotify: Boolean, palette: MeshPalette) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haze = remember { HazeState() }
    val lockBackdrop = rememberLayerBackdrop()
    val remoteArt = PlayerPlatform.host.rememberRemoteArtworkUrl(song)
    val artworkUrl = remoteArt.artworkAt(PLAYER_ART_PX)
    val blur = rememberFullArtworkBlurImage(remoteArt, PLAYER_ART_PX)
    val tallArtwork by AppSettings.lockScreenTallArtwork.collectAsStateWithLifecycle()
    val animatedArtwork by AppSettings.lockScreenAnimatedArtwork.collectAsStateWithLifecycle()
    val canvas = rememberLockScreenCanvasArtwork(song).takeIf { animatedArtwork }
    // The rendition the main player picks at this width, so the clip it has
    // already cached is the one played here rather than a second download.
    val clip = remember(canvas, width) { canvas?.lockScreenRendition(width) }
    val spotify = clip?.source == CanvasSource.SPOTIFY
    var clipAspect by remember(clip?.url) { mutableFloatStateOf(0f) }
    var clipRendered by remember(clip?.url) { mutableStateOf(false) }
    val clipShowing = clip != null && clipRendered
    val stillAlpha by animateFloatAsState(if (clipShowing) 0f else 1f, tween(450), label = "lockStill")

    val stillHeight = if (tallArtwork) width * 4f / 3f else width
    val clipPortrait = clipAspect > 0f && clipAspect < 1f
    val clipHeight = when {
        spotify -> height
        clipPortrait -> minOf(width / clipAspect, height * 0.8f)
        else -> width
    }
    val stillTop = artTop(cardTop, height, stillHeight)
    val clipTop = artTop(cardTop, height, clipHeight)
    // Frames off the playing clip, for a backdrop that follows its colour as
    // the main player's does. Not for a Canvas: it is the backdrop itself.
    var liveFrame by remember(clip?.url) { mutableStateOf<ImageBitmap?>(null) }
    val followClip = clip != null && !spotify
    val backdropFrame = liveFrame.takeIf { followClip && clipShowing }
    val palette = rememberArtworkColors(remoteArt, backdropFrame)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Behind the status bar and the clock, and a little past it.
    val topBlurHeight = statusTop + if (largeClock) 168.dp else 96.dp

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .hazeSource(haze)
                .then(if (isGlassSupported() && !reduceDynamicBlur) Modifier.layerBackdrop(lockBackdrop) else Modifier),
        ) {
            SleeveBackdrop(blur, backdropFrame, Modifier.fillMaxSize())
            if (stillAlpha > 0f && artworkUrl != null) {
                val stillModifier = if (isLandscape) {
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(0.75f)
                        .graphicsLayer {
                            alpha = stillAlpha
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            // Keep the left 50% of the screen crisp, then dissolve progressively across 50%→75%.
                            val fadeStart = size.width * (2f / 3f)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                        val t = i / FADE_CURVE_STOPS.toFloat()
                                        t to Color.Black.copy(alpha = 1f - smootherStep(t))
                                    },
                                    startX = fadeStart,
                                    endX = size.width,
                                ),
                                topLeft = Offset(fadeStart, 0f),
                                size = Size(size.width - fadeStart, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                } else {
                    Modifier
                        .offset(y = stillTop)
                        .fillMaxWidth()
                        .height(stillHeight)
                        .graphicsLayer {
                            alpha = stillAlpha
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .edgeFade(top = ART_TOP_FADE_FRACTION, bottom = ART_FADE_FRACTION)
                }
                AsyncImage(
                    // The player's own request: its decode, not a second one.
                    model = lockScreenCoverRequest(context, remoteArt).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = stillModifier,
                )
            }
            if (clip != null) {
                // Same footprint as the still: full width, centred, the clip's own
                // height. A Spotify Canvas is the whole screen instead.
                val clipBox = when {
                    spotify -> Modifier.fillMaxSize()
                    isLandscape -> Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(0.75f)
                    else -> Modifier
                        .offset(y = clipTop)
                        .fillMaxWidth()
                        .height(clipHeight)
                }
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = isPlaying,
                    contentMode = CanvasContentMode.CROP,
                    onAspectRatioChanged = { clipAspect = it },
                    portraitRevealBounds = with(density) { IntSize(width.roundToPx(), height.roundToPx()) },
                    onRenderedChanged = { clipRendered = it },
                    frameCapturePx = if (followClip) LIVE_BACKDROP_CAPTURE_PX else 0,
                    refreshFrameEveryMs = LIVE_BACKDROP_REFRESH_MS.takeIf { followClip && isPlaying },
                    onFrameCaptured = { if (followClip) liveFrame = it },
                    bottomFade = if (spotify || isLandscape) 0f else ART_FADE_FRACTION * (width / clipHeight).coerceAtMost(1f),
                    modifier = clipBox,
                )
                // The clip's top edge: a video surface won't take a fade from a
                // layer round it, so the blurred cover is drawn back over it
                // instead, solid above the clip and dissolving down into it.
                if (!spotify && isLandscape && clipShowing) {
                    val clipWidthPx = with(density) { (width * 0.75f).toPx() }
                    val fadeStartPx = clipWidthPx * (2f / 3f)
                    SleeveBackdrop(
                        blur,
                        backdropFrame,
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                if (size.width <= 0f) return@drawWithContent
                                drawContent()
                                val startFrac = (fadeStartPx / size.width).coerceIn(0f, 1f)
                                val endFrac = (clipWidthPx / size.width).coerceIn(startFrac, 1f)
                                val stops = buildList {
                                    // Keep the left 50% completely transparent so the sharp video canvas shows through.
                                    add(0f to Color.Transparent)
                                    if (startFrac > 0f) add(startFrac to Color.Transparent)
                                    for (i in 1 until FADE_CURVE_STOPS) {
                                        val t = i / FADE_CURVE_STOPS.toFloat()
                                        add(
                                            (startFrac + (endFrac - startFrac) * t) to
                                                Color.Black.copy(alpha = smootherStep(t)),
                                        )
                                    }
                                    add(endFrac to Color.Black)
                                    if (endFrac < 1f) add(1f to Color.Black)
                                }.toTypedArray()
                                drawRect(
                                    brush = Brush.horizontalGradient(colorStops = stops),
                                    topLeft = Offset.Zero,
                                    size = size,
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                    )
                }
                if (!spotify && !isLandscape && clipShowing) {
                    val clipTopPx = with(density) { clipTop.toPx() }
                    val fadePx = with(density) { (clipHeight * ART_TOP_FADE_FRACTION).toPx() }
                    SleeveBackdrop(
                        blur,
                        backdropFrame,
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                            val t = i / FADE_CURVE_STOPS.toFloat()
                                            t to Color.Black.copy(alpha = 1f - smootherStep(t))
                                        },
                                        startY = clipTopPx,
                                        endY = clipTopPx + fadePx,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                    )
                }
            }
        }

        // The blur under the status bar and the clock: the sleeve's top edge
        // goes soft rather than ending at the glass.
        Box(
            Modifier
                .fillMaxWidth()
                .height(topBlurHeight)
                .lockGlass(haze, edgeBlurStyle) {
                    mask(Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent))
                }
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.32f), 1f to Color.Transparent)),
        )

        // A Canvas has no blurred cover under its foot to melt into, so the
        // card and the buttons get a blurred, dimmed band of their own.
        if (spotify && clipShowing) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(height * 0.42f)
                    .lockGlass(haze, edgeBlurStyle) {
                        mask(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black, 1f to Color.Black))
                    }
                    .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f))),
            )
        }

        // The lyrics state: in portrait the whole sleeve blurs behind the
        // full-height lyrics; in landscape only the left artwork area softens
        // so the album art stays visible under the lyrics and the right card
        // remains crisp.
        val lyricsBlur by animateFloatAsState(
            targetValue = if (lyricsOpen) 1f else 0f,
            animationSpec = tween(if (lyricsOpen) 380 else 280, easing = FastOutSlowInEasing),
            label = "lockLyricsBlur",
        )
        if (lyricsBlur > 0f) {
            if (isLandscape) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(0.75f)
                        .graphicsLayer { alpha = lyricsBlur }
                        .lockGlass(haze, landscapeArtLyricsBlurStyle) {
                            mask(
                                Brush.horizontalGradient(
                                    colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                        val t = i / FADE_CURVE_STOPS.toFloat()
                                        val stop = (2f / 3f) + (1f / 3f) * t
                                        stop to Color.Black.copy(alpha = 1f - smootherStep(t))
                                    },
                                ),
                            )
                        }
                        .background(
                            Brush.horizontalGradient(
                                colorStops = Array(FADE_CURVE_STOPS + 1) { i ->
                                    val t = i / FADE_CURVE_STOPS.toFloat()
                                    val stop = (2f / 3f) + (1f / 3f) * t
                                    stop to Color.Black.copy(alpha = 0.42f * (1f - smootherStep(t)))
                                },
                            ),
                        ),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = lyricsBlur }
                        .lockGlass(haze, lyricsBlurStyle)
                        .background(Color.Black.copy(alpha = 0.22f)),
                )
            }
        }

        chrome(haze, lockBackdrop, spotify && clipShowing, palette)
    }
}

/**
 * The blurred cover the sleeve melts into, or, while a motion cover plays, the
 * clip's latest [frame] blown up and blurred over it, so the colour above and
 * below the clip moves with it as the main player's backdrop does.
 */
@Composable
private fun SleeveBackdrop(blur: ImageBitmap?, frame: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier) {
        FullArtworkBlurBackdrop(blur, Modifier.fillMaxSize())
        val frameAlpha by animateFloatAsState(if (frame != null) 1f else 0f, tween(450), label = "lockLiveBackdrop")
        var shown by remember { mutableStateOf<ImageBitmap?>(null) }
        if (frame != null) shown = frame
        val bitmap = shown
        if (bitmap != null && frameAlpha > 0f) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = frameAlpha
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val radius = LIVE_BACKDROP_BLUR.toPx()
                            renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        }
                        clip = true
                    },
            ) {
                // Cropped to fill, as the still blur is.
                val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
                val w = bitmap.width * scale
                val h = bitmap.height * scale
                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()),
                    filterQuality = FilterQuality.Low,
                )
                drawRect(Color.Black.copy(alpha = 0.3f))
            }
        }
    }
}

private val LIVE_BACKDROP_BLUR = 48.dp

private val lyricsBlurStyle = HazeBlurStyle {
    backgroundColor(Color.Transparent)
    colorEffects(emptyList())
    blurRadius(56.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(Color.Black.copy(alpha = 0.55f)))
}

private val landscapeArtLyricsBlurStyle = HazeBlurStyle {
    backgroundColor(Color.Transparent)
    colorEffects(emptyList())
    blurRadius(18.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(Color.Black.copy(alpha = 0.34f)))
}

/**
 * A blur of the sleeve under this element. Every area of [haze] is drawn,
 * whatever its z-index, and the real blur is asked for outright on a phone
 * that can draw one: left to its defaults, Haze settled for the flat
 * fallback tint here.
 */
private fun Modifier.lockGlass(
    haze: HazeState,
    style: HazeBlurStyle,
    block: (HazeBlurStyleScope.() -> Unit)? = null,
): Modifier = optimizedHazeEffect(
    state = haze,
    style = style,
    selection = HazeSourceSelection.All,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) blurEnabled(true)
    block?.invoke(this)
}

private val edgeBlurStyle = HazeBlurStyle {
    backgroundColor(Color.Transparent)
    colorEffects(emptyList())
    blurRadius(36.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(Color.Black.copy(alpha = 0.25f)))
}

/**
 * Album-art-matched liquid glass surface for the ColorOS-inspired lock screen dock and quick
 * action pills. Uses Kyant0/backdrop refraction + chromatic dispersion on API 31+/33+ with
 * an album-art-tinted translucent wash and lower-edge glow; falls back to Haze + album-art tint
 * on older Android releases or when Reduce Dynamic Blur is enabled.
 */
@Composable
private fun Modifier.lockScreenArtworkGlass(
    shape: androidx.compose.foundation.shape.CornerBasedShape,
    palette: MeshPalette,
    haze: HazeState,
    backdrop: Backdrop,
    reduceDynamicBlur: Boolean,
    freezeGeometry: () -> Boolean = { false },
    blurRadiusDp: Float = 16f,
    isQuickAction: Boolean = false,
): Modifier {
    val rawPrimary = palette.colors.getOrElse(0) { Color(0xFF5D4632) }
    val rawSecondary = palette.colors.getOrElse(1) { rawPrimary }
    val dominant by animateColorAsState(rawPrimary, tween(650), label = "lockDockPrimary")
    val secondary by animateColorAsState(rawSecondary, tween(650), label = "lockDockSecondary")
    val darkCore = remember(dominant, secondary) {
        lerpColor(Color(0xFF101014), lerpColor(dominant, secondary, 0.35f), 0.36f)
    }
    val edgeGlow = remember(dominant, secondary) {
        lerpColor(lerpColor(dominant, secondary, 0.5f), Color.White, 0.22f)
    }
    val washBrush = remember(darkCore, dominant, edgeGlow, isQuickAction) {
        if (isQuickAction) {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.14f),
                0.48f to darkCore.copy(alpha = 0.30f),
                1.00f to edgeGlow.copy(alpha = 0.22f),
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color.White.copy(alpha = 0.12f),
                0.24f to darkCore.copy(alpha = 0.30f),
                0.72f to darkCore.copy(alpha = 0.44f),
                1.00f to edgeGlow.copy(alpha = 0.26f),
            )
        }
    }
    val rimBrush = remember(edgeGlow, isQuickAction) {
        Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = if (isQuickAction) 0.38f else 0.44f),
            0.42f to Color.White.copy(alpha = 0.12f),
            0.80f to edgeGlow.copy(alpha = 0.18f),
            1.00f to edgeGlow.copy(alpha = if (isQuickAction) 0.32f else 0.40f),
        )
    }
    val density = LocalDensity.current
    val glassLight = LocalGlassLight.current
    val glassBase = if (isGlassSupported() && !reduceDynamicBlur) {
        val blurPx = with(density) { blurRadiusDp.dp.toPx() } * DOCK_GLASS_SCALE
        val lensHeightPx = with(density) { (if (isQuickAction) 10f else 18f).dp.toPx() } * DOCK_GLASS_SCALE
        val lensAmountPx = with(density) { (if (isQuickAction) 16f else 28f).dp.toPx() } * DOCK_GLASS_SCALE
        this
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(saturation = 1.48f)
                    blur(blurPx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        lens(
                            refractionHeight = lensHeightPx,
                            refractionAmount = lensAmountPx,
                            depthEffect = true,
                            chromaticAberration = true,
                            chromaticAberrationAmount = if (isQuickAction) 0.9f else 1.25f,
                        )
                    }
                },
                highlight = { Highlight(style = HighlightStyle.Default(angle = glassLight())) },
                onDrawSurface = {
                    drawRect(brush = washBrush, size = size)
                },
                backdropScale = DOCK_GLASS_SCALE,
                freezeGeometry = freezeGeometry,
            )
    } else {
        val fallbackStyle = remember(darkCore, isQuickAction) {
            HazeBlurStyle {
                backgroundColor(Color.Transparent)
                colorEffects(listOf(HazeColorEffect.tint(darkCore.copy(alpha = if (isQuickAction) 0.42f else 0.46f))))
                blurRadius(if (isQuickAction) 22.dp else 28.dp)
                noiseFactor(0f)
                fallbackColorEffect(HazeColorEffect.tint(darkCore.copy(alpha = if (isQuickAction) 0.68f else 0.72f)))
            }
        }
        this
            .clip(shape)
            .lockGlass(haze, fallbackStyle)
            .background(washBrush, shape)
    }
    return glassBase
        .specularRim(shape = shape, strength = if (isQuickAction) 0.36f else 0.48f, width = 0.85.dp)
        .border(0.85.dp, rimBrush, shape)
}

/**
 * The content's [top] and [bottom] shares dissolve on a smootherstep, into
 * whatever is under it. Needs an offscreen layer under it.
 */
private fun Modifier.edgeFade(top: Float, bottom: Float): Modifier = drawWithContent {
    drawContent()
    val stops = Array(FADE_CURVE_STOPS + 1) { i ->
        val t = i / FADE_CURVE_STOPS.toFloat()
        t to Color.Black.copy(alpha = 1f - smootherStep(t))
    }
    drawRect(
        brush = Brush.verticalGradient(colorStops = stops, startY = size.height * (1f - bottom), endY = size.height),
        blendMode = BlendMode.DstIn,
    )
    drawRect(
        brush = Brush.verticalGradient(colorStops = stops, startY = size.height * top, endY = 0f),
        blendMode = BlendMode.DstIn,
    )
}

/** Clock, card, flashlight and camera — everything drawn over the sleeve. */
@Composable
private fun LockScreenChrome(
    song: Song,
    controller: MediaController?,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
    hasNext: Boolean,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    haze: HazeState,
    backdrop: Backdrop,
    palette: MeshPalette,
    seekbarStyle: ProgressBarStyle,
    reduceDynamicBlur: Boolean,
    freezeGlassGeometry: () -> Boolean,
    isLandscape: Boolean = false,
    spotify: Boolean,
    largeClock: Boolean,
    quickActions: Boolean,
    torchAvailable: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onOpenApp: () -> Unit,
    notifications: List<LockScreenNotifItem>,
    onOpenNotification: (PendingIntent) -> Unit,
    onCardTop: (Dp) -> Unit,
    swipe: LockScreenTrackSwipe,
) {
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val lyricsView: @Composable () -> Unit = {
        val lyrics = rememberLockScreenLyrics(song, durationMs)
        LockScreenLyrics(
            lines = lyrics.lines,
            trackKey = song.videoId,
            looking = !lyrics.checked,
            position = position,
            isPlaying = isPlaying,
            onSeek = { controller?.seekTo(it) },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusTop)
                // Lines dissolve under the status bar and into the card.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // On a smootherstep each way, so the lines
                    // melt in rather than meet a visible edge.
                    val top = LYRICS_FADE_TOP.toPx().coerceAtMost(size.height / 2)
                    val bottom = LYRICS_FADE_BOTTOM.toPx().coerceAtMost(size.height / 2)
                    val stops = Array(FADE_CURVE_STOPS + 1) { i ->
                        val t = i / FADE_CURVE_STOPS.toFloat()
                        t to Color.Black.copy(alpha = smootherStep(t))
                    }
                    drawRect(
                        Brush.verticalGradient(colorStops = stops, startY = 0f, endY = top),
                        topLeft = Offset.Zero,
                        size = Size(size.width, top),
                        blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        Brush.verticalGradient(colorStops = stops, startY = size.height, endY = size.height - bottom),
                        topLeft = Offset(0f, size.height - bottom),
                        size = Size(size.width, bottom),
                        blendMode = BlendMode.DstIn,
                    )
                }
                .padding(horizontal = LYRICS_SIDE_PADDING),
        )
    }

    if (isLandscape) {
        val context = LocalContext.current
        val remoteArt = PlayerPlatform.host.rememberRemoteArtworkUrl(song)
        val hasNotifications = notifications.isNotEmpty()
        Row(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(top = 20.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left 50%: clock over the crisp album art, or synced lyrics directly on top of it.
            Box(Modifier.weight(0.50f).fillMaxHeight()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = statusTop + 28.dp),
                ) {
                    LockScreenClock(largeClock, haze)
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    lyricsView()
                }
            }
            // Open 50%→60% progressive-blur breathing zone so the dock never covers the left artwork.
            Spacer(Modifier.weight(0.10f))
            // Right 40% (starts at 60% from left / 40% from right): unified tall liquid glass dock.
            Column(
                Modifier
                    .weight(0.40f)
                    .fillMaxHeight()
                    .padding(end = 20.dp, top = statusTop + 8.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .lockScreenArtworkGlass(
                            shape = CardShape,
                            palette = palette,
                            haze = haze,
                            backdrop = backdrop,
                            reduceDynamicBlur = reduceDynamicBlur,
                            freezeGeometry = freezeGlassGeometry,
                            blurRadiusDp = 16f,
                            isQuickAction = false,
                        )
                        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AnimatedContent(
                        targetState = hasNotifications,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(180)) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        label = "lockLandscapeCardTop",
                    ) { showNotifs ->
                        if (showNotifs) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                notifications.take(2).forEach { item ->
                                    LockScreenNotificationPill(
                                        item = item,
                                        haze = haze,
                                        backdrop = backdrop,
                                        palette = palette,
                                        reduceDynamicBlur = reduceDynamicBlur,
                                        freezeGlassGeometry = freezeGlassGeometry,
                                        nested = true,
                                        onClick = { item.contentIntent?.let(onOpenNotification) },
                                        onDismiss = { LockScreenNotifications.dismiss(item.key) },
                                    )
                                }
                            }
                        } else {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val coverSize = minOf(maxWidth, maxHeight)
                                val coverShape = RoundedCornerShape(22.dp)
                                Box(
                                    modifier = Modifier
                                        .size(coverSize)
                                        .clip(coverShape)
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), coverShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (remoteArt.artworkAt(PLAYER_ART_PX) != null) {
                                        AsyncImage(
                                            model = lockScreenCoverRequest(context, remoteArt).build(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_logo),
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.45f),
                                            modifier = Modifier.size(44.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 10.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.10f)),
                    )
                    MediaCard(
                        song = song,
                        controller = controller,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        positionMs = { position.positionMs },
                        durationMs = durationMs,
                        hasNext = hasNext,
                        lyricsOpen = lyricsOpen,
                        onToggleLyrics = onToggleLyrics,
                        onOpenAudioOutput = onOpenAudioOutput,
                        palette = palette,
                        seekbarStyle = seekbarStyle,
                        swipe = swipe,
                        haze = haze,
                        backdrop = backdrop,
                        reduceDynamicBlur = reduceDynamicBlur,
                        freezeGlassGeometry = freezeGlassGeometry,
                        wrapInGlass = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { onCardTop(with(density) { it.positionInParent().y.toDp() }) },
                    )
                }
                Spacer(Modifier.height(14.dp))
                if (!quickActions) Spacer(Modifier.height(QUICK_ACTION_SIZE)) else Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (torchAvailable) {
                        QuickAction(
                            iconSize = DpSize(22.dp, 22.dp),
                            icon = rememberVectorPainter(if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff),
                            contentDescription = stringResource(R.string.lock_screen_flashlight),
                            active = torchOn,
                            haze = haze,
                            backdrop = backdrop,
                            palette = palette,
                            reduceDynamicBlur = reduceDynamicBlur,
                            freezeGlassGeometry = freezeGlassGeometry,
                            onClick = onToggleTorch,
                        )
                    } else {
                        Spacer(Modifier.size(QUICK_ACTION_SIZE))
                    }
                    QuickAction(
                        icon = painterResource(R.drawable.ic_logo),
                        iconSize = DpSize(28.dp, 18.dp),
                        contentDescription = stringResource(R.string.lock_screen_open_app),
                        active = false,
                        haze = haze,
                        backdrop = backdrop,
                        palette = palette,
                        reduceDynamicBlur = reduceDynamicBlur,
                        freezeGlassGeometry = freezeGlassGeometry,
                        onClick = onOpenApp,
                    )
                }
            }
        }
        return
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(bottom = 27.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Above the card: the clock over the artwork, or, with the lyrics
            // up, the lyrics in its place over the blurred screen.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(top = clockTop()),
                    ) {
                        LockScreenClock(largeClock, haze)
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = lyricsOpen,
                    enter = fadeIn(tween(320)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    lyricsView()
                }
            }
            if (notifications.isNotEmpty() && !lyricsOpen) {
                LockScreenNotificationIconRow(
                    notifications = notifications,
                    haze = haze,
                    backdrop = backdrop,
                    palette = palette,
                    reduceDynamicBlur = reduceDynamicBlur,
                    freezeGlassGeometry = freezeGlassGeometry,
                    onClickNotification = { item -> item.contentIntent?.let(onOpenNotification) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(10.dp))
            } else {
                Spacer(Modifier.height(12.dp))
            }
            MediaCard(
                song = song,
                controller = controller,
                isPlaying = isPlaying,
                isLoading = isLoading,
                positionMs = { position.positionMs },
                durationMs = durationMs,
                hasNext = hasNext,
                lyricsOpen = lyricsOpen,
                onToggleLyrics = onToggleLyrics,
                onOpenAudioOutput = onOpenAudioOutput,
                palette = palette,
                seekbarStyle = seekbarStyle,
                swipe = swipe,
                haze = haze,
                backdrop = backdrop,
                reduceDynamicBlur = reduceDynamicBlur,
                freezeGlassGeometry = freezeGlassGeometry,
                modifier = Modifier
                    .padding(horizontal = 13.dp)
                    .onGloballyPositioned { onCardTop(with(density) { it.positionInParent().y.toDp() }) },
            )
            Spacer(Modifier.height(19.dp))
            // The card keeps its place either way, so the screen doesn't
            // change shape with the setting.
            if (!quickActions) Spacer(Modifier.height(QUICK_ACTION_SIZE)) else Row(
                Modifier.fillMaxWidth().padding(horizontal = 49.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (torchAvailable) {
                    QuickAction(
                        iconSize = DpSize(22.dp, 22.dp),
                        icon = rememberVectorPainter(if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff),
                        contentDescription = stringResource(R.string.lock_screen_flashlight),
                        active = torchOn,
                        haze = haze,
                        backdrop = backdrop,
                        palette = palette,
                        reduceDynamicBlur = reduceDynamicBlur,
                        freezeGlassGeometry = freezeGlassGeometry,
                        onClick = onToggleTorch,
                    )
                } else {
                    Spacer(Modifier.size(QUICK_ACTION_SIZE))
                }
                QuickAction(
                    icon = painterResource(R.drawable.ic_logo),
                    iconSize = DpSize(28.dp, 18.dp),
                    contentDescription = stringResource(R.string.lock_screen_open_app),
                    active = false,
                    haze = haze,
                    backdrop = backdrop,
                    palette = palette,
                    reduceDynamicBlur = reduceDynamicBlur,
                    freezeGlassGeometry = freezeGlassGeometry,
                    onClick = onOpenApp,
                )
            }
        }
    }
}

/**
 * The clock, in the app's SF Pro: compact, the time and date on one line as
 * the lock screen shows them while music plays, or [large], the date over the
 * big time. Both blend into the artwork as the player's text does: the
 * compact time added on, so the cover tints it, its date dodged, so the
 * cover's colour comes back brighter; the large date added on, and the large
 * time glass over the sleeve's [haze] (see [GlassText]; plain white without one).
 *
 * The colon is the font's case form, centred on the figures as Apple sets a
 * clock, rather than the default one at lowercase height.
 */
@Composable
private fun LockScreenClock(large: Boolean, haze: HazeState?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            // To the turn of the next minute, so the clock changes when the minute does.
            delay((60 - now.second) * 1000L - now.nano / 1_000_000L + 50L)
        }
    }
    val locale = Locale.getDefault()
    val timeFormat = remember(locale) {
        DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", locale)
    }
    val dateFormat = remember(locale, large) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    val family = MaterialTheme.typography.titleLarge.fontFamily
    if (large) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = now.format(dateFormat),
                style = TextStyle(fontFamily = family, fontSize = 23.sp, fontWeight = FontWeight.W700, letterSpacing = 0.sp),
                color = Color.White.copy(alpha = 0.84f),
                modifier = Modifier.additiveChrome(true),
            )
            val timeStyle = TextStyle(
                fontFamily = family,
                fontSize = 104.sp,
                lineHeight = 104.sp,
                fontWeight = FontWeight.W800,
                letterSpacing = (-2).sp,
                fontFeatureSettings = CLOCK_FEATURES,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            )
            if (haze != null) {
                GlassText(now.format(timeFormat), timeStyle, haze, Modifier.padding(top = LARGE_CLOCK_GAP))
            } else {
                Text(now.format(timeFormat), style = timeStyle, color = Color.White)
            }
        }
        return
    }
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = now.format(timeFormat),
            style = TextStyle(
                fontFamily = family,
                fontSize = 25.sp,
                fontWeight = FontWeight.W800,
                letterSpacing = (-0.2).sp,
                fontFeatureSettings = CLOCK_FEATURES,
            ),
            color = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.additiveChrome(true),
        )
        Spacer(Modifier.width(22.dp))
        Text(
            text = now.format(dateFormat),
            style = TextStyle(fontFamily = family, fontSize = 25.sp, fontWeight = FontWeight.W700, letterSpacing = (-0.2).sp),
            color = LockScreenVibrantChromeInk,
            modifier = Modifier.lockScreenVibrantChrome(true),
        )
    }
}

/** From the foot of the large clock's date to the top of its figures. */
private val LARGE_CLOCK_GAP = 10.dp

/** The case colon, centred on the figures. */
private const val CLOCK_FEATURES = "case"

/**
 * [text] in liquid glass, as the iOS 26 lock screen draws its clock: each
 * glyph a pane of the sleeve behind it, blurred and frosted, with light
 * caught just inside its edges — brightest along the top — over a soft shade
 * that keeps its shape on a pale cover.
 *
 * The glyphs are a clip, as the card's rounded rectangle is: the blur is the
 * card's own, drawn in a layer clipped to the outline of the text. Sized to
 * the ink, not the line, so whatever sits above or below is spaced from the
 * figures themselves rather than from the font's ascent.
 */
@Composable
private fun GlassText(text: String, style: TextStyle, haze: HazeState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val typeface = remember(style.fontFamily, style.fontWeight, fonts) {
        fonts.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as? Typeface
    }
    // The glyphs' own outlines, shaped as the text is (spacing, the case
    // colon), moved to the ink's top-left corner.
    val glyphs = remember(text, style, typeface, density) {
        val fontSizePx = with(density) { style.fontSize.toPx() }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = fontSizePx
            if (style.letterSpacing.isSp && style.fontSize.isSp) letterSpacing = style.letterSpacing.value / style.fontSize.value
            fontFeatureSettings = style.fontFeatureSettings
        }
        val outline = android.graphics.Path()
        paint.getTextPath(text, 0, text.length, 0f, 0f, outline)
        val ink = RectF()
        outline.computeBounds(ink, true)
        outline.offset(-ink.left, -ink.top)
        GlassGlyphs(
            outline.asComposePath(),
            IntSize(ceil(ink.width()).toInt().coerceAtLeast(1), ceil(ink.height()).toInt().coerceAtLeast(1)),
        )
    }
    val shape = remember(glyphs) { GenericShape { _, _ -> addPath(glyphs.path) } }
    val size = with(density) { DpSize(glyphs.size.width.toDp(), glyphs.size.height.toDp()) }
    Box(modifier.size(size)) {
        // The shade: only its spill past the glyphs shows, the pane covers the rest.
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    translationY = 2.dp.toPx()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val radius = 10.dp.toPx()
                        renderEffect = BlurEffect(radius, radius, TileMode.Decal)
                    }
                },
        ) { drawPath(glyphs.path, Color.Black.copy(alpha = 0.18f)) }
        // The pane: the sleeve behind the glyphs, blurred and frosted.
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .lockGlass(haze, clockGlassStyle),
        )
        // The light inside the edges: a soft outline, blurred and kept to its
        // inner half by the same clip, added on so it takes the colour under it.
        Box(
            Modifier
                .matchParentSize()
                .additiveChrome(true)
                .clip(shape),
        ) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val radius = 3.dp.toPx()
                            renderEffect = BlurEffect(radius, radius, TileMode.Decal)
                        }
                    },
            ) {
                drawPath(
                    glyphs.path,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.45f),
                        0.5f to Color.White.copy(alpha = 0.1f),
                        1f to Color.White.copy(alpha = 0.26f),
                    ),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }
    }
}

/** A line of glyphs as an outline, moved up to its ink's top, and the box round it. */
private class GlassGlyphs(val path: Path, val size: IntSize)

private val clockGlassStyle = HazeBlurStyle {
    backgroundColor(Color.Transparent)
    colorEffects(listOf(HazeColorEffect.tint(Color.White.copy(alpha = 0.38f))))
    blurRadius(14.dp)
    noiseFactor(0f)
    fallbackColorEffect(HazeColorEffect.tint(Color.White.copy(alpha = 0.6f)))
}

/** The glass card, holding the main player's own credits, scrubber and transport. */
@Composable
private fun MediaCard(
    song: Song,
    controller: MediaController?,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    hasNext: Boolean,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    palette: MeshPalette,
    seekbarStyle: ProgressBarStyle,
    swipe: LockScreenTrackSwipe,
    haze: HazeState,
    backdrop: Backdrop,
    reduceDynamicBlur: Boolean,
    freezeGlassGeometry: () -> Boolean,
    wrapInGlass: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val signedIn = BitChordApplication.authStore.isSignedIn
    val likeOverrides by LikeState.overrides.collectAsStateWithLifecycle()
    val liked = likeOverrides[song.videoId] == LikeStatus.LIKE

    LockScreenNowPlaying(
        song = song,
        isPlaying = isPlaying,
        isLoading = isLoading,
        positionMs = positionMs,
        durationMs = durationMs,
        liked = liked,
        canLike = signedIn,
        hasNext = hasNext,
        onToggleLike = {
            controller?.sendCustomCommand(SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY), Bundle.EMPTY)
        },
        // At the head of the queue it still restarts the track.
        onPrevious = { controller?.seekToPrevious() },
        onPlayPause = {
            controller?.let {
                if (it.isPlaying) {
                    it.pause()
                } else {
                    if (it.playbackState == Player.STATE_ENDED) it.seekTo(0L)
                    if (it.playbackState == Player.STATE_IDLE) it.prepare()
                    it.play()
                }
            }
        },
        onNext = { controller?.seekToNextMediaItem() },
        onSeek = { controller?.seekTo(it) },
        lyricsOpen = lyricsOpen,
        onToggleLyrics = onToggleLyrics,
        onOpenAudioOutput = onOpenAudioOutput,
        palette = palette,
        seekbarStyle = seekbarStyle,
        swipe = swipe,
        modifier = if (wrapInGlass) {
            modifier
                .lockScreenArtworkGlass(
                    shape = CardShape,
                    palette = palette,
                    haze = haze,
                    backdrop = backdrop,
                    reduceDynamicBlur = reduceDynamicBlur,
                    freezeGeometry = freezeGlassGeometry,
                    blurRadiusDp = 16f,
                    isQuickAction = false,
                )
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)
        } else {
            modifier
        },
    )
}

private val QUICK_ACTION_SIZE = 52.dp

/** A round glass button in the bottom corners — the flashlight and the app shortcut. */
@Composable
private fun QuickAction(
    icon: Painter,
    iconSize: DpSize,
    contentDescription: String,
    active: Boolean,
    haze: HazeState,
    backdrop: Backdrop,
    palette: MeshPalette,
    reduceDynamicBlur: Boolean,
    freezeGlassGeometry: () -> Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(QUICK_ACTION_SIZE)
            .then(
                if (active) {
                    Modifier.clip(CircleShape).background(Color.White)
                } else {
                    Modifier.lockScreenArtworkGlass(
                        shape = CircleShape,
                        palette = palette,
                        haze = haze,
                        backdrop = backdrop,
                        reduceDynamicBlur = reduceDynamicBlur,
                        freezeGeometry = freezeGlassGeometry,
                        blurRadiusDp = 14f,
                        isQuickAction = true,
                    )
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = if (active) Color.Black else Color.White),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.Black else Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Compact row of notification app icons shown above the player dock on phone portrait view. */
@Composable
private fun LockScreenNotificationIconRow(
    notifications: List<LockScreenNotifItem>,
    haze: HazeState,
    backdrop: Backdrop,
    palette: MeshPalette,
    reduceDynamicBlur: Boolean,
    freezeGlassGeometry: () -> Boolean,
    onClickNotification: (LockScreenNotifItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val grouped = remember(notifications) {
        val byKey = LinkedHashMap<String, Pair<LockScreenNotifItem, Int>>()
        notifications.forEach { item ->
            val groupKey = item.packageName.ifBlank { item.key }
            val existing = byKey[groupKey]
            if (existing == null) {
                byKey[groupKey] = item to 1
            } else {
                val (representative, count) = existing
                val preferred = if (representative.contentIntent == null && item.contentIntent != null) {
                    item
                } else {
                    representative
                }
                byKey[groupKey] = preferred to (count + 1)
            }
        }
        byKey.values.take(5).toList()
    }
    if (grouped.isEmpty()) return
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .lockScreenArtworkGlass(
                shape = pillShape,
                palette = palette,
                haze = haze,
                backdrop = backdrop,
                reduceDynamicBlur = reduceDynamicBlur,
                freezeGeometry = freezeGlassGeometry,
                blurRadiusDp = 14f,
                isQuickAction = true,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        grouped.forEach { (item, count) ->
            androidx.compose.runtime.key(item.packageName.ifBlank { item.key }) {
                val iconBitmap = remember(item.packageName) {
                    if (item.packageName.isBlank()) {
                        null
                    } else {
                        runCatching {
                            val drawable = context.packageManager.getApplicationIcon(item.packageName)
                            val px = (28 * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(28)
                            drawable.toBitmap(width = px, height = px).asImageBitmap()
                        }.getOrNull()
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(
                            enabled = item.contentIntent != null,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = Color.White, bounded = true),
                            onClick = { onClickNotification(item) },
                        ),
                ) {
                    if (iconBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = iconBitmap,
                            contentDescription = item.appLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = item.appLabel,
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (count > 1) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }
                }
            }
        }
    }
}

/** A compact frosted-glass notification pill shown above the album art when granted. */
@Composable
private fun LockScreenNotificationPill(
    item: LockScreenNotifItem,
    haze: HazeState,
    backdrop: Backdrop,
    palette: MeshPalette,
    reduceDynamicBlur: Boolean,
    freezeGlassGeometry: () -> Boolean,
    nested: Boolean = false,
    onClick: () -> Unit,
    onDismiss: () -> Unit = {},
) {
    val shape = RoundedCornerShape(18.dp)
    val surfaceModifier = if (nested) {
        Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f), shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape)
    } else {
        Modifier.lockScreenArtworkGlass(
            shape = shape,
            palette = palette,
            haze = haze,
            backdrop = backdrop,
            reduceDynamicBlur = reduceDynamicBlur,
            freezeGeometry = freezeGlassGeometry,
            blurRadiusDp = 14f,
            isQuickAction = true,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(surfaceModifier)
            .clickable(
                enabled = item.contentIntent != null,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White),
                onClick = onClick,
            )
            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Notifications,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (item.text.isNotBlank()) {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
        if (item.appLabel.isNotBlank() && !item.appLabel.equals(item.title, ignoreCase = true)) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.appLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = Color.White, bounded = true),
                    onClick = onDismiss,
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.close),
                tint = Color.White.copy(alpha = 0.82f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** The bar at the foot of the screen that says "swipe up from here". */
@Composable
private fun HomeIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(140.dp)
            .height(5.dp)
            .clip(CircleShape)
            .background(Color.White),
    )
}

/**
 * Scaled-down render of the real lock screen UI for Settings -> Lock Screen
 * (matching ChordPlay's implementation). Renders inside a 390x844 virtual
 * viewport scaled down so the clock, artwork crop, frosted card, seekbar
 * style, quick actions, and optional notification pill reflect live changes.
 */
@Composable
fun LockScreenLivePreview(
    largeClock: Boolean,
    tallArtwork: Boolean,
    quickActions: Boolean,
    showNotifications: Boolean,
    seekbarStyle: ProgressBarStyle,
    artworkUrl: String?,
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
) {
    val virtualWidth = 390.dp
    val virtualHeight = 844.dp
    val sampleSong = remember(title, artist, artworkUrl) {
        Song(
            videoId = "lock_screen_preview",
            title = title,
            artist = artist,
            thumbnailUrl = artworkUrl,
        )
    }
    val context = LocalContext.current
    val realNotifications by LockScreenNotifications.items.collectAsStateWithLifecycle()
    val previewNotifications = remember(showNotifications, realNotifications, title, artist, context.packageName) {
        if (!showNotifications) {
            emptyList()
        } else if (realNotifications.isNotEmpty()) {
            realNotifications.take(5)
        } else {
            listOf(
                LockScreenNotifItem(
                    key = "preview_notif",
                    packageName = context.packageName,
                    appLabel = "YouPlay",
                    title = title,
                    text = artist,
                    postTime = 0L,
                    contentIntent = null,
                    redacted = false,
                ),
            )
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(virtualWidth / virtualHeight)
            .background(Color(0xFF0A0A0E)),
        contentAlignment = Alignment.Center,
    ) {
        val scale = (maxHeight / virtualHeight).coerceAtMost(maxWidth / virtualWidth)
        Box(
            modifier = Modifier
                .requiredSize(virtualWidth, virtualHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            LockScreenPreviewCanvas(
                song = sampleSong,
                width = virtualWidth,
                height = virtualHeight,
                largeClock = largeClock,
                tallArtwork = tallArtwork,
                quickActions = quickActions,
                notifications = previewNotifications,
                seekbarStyle = seekbarStyle,
            )
        }
    }
}

@Composable
private fun LockScreenPreviewCanvas(
    song: Song,
    width: Dp,
    height: Dp,
    largeClock: Boolean,
    tallArtwork: Boolean,
    quickActions: Boolean,
    notifications: List<LockScreenNotifItem>,
    seekbarStyle: ProgressBarStyle,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haze = remember { HazeState() }
    val backdrop = rememberLayerBackdrop()
    val artworkUrl = song.thumbnailUrl.artworkAt(PLAYER_ART_PX)
    val blur = rememberFullArtworkBlurImage(song.thumbnailUrl, PLAYER_ART_PX)
    val palette = rememberArtworkColors(song.thumbnailUrl, null)
    var cardTop by remember { mutableStateOf(0.dp) }
    val stillHeight = if (tallArtwork) width * 4f / 3f else width
    val stillTop = artTop(cardTop, height, stillHeight)
    val topBlurHeight = 24.dp + if (largeClock) 168.dp else 96.dp
    val swipe = rememberLockScreenTrackSwipe(song)
    val previewGlassLight: () -> Float = remember { { 0.5f } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .hazeSource(haze)
                .then(if (isGlassSupported()) Modifier.layerBackdrop(backdrop) else Modifier),
        ) {
            if (blur != null) {
                FullArtworkBlurBackdrop(blur, Modifier.fillMaxSize())
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFF1F2A44),
                                    Color(0xFF131624),
                                    Color(0xFF090A10),
                                ),
                            ),
                        ),
                )
            }
            if (artworkUrl != null) {
                AsyncImage(
                    model = lockScreenCoverRequest(context, song.thumbnailUrl).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(y = stillTop)
                        .fillMaxWidth()
                        .height(stillHeight)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .edgeFade(top = ART_TOP_FADE_FRACTION, bottom = ART_FADE_FRACTION),
                )
            } else {
                Box(
                    modifier = Modifier
                        .offset(y = stillTop)
                        .fillMaxWidth()
                        .height(stillHeight)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF3E5C9A),
                                    Color(0xFF6B3FA0),
                                    Color(0xFF1A1F36),
                                ),
                            ),
                        )
                        .edgeFade(top = ART_TOP_FADE_FRACTION, bottom = ART_FADE_FRACTION),
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(topBlurHeight)
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.36f), 1f to Color.Transparent)),
        )

        CompositionLocalProvider(
            LocalAppBackdrop provides backdrop,
            LocalPlayerOverlayBackdrop provides backdrop,
            LocalAppHazeState provides haze,
            LocalGlassLight provides previewGlassLight,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = 27.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = 56.dp),
                    ) {
                        LockScreenClock(large = largeClock, haze = haze)
                    }
                }
                if (notifications.isNotEmpty()) {
                    LockScreenNotificationIconRow(
                        notifications = notifications,
                        haze = haze,
                        backdrop = backdrop,
                        palette = palette,
                        reduceDynamicBlur = true,
                        freezeGlassGeometry = { true },
                        onClickNotification = {},
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                } else {
                    Spacer(Modifier.height(12.dp))
                }
                LockScreenNowPlaying(
                    song = song,
                    isPlaying = true,
                    isLoading = false,
                    positionMs = { 78_000L },
                    durationMs = 214_000L,
                    liked = true,
                    canLike = true,
                    hasNext = true,
                    onToggleLike = {},
                    onPrevious = {},
                    onPlayPause = {},
                    onNext = {},
                    onSeek = {},
                    lyricsOpen = false,
                    onToggleLyrics = {},
                    onOpenAudioOutput = {},
                    palette = palette,
                    seekbarStyle = seekbarStyle,
                    swipe = swipe,
                    modifier = Modifier
                        .padding(horizontal = 13.dp)
                        .onGloballyPositioned { cardTop = with(density) { it.positionInParent().y.toDp() } }
                        .lockScreenArtworkGlass(
                            shape = CardShape,
                            palette = palette,
                            haze = haze,
                            backdrop = backdrop,
                            reduceDynamicBlur = true,
                            freezeGeometry = { true },
                            blurRadiusDp = 16f,
                            isQuickAction = false,
                        )
                        .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp),
                )
                Spacer(Modifier.height(19.dp))
                if (!quickActions) {
                    Spacer(Modifier.height(QUICK_ACTION_SIZE))
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 49.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QuickAction(
                            icon = rememberVectorPainter(Icons.Rounded.FlashlightOff),
                            iconSize = DpSize(22.dp, 22.dp),
                            contentDescription = stringResource(R.string.lock_screen_flashlight),
                            active = false,
                            haze = haze,
                            backdrop = backdrop,
                            palette = palette,
                            reduceDynamicBlur = true,
                            freezeGlassGeometry = { true },
                            onClick = {},
                        )
                        QuickAction(
                            icon = painterResource(R.drawable.ic_logo),
                            iconSize = DpSize(28.dp, 18.dp),
                            contentDescription = stringResource(R.string.lock_screen_open_app),
                            active = false,
                            haze = haze,
                            backdrop = backdrop,
                            palette = palette,
                            reduceDynamicBlur = true,
                            freezeGlassGeometry = { true },
                            onClick = {},
                        )
                    }
                }
            }
        }

        HomeIndicator(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
        )
    }
}


/** The lyrics for [song], and whether the lookup for it has finished. */
private class LockLyrics(val lines: List<LyricLine>?, val checked: Boolean)

/**
 * The playing track's lyrics, found the way the player finds them: the file's
 * own when it is on the device and they are synced, otherwise the lookup the
 * playback service already ran for this track — waited on rather than asked
 * again — or, failing that, a fresh one over the listener's sources.
 */
@Composable
private fun rememberLockScreenLyrics(song: Song, durationMs: Long): LockLyrics {
    val context = LocalContext.current
    var result by remember(song.videoId) { mutableStateOf(LockLyrics(null, false)) }
    LaunchedEffect(song.videoId, durationMs > 0L) {
        if (!AppSettings.syncedLyrics.value || AppSettings.lyricsSources.value.isEmpty()) {
            result = LockLyrics(null, true)
            return@LaunchedEffect
        }
        val embedded = withContext(Dispatchers.IO) {
            song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
        }
        if (embedded != null && EmbeddedLyrics.isSynced(embedded)) {
            result = LockLyrics(embedded, true)
            return@LaunchedEffect
        }
        if (embedded != null) result = LockLyrics(embedded, false)
        // The length is what a database match is made on; it lands a beat
        // after the track, and this runs again when it does.
        if (durationMs <= 0L) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) {
            runCatching {
                LyricsRepository.lyrics(
                        videoId = song.videoId,
                        title = song.title,
                        artist = song.artist,
                        durationMs = durationMs,
                        album = song.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                    prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                )
            }.getOrNull()
        }
        val lines = found?.lines?.takeIf { embedded == null || EmbeddedLyrics.isSynced(it) } ?: embedded ?: found?.lines
        result = LockLyrics(lines, true)
    }
    return result
}
