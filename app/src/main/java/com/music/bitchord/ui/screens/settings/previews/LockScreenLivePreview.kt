package com.music.bitchord.ui.screens.settings.previews

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ProgressBarStyle
import kotlin.math.PI
import kotlin.math.sin

/**
 * Persistent live preview pinned at the top of Settings -> Lock Screen.
 * Mirrors every Lock Screen toggle immediately as the user adjusts options below.
 */
@Composable
fun LockScreenLivePreview(
    notifAccessGranted: Boolean,
    modifier: Modifier = Modifier,
) {
    val showLivePreviews by AppSettings.showSettingsLivePreviews.collectAsStateWithLifecycle()
    if (!showLivePreviews) return

    val lockScreenPlayer by AppSettings.lockScreenPlayer.collectAsStateWithLifecycle()
    val lockScreenWhenPaused by AppSettings.lockScreenWhenPaused.collectAsStateWithLifecycle()
    val lockScreenLargeClock by AppSettings.lockScreenLargeClock.collectAsStateWithLifecycle()
    val lockScreenAnimatedArtwork by AppSettings.lockScreenAnimatedArtwork.collectAsStateWithLifecycle()
    val lockScreenTallArtwork by AppSettings.lockScreenTallArtwork.collectAsStateWithLifecycle()
    val lockScreenQuickActions by AppSettings.lockScreenQuickActions.collectAsStateWithLifecycle()
    val lockScreenKeepAwake by AppSettings.lockScreenKeepAwake.collectAsStateWithLifecycle()
    val lockScreenNotifications by AppSettings.lockScreenNotifications.collectAsStateWithLifecycle()
    val lockScreenSeekbarStyle by AppSettings.lockScreenSeekbarStyle.collectAsStateWithLifecycle()
    val playerProgressBarStyle by AppSettings.progressBarStyle.collectAsStateWithLifecycle()

    val artworkUrl by AppSettings.activeTrackArtworkUrl.collectAsStateWithLifecycle()
    val activeTitle by AppSettings.activeTrackTitle.collectAsStateWithLifecycle()
    val activeArtist by AppSettings.activeTrackArtist.collectAsStateWithLifecycle()

    val effectiveSeekbar = lockScreenSeekbarStyle ?: playerProgressBarStyle
    val accent = MaterialTheme.colorScheme.primary
    val title = activeTitle?.takeIf { it.isNotBlank() } ?: "Midnight Signal"
    val artist = activeArtist?.takeIf { it.isNotBlank() } ?: "YouPlay Preview"

    val anim = rememberInfiniteTransition(label = "lockPreview")
    val phase by anim.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lockPreviewPhase",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF0A0C12))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp)),
    ) {
        // Soft blurred backdrop matching LockScreenPlayer
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(26.dp)
                    .alpha(if (lockScreenPlayer) 0.50f else 0.22f),
            )
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (lockScreenPlayer) 0.34f else 0.12f),
                                Color(0xFF141827).copy(alpha = 0.92f),
                                Color(0xFF090A0F),
                            ),
                            center = Offset(260f, 120f),
                            radius = 650f,
                        ),
                    ),
            )
        }

        // Animated artwork shimmer when enabled
        if (lockScreenPlayer && lockScreenAnimatedArtwork) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.08f * (0.5f + 0.5f * sin(phase * 2f * PI.toFloat()))),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }

        // Subtle scrim for crisp legibility
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.22f),
                            Color.Black.copy(alpha = 0.55f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (lockScreenPlayer) 1f else 0.48f)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: label + live status chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.lock_screen_preview_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (!lockScreenPlayer) {
                        PreviewMiniBadge(stringResource(R.string.lock_screen_preview_off), accent = Color(0xFFFF8A80))
                    } else {
                        if (lockScreenAnimatedArtwork) {
                            PreviewMiniBadge(stringResource(R.string.lock_screen_preview_motion), accent = accent)
                        }
                        if (lockScreenKeepAwake) {
                            PreviewMiniBadge(stringResource(R.string.lock_screen_preview_awake), accent = Color(0xFFFFD54F))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Clock layout (Large vs Compact)
            AnimatedContent(
                targetState = lockScreenLargeClock,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "lockClockPreview",
            ) { large ->
                if (large) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Tue, Dec 29",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                        Text(
                            text = "7:35",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.88f),
                            lineHeight = 34.sp,
                        )
                    }
                } else {
                    Text(
                        text = "7:35 · Tue, Dec 29",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Notification pills above artwork (when enabled)
            if (lockScreenNotifications) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    PreviewNotifPill(
                        label = if (notifAccessGranted) "Messages · 2 new" else stringResource(R.string.lock_screen_preview_notif_access),
                        warning = !notifAccessGranted,
                    )
                    if (notifAccessGranted) {
                        PreviewNotifPill(label = "Calendar · 8:00")
                    }
                }
            }

            // Artwork frame (3:4 Tall vs 1:1 Square)
            val artWidth = if (lockScreenTallArtwork) 62.dp else 66.dp
            val artHeight = if (lockScreenTallArtwork) 82.dp else 66.dp
            Box(
                modifier = Modifier
                    .size(width = artWidth, height = artHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (!artworkUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(26.dp),
                    )
                }
                if (lockScreenAnimatedArtwork) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Frosted glass media card matching LockScreenNowPlaying
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(7.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("0:53", fontSize = 9.sp, color = Color.White.copy(alpha = 0.65f))
                    PreviewLockSeekbar(
                        style = effectiveSeekbar,
                        accent = accent,
                        phase = phase,
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp),
                    )
                    Text("2:40", fontSize = 9.sp, color = Color.White.copy(alpha = 0.65f))
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastRewind,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (lockScreenWhenPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Quick actions row (Flashlight + YouPlay)
            if (lockScreenQuickActions) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PreviewQuickCircle(Icons.Rounded.FlashlightOn)
                    PreviewQuickCircle(Icons.Rounded.PlayArrow)
                }
            }
        }
    }
}

@Composable
private fun PreviewMiniBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(0.6.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
        )
    }
}

@Composable
private fun PreviewNotifPill(label: String, warning: Boolean = false) {
    val tint = if (warning) Color(0xFFFFB74D) else Color.White
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = if (warning) 0.12f else 0.14f))
            .border(0.7.dp, tint.copy(alpha = if (warning) 0.45f else 0.22f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Notifications,
            contentDescription = null,
            tint = tint.copy(alpha = 0.9f),
            modifier = Modifier.size(10.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 9.5.sp,
            color = tint.copy(alpha = 0.92f),
            maxLines = 1,
        )
    }
}

@Composable
private fun PreviewQuickCircle(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .border(0.7.dp, Color.White.copy(alpha = 0.24f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(12.dp),
        )
    }
}

@Composable
private fun PreviewLockSeekbar(
    style: ProgressBarStyle,
    accent: Color,
    phase: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val midY = size.height / 2f
        val progressX = size.width * 0.44f
        val trackColor = Color.White.copy(alpha = 0.26f)

        when (style) {
            ProgressBarStyle.IOS -> {
                val h = 4.dp.toPx()
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, midY - h / 2f),
                    size = Size(size.width, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, midY - h / 2f),
                    size = Size(progressX, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
            }

            ProgressBarStyle.COLOR_OS -> {
                val h = 4.dp.toPx()
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, midY - h / 2f),
                    size = Size(size.width, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(listOf(accent.copy(alpha = 0.72f), Color.White)),
                    topLeft = Offset(0f, midY - h / 2f),
                    size = Size(progressX, h),
                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                )
                // Glowing comet tip + drifting sparks behind tip
                drawCircle(
                    color = accent.copy(alpha = 0.35f),
                    radius = 7.dp.toPx(),
                    center = Offset(progressX, midY),
                )
                drawCircle(
                    color = Color.White,
                    radius = 3.2.dp.toPx(),
                    center = Offset(progressX, midY),
                )
                for (i in 1..3) {
                    val drift = ((phase + i * 0.28f) % 1f)
                    val sx = progressX - drift * 22.dp.toPx()
                    val sy = midY + sin((drift * 6f + i).toDouble()).toFloat() * 3.dp.toPx()
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - drift) * 0.75f),
                        radius = (1.5f * (1f - drift * 0.5f)).dp.toPx(),
                        center = Offset(sx, sy),
                    )
                }
            }

            ProgressBarStyle.SAMY_WAVE, ProgressBarStyle.ONE_UI, ProgressBarStyle.AURORA_SILK -> {
                drawLine(
                    color = trackColor,
                    start = Offset(progressX, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                val path = Path()
                val amp = if (style == ProgressBarStyle.AURORA_SILK) 3.8.dp.toPx() else 3.dp.toPx()
                val freq = if (style == ProgressBarStyle.ONE_UI) 0.28f else 0.20f
                val step = 2.dp.toPx()
                var x = 0f
                while (x <= progressX) {
                    val y = midY + sin((x * freq + phase * 2f * PI.toFloat()).toDouble()).toFloat() * amp
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += step
                }
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(
                        listOf(
                            accent,
                            if (style == ProgressBarStyle.AURORA_SILK) Color(0xFF80DEEA) else Color.White,
                        ),
                    ),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                )
                drawCircle(
                    color = Color.White,
                    radius = 3.2.dp.toPx(),
                    center = Offset(progressX, midY),
                )
            }
        }
    }
}
