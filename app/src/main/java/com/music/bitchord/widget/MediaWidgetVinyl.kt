package com.music.bitchord.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.music.bitchord.MainActivity
import com.music.bitchord.R
import com.music.bitchord.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Widget #1: **Vinyl Sleeve Glass Card** (2×2 & 4×2 resizable).
 * Displays the album cover sleeve with a glossy vinyl disc peeking out the right,
 * verified audio quality badge (`Hi-Res FLAC` / `FLAC` / `Opus` / etc.), and
 * a Comet-style progress bar over adaptive dark glass.
 */
abstract class MediaWidgetVinyl : AppWidgetProvider() {

    protected abstract val fallbackWidthDp: Int
    protected abstract val fallbackHeightDp: Int

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle?,
    ) {
        renderAsync(context, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) lastArt.remove(id)
    }

    override fun onDisabled(context: Context) {
        lastArt.clear()
        MediaWidget.clearArtIfUnused(context)
    }

    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        val fw = fallbackWidthDp
        val fh = fallbackHeightDp
        scope.launch {
            try {
                render(app, ids, fw, fh)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val lastArt = ConcurrentHashMap<Int, Bitmap>()
        @Volatile private var refreshJob: kotlinx.coroutines.Job? = null

        init {
            com.music.bitchord.util.MemoryPressure.register { lastArt.clear() }
        }
        private val PROVIDERS = listOf(
            MediaWidgetVinylSquare::class.java to (150 to 150),
            MediaWidgetVinylWide::class.java to (280 to 136),
        )
        private const val WIDE_MIN_DP = 215
        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val MAX_BITMAP_PX = 1_200f
        private const val ALPHA_ENABLED = 255
        private const val ALPHA_DISABLED = 90

        internal fun refresh(context: Context) {
            val app = context.applicationContext
            refreshJob?.cancel()
            refreshJob = scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                for ((provider, dims) in PROVIDERS) {
                    val ids = runCatching {
                        manager.getAppWidgetIds(ComponentName(app, provider))
                    }.getOrNull()
                    if (ids == null || ids.isEmpty()) continue
                    render(app, ids, dims.first, dims.second)
                }
            }
        }

        private suspend fun render(context: Context, ids: IntArray, fallbackW: Int, fallbackH: Int) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            for (id in ids) {
                val (wDp, hDp) = measureDp(context, manager, id, fallbackW, fallbackH)
                val isWide = wDp >= WIDE_MIN_DP
                val density = context.resources.displayMetrics.density
                val rawW = (wDp * density).roundToInt().coerceAtLeast(1)
                val rawH = (hDp * density).roundToInt().coerceAtLeast(1)
                val scale = (MAX_BITMAP_PX / maxOf(rawW, rawH)).coerceAtMost(1f)
                val wPx = (rawW * scale).roundToInt().coerceAtLeast(1)
                val hPx = (rawH * scale).roundToInt().coerceAtLeast(1)
                val cornerPx = context.resources.getDimension(R.dimen.widget_corner_radius) * scale

                val drawn = withTimeoutOrNull(RENDER_TIMEOUT_MS) {
                    val cover = MediaWidgetArt.loadArtworkBitmap(context, snapshot.artworkUrl, minOf(wPx, hPx))
                    MediaWidgetGlass.renderVinyl(context, snapshot, wPx, hPx, cornerPx, isWide, cover, density * scale)
                }
                val art = drawn ?: lastArt[id]
                if (drawn != null) lastArt[id] = drawn
                runCatching { manager.updateAppWidget(id, views(context, snapshot, isWide, art)) }
            }
        }

        private fun views(
            context: Context,
            snapshot: MediaWidgetSnapshot,
            isWide: Boolean,
            art: Bitmap?,
        ): RemoteViews {
            val layout = if (isWide) R.layout.widget_vinyl_wide else R.layout.widget_vinyl_compact
            return RemoteViews(context.packageName, layout).apply {
                if (art != null) setImageViewBitmap(R.id.widget_vinyl_bg, art)
                setTextViewText(
                    R.id.widget_title,
                    if (snapshot.hasTrack) snapshot.title else context.getString(R.string.widget_nothing_played),
                )
                setTextViewText(
                    R.id.widget_artist,
                    if (snapshot.hasTrack) snapshot.artist else context.getString(R.string.widget_open_bitchord),
                )
                setImageViewResource(
                    R.id.widget_toggle,
                    if (snapshot.isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark,
                )
                setContentDescription(
                    R.id.widget_toggle,
                    context.getString(if (snapshot.isPlaying) R.string.widget_pause else R.string.widget_play),
                )
                setInt(R.id.widget_previous, "setImageAlpha", if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED)
                setInt(R.id.widget_next, "setImageAlpha", if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED)
                setInt(R.id.widget_toggle, "setImageAlpha", if (snapshot.hasTrack) ALPHA_ENABLED else ALPHA_DISABLED)
                setOnClickPendingIntent(R.id.widget_toggle, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE))
                setOnClickPendingIntent(R.id.widget_previous, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS))
                setOnClickPendingIntent(R.id.widget_next, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT))
                if (isWide) {
                    setInt(R.id.widget_shuffle, "setImageAlpha", if (snapshot.shuffleEnabled) ALPHA_ENABLED else ALPHA_DISABLED)
                    setOnClickPendingIntent(R.id.widget_shuffle, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_SHUFFLE))
                } else {
                    val badge = snapshot.qualityBadge?.takeIf { it.isNotBlank() }
                    if (badge != null) {
                        setViewVisibility(R.id.widget_quality_pill, View.VISIBLE)
                        setTextViewText(R.id.widget_quality_pill, badge)
                        setInt(
                            R.id.widget_quality_pill,
                            "setBackgroundResource",
                            if (snapshot.isLossless) R.drawable.widget_quality_pill_lossless else R.drawable.widget_quality_pill,
                        )
                    } else {
                        setViewVisibility(R.id.widget_quality_pill, View.GONE)
                    }
                }
                val open = PendingIntent.getActivity(
                    context,
                    REQUEST_OPEN_VINYL,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_vinyl_root, open)
            }
        }

        private fun measureDp(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            fallbackW: Int,
            fallbackH: Int,
        ): Pair<Int, Int> {
            val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val w = options?.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                ?.takeIf { it > 0 } ?: fallbackW
            val h = options?.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                ?.takeIf { it > 0 } ?: fallbackH
            return w to h
        }

        private const val REQUEST_OPEN_VINYL = 21
    }
}

class MediaWidgetVinylSquare : MediaWidgetVinyl() {
    override val fallbackWidthDp = 150
    override val fallbackHeightDp = 150
}

class MediaWidgetVinylWide : MediaWidgetVinyl() {
    override val fallbackWidthDp = 280
    override val fallbackHeightDp = 136
}
