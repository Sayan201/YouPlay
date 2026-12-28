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
 * Widget #3: **Lyric Peek Glass** (4×2).
 * Shows the current synced lyric line between previous and next lines,
 * verified audio quality indicator pill (matching Vinyl Sleeve), Comet
 * progress bar, mini cover thumbnail, and heart/transport controls.
 */
class MediaWidgetLyric : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        placed = true
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        placed = ids.isNotEmpty()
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
        placed = false
        lastArt.clear()
        MediaWidget.clearArtIfUnused(context)
    }

    private fun renderAsync(context: Context, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext
        scope.launch {
            try {
                render(app, ids)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val lastArt = ConcurrentHashMap<Int, Bitmap>()
        @Volatile private var refreshJob: kotlinx.coroutines.Job? = null
        @Volatile private var placed: Boolean? = null

        init {
            com.music.bitchord.util.MemoryPressure.register { lastArt.clear() }
        }

        private const val FALLBACK_W_DP = 280
        private const val FALLBACK_H_DP = 148
        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val MAX_BITMAP_PX = 1_200f
        private const val ALPHA_ENABLED = 255
        private const val ALPHA_DISABLED = 90

        internal fun refresh(context: Context) {
            val app = context.applicationContext
            refreshJob?.cancel()
            refreshJob = scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(app, MediaWidgetLyric::class.java))
                }.getOrNull()
                placed = ids != null && ids.isNotEmpty()
                if (ids == null || ids.isEmpty()) return@launch
                render(app, ids)
            }
        }

        internal fun hasPlacedWidgets(context: Context): Boolean {
            placed?.let { return it }
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return false
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, MediaWidgetLyric::class.java))
            }.getOrNull()
            return (ids != null && ids.isNotEmpty()).also { placed = it }
        }

        private suspend fun render(context: Context, ids: IntArray) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            val density = context.resources.displayMetrics.density
            for (id in ids) {
                val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
                val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val wDp = options?.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                    ?.takeIf { it > 0 } ?: FALLBACK_W_DP
                val hDp = options?.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                    ?.takeIf { it > 0 } ?: FALLBACK_H_DP
                val rawW = (wDp * density).roundToInt().coerceAtLeast(1)
                val rawH = (hDp * density).roundToInt().coerceAtLeast(1)
                val scale = (MAX_BITMAP_PX / maxOf(rawW, rawH)).coerceAtMost(1f)
                val wPx = (rawW * scale).roundToInt().coerceAtLeast(1)
                val hPx = (rawH * scale).roundToInt().coerceAtLeast(1)
                val cornerPx = context.resources.getDimension(R.dimen.widget_corner_radius) * scale

                val drawn = withTimeoutOrNull(RENDER_TIMEOUT_MS) {
                    val cover = MediaWidgetArt.loadArtworkBitmap(context, snapshot.artworkUrl, maxOf(wPx, hPx))
                    MediaWidgetGlass.renderLyricPeek(context, snapshot, wPx, hPx, cornerPx, cover)
                }
                val art = drawn ?: lastArt[id]
                if (drawn != null) lastArt[id] = drawn
                runCatching { manager.updateAppWidget(id, views(context, snapshot, art)) }
            }
        }

        private fun views(context: Context, snapshot: MediaWidgetSnapshot, art: Bitmap?): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_lyric_peek).apply {
                if (art != null) setImageViewBitmap(R.id.widget_lyric_bg, art)
                setTextViewText(R.id.widget_lyric_prev, snapshot.lyricPrev)
                setTextViewText(
                    R.id.widget_lyric_current,
                    when {
                        snapshot.hasLyrics -> snapshot.lyricCurrent
                        snapshot.hasTrack -> context.getString(R.string.widget_lyrics_waiting)
                        else -> context.getString(R.string.widget_nothing_played)
                    },
                )
                setTextViewText(R.id.widget_lyric_next, snapshot.lyricNext)
                setTextViewText(
                    R.id.widget_title,
                    if (snapshot.hasTrack) snapshot.title else context.getString(R.string.widget_open_bitchord),
                )
                setTextViewText(R.id.widget_artist, if (snapshot.hasTrack) snapshot.artist else "")
                setImageViewResource(
                    R.id.widget_like,
                    if (snapshot.isLiked) R.drawable.ic_widget_heart_filled else R.drawable.ic_widget_heart,
                )
                setImageViewResource(
                    R.id.widget_toggle,
                    if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                )
                setInt(R.id.widget_previous, "setImageAlpha", if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED)
                setInt(R.id.widget_next, "setImageAlpha", if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED)
                setInt(R.id.widget_toggle, "setImageAlpha", if (snapshot.hasTrack) ALPHA_ENABLED else ALPHA_DISABLED)
                setInt(R.id.widget_like, "setImageAlpha", if (snapshot.hasTrack) ALPHA_ENABLED else ALPHA_DISABLED)
                setOnClickPendingIntent(R.id.widget_like, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_LIKE))
                setOnClickPendingIntent(R.id.widget_previous, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS))
                setOnClickPendingIntent(R.id.widget_toggle, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE))
                setOnClickPendingIntent(R.id.widget_next, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT))
                val open = PendingIntent.getActivity(
                    context,
                    REQUEST_OPEN_LYRIC,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_lyric_root, open)
            }

        private const val REQUEST_OPEN_LYRIC = 22
    }
}
