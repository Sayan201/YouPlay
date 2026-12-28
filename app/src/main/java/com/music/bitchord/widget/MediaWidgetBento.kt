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
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Widget #4: **Listening Bento & Quick Mixes** (4×2).
 * Real 7-day listening sparkline from [ListeningStats], 1-tap shortcuts to
 * Supermix / Liked / Library (tapping the listening bars opens Replay), and a Resume pill at the bottom.
 */
class MediaWidgetBento : AppWidgetProvider() {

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

        init {
            com.music.bitchord.util.MemoryPressure.register { lastArt.clear() }
        }

        private const val FALLBACK_W_DP = 280
        private const val FALLBACK_H_DP = 160
        private const val RENDER_TIMEOUT_MS = 8_000L
        private const val MAX_BITMAP_PX = 1_200f

        internal fun refresh(context: Context) {
            val app = context.applicationContext
            refreshJob?.cancel()
            refreshJob = scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(app, MediaWidgetBento::class.java))
                }.getOrNull()
                if (ids == null || ids.isEmpty()) return@launch
                render(app, ids)
            }
        }

        private suspend fun render(context: Context, ids: IntArray) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.load(context)
            val weekMs = runCatching { ListeningStats.recentWeekDailyMs() }.getOrElse { List(7) { 0L } }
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
                    val cover = MediaWidgetArt.loadArtworkBitmap(context, snapshot.artworkUrl, minOf(wPx, hPx))
                    MediaWidgetGlass.renderBento(context, snapshot, weekMs, wPx, hPx, cornerPx, cover)
                }
                val art = drawn ?: lastArt[id]
                if (drawn != null) lastArt[id] = drawn
                runCatching { manager.updateAppWidget(id, views(context, snapshot, art)) }
            }
        }

        private fun views(context: Context, snapshot: MediaWidgetSnapshot, art: Bitmap?): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_bento).apply {
                if (art != null) setImageViewBitmap(R.id.widget_bento_bg, art)
                setTextViewText(
                    R.id.widget_bento_resume_title,
                    if (snapshot.hasTrack) "Resume • ${snapshot.title}" else context.getString(R.string.widget_open_bitchord),
                )
                setTextViewText(
                    R.id.widget_bento_resume_artist,
                    if (snapshot.hasTrack) snapshot.artist else context.getString(R.string.widget_nothing_played),
                )
                setImageViewResource(
                    R.id.widget_toggle,
                    if (snapshot.isPlaying) R.drawable.ic_widget_pause_dark else R.drawable.ic_widget_play_dark,
                )
                setOnClickPendingIntent(R.id.widget_toggle, MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE))
                setOnClickPendingIntent(R.id.widget_bento_supermix, shortcutIntent(context, 31, PlayerDeepLink.DEST_SUPERMIX))
                setOnClickPendingIntent(R.id.widget_bento_liked, shortcutIntent(context, 32, PlayerDeepLink.DEST_LIKED))
                setOnClickPendingIntent(R.id.widget_bento_replay, shortcutIntent(context, 33, PlayerDeepLink.DEST_LIBRARY))
                val open = PendingIntent.getActivity(
                    context,
                    30,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_bento_resume_bar, open)
                setOnClickPendingIntent(R.id.widget_bento_stats_tap, shortcutIntent(context, 34, PlayerDeepLink.DEST_REPLAY))
            }

        private fun shortcutIntent(context: Context, requestCode: Int, dest: String): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(PlayerDeepLink.EXTRA_WIDGET_DESTINATION, dest),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
