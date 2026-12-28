package com.music.bitchord.widget

import android.content.Context
import com.music.bitchord.data.NerdStats

/**
 * Everything a home-screen widget needs to know about playback.
 *
 * Persisted rather than read live, because a widget outlives the app. It is on
 * screen while the process is dead, after a reboot, and in the seconds before a
 * launcher's first update reaches us — none of which a
 * [MediaController][androidx.media3.session.MediaController] can serve, since
 * connecting one means starting [PlaybackService][com.music.bitchord.playback.PlaybackService]
 * just to find out what to draw. So the service writes here whenever the answer
 * changes ([publishWidgetState][com.music.bitchord.playback.PlaybackService]) and
 * the widget only ever reads a file.
 */
internal data class MediaWidgetSnapshot(
    val mediaId: String?,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    /**
     * Whether the transport should show a pause glyph.
     *
     * This tracks `player.playWhenReady`, **not** `player.isPlaying`. The
     * difference matters more here than almost anywhere else in the app: a
     * YouTube track has to be resolved through NewPipe before it can buffer, and
     * that can run for seconds, all of which `isPlaying` spends false. Keyed on
     * it, a widget would answer a tap by leaving the play glyph exactly where it
     * was — the one thing that makes a control feel broken. `playWhenReady`
     * flips the instant the command lands, which is also what the media
     * notification shows.
     */
    val isPlaying: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** Whether the track is liked. Drawn by the 4×1 and Lyric Peek widgets' heart. */
    val isLiked: Boolean = false,
    /** Whether shuffle is on. Drawn by the 4×1 and Vinyl Wide widgets' Shuffle. */
    val shuffleEnabled: Boolean = false,
    /** Verified decoder quality badge (e.g. "Hi-Res FLAC", "FLAC", "320k AAC", "Opus"). */
    val qualityBadge: String? = null,
    /** True when the current [qualityBadge] represents lossless or Hi-Res decoding. */
    val isLossless: Boolean = false,
    /** Playback position snapshot for progress-bar widgets. */
    val positionMs: Long = 0L,
    /** Track duration snapshot for progress-bar widgets. */
    val durationMs: Long = 0L,
    /** Synced lyric trio for the Lyric Peek widget. */
    val lyricPrev: String = "",
    val lyricCurrent: String = "",
    val lyricNext: String = "",
) {
    /** Whether there is a track to draw at all. */
    val hasTrack: Boolean get() = mediaId != null

    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val hasLyrics: Boolean get() = lyricCurrent.isNotBlank()

    companion object {

        val EMPTY = MediaWidgetSnapshot(
            mediaId = null,
            title = "",
            artist = "",
            artworkUrl = null,
            isPlaying = false,
            hasPrevious = false,
            hasNext = false,
        )

        /**
         * Formats a concise, honest badge from live decoder telemetry.
         * Never claims lossless unless [NerdStats.Snapshot.isLossless] is true.
         */
        fun formatQualityBadge(stats: NerdStats.Snapshot?): String? {
            stats ?: return null
            val mime = stats.mimeType?.lowercase().orEmpty()
            return when {
                stats.isDolbyAtmos -> "Dolby Atmos"
                mime.startsWith("audio/dsd") -> mime.removePrefix("audio/").uppercase()
                stats.isHiRes -> "Hi-Res FLAC"
                stats.isLossless -> "FLAC"
                mime.contains("opus") -> stats.bitrateKbps?.let { "Opus · ${it}k" } ?: "Opus"
                mime.contains("mp4a") || mime.contains("aac") -> stats.bitrateKbps?.let { "AAC · ${it}k" } ?: "AAC"
                mime.contains("mpeg") || mime.contains("mp3") -> stats.bitrateKbps?.let { "MP3 · ${it}k" } ?: "MP3"
                mime.contains("vorbis") -> stats.bitrateKbps?.let { "Ogg · ${it}k" } ?: "Ogg"
                stats.bitrateKbps != null -> "${stats.bitrateKbps} kbps"
                else -> null
            }
        }

        fun save(context: Context, snapshot: MediaWidgetSnapshot) {
            prefs(context).edit()
                .putString(KEY_MEDIA_ID, snapshot.mediaId)
                .putString(KEY_TITLE, snapshot.title)
                .putString(KEY_ARTIST, snapshot.artist)
                .putString(KEY_ARTWORK, snapshot.artworkUrl)
                .putBoolean(KEY_PLAYING, snapshot.isPlaying)
                .putBoolean(KEY_HAS_PREVIOUS, snapshot.hasPrevious)
                .putBoolean(KEY_HAS_NEXT, snapshot.hasNext)
                .putBoolean(KEY_LIKED, snapshot.isLiked)
                .putBoolean(KEY_SHUFFLE, snapshot.shuffleEnabled)
                .putString(KEY_QUALITY_BADGE, snapshot.qualityBadge)
                .putBoolean(KEY_IS_LOSSLESS, snapshot.isLossless)
                .putLong(KEY_POSITION_MS, snapshot.positionMs)
                .putLong(KEY_DURATION_MS, snapshot.durationMs)
                .putString(KEY_LYRIC_PREV, snapshot.lyricPrev)
                .putString(KEY_LYRIC_CURRENT, snapshot.lyricCurrent)
                .putString(KEY_LYRIC_NEXT, snapshot.lyricNext)
                .apply()
        }

        fun updateQuality(context: Context, mediaId: String, badge: String?, isLossless: Boolean): Boolean {
            val prefs = prefs(context)
            if (prefs.getString(KEY_MEDIA_ID, null) != mediaId) return false
            val oldBadge = prefs.getString(KEY_QUALITY_BADGE, null)
            val oldLossless = prefs.getBoolean(KEY_IS_LOSSLESS, false)
            if (oldBadge == badge && oldLossless == isLossless) return false
            prefs.edit()
                .putString(KEY_QUALITY_BADGE, badge)
                .putBoolean(KEY_IS_LOSSLESS, isLossless)
                .apply()
            return true
        }

        fun updateLyricsAndProgress(
            context: Context,
            mediaId: String,
            prev: String,
            current: String,
            next: String,
            positionMs: Long,
            durationMs: Long,
        ) {
            val prefs = prefs(context)
            if (prefs.getString(KEY_MEDIA_ID, null) != mediaId) return
            prefs.edit()
                .putString(KEY_LYRIC_PREV, prev)
                .putString(KEY_LYRIC_CURRENT, current)
                .putString(KEY_LYRIC_NEXT, next)
                .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
                .putLong(KEY_DURATION_MS, durationMs.coerceAtLeast(0L))
                .apply()
        }

        fun updateProgress(context: Context, mediaId: String, positionMs: Long, durationMs: Long) {
            val prefs = prefs(context)
            if (prefs.getString(KEY_MEDIA_ID, null) != mediaId) return
            prefs.edit()
                .putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
                .putLong(KEY_DURATION_MS, durationMs.coerceAtLeast(0L))
                .apply()
        }

        /** The last state published by the live playback service. */
        fun load(context: Context): MediaWidgetSnapshot {
            val prefs = prefs(context)
            val mediaId = prefs.getString(KEY_MEDIA_ID, null)
            if (mediaId != null) {
                return MediaWidgetSnapshot(
                    mediaId = mediaId,
                    title = prefs.getString(KEY_TITLE, "").orEmpty(),
                    artist = prefs.getString(KEY_ARTIST, "").orEmpty(),
                    artworkUrl = prefs.getString(KEY_ARTWORK, null),
                    isPlaying = prefs.getBoolean(KEY_PLAYING, false),
                    hasPrevious = prefs.getBoolean(KEY_HAS_PREVIOUS, false),
                    hasNext = prefs.getBoolean(KEY_HAS_NEXT, false),
                    isLiked = prefs.getBoolean(KEY_LIKED, false),
                    shuffleEnabled = prefs.getBoolean(KEY_SHUFFLE, false),
                    qualityBadge = prefs.getString(KEY_QUALITY_BADGE, null),
                    isLossless = prefs.getBoolean(KEY_IS_LOSSLESS, false),
                    positionMs = prefs.getLong(KEY_POSITION_MS, 0L),
                    durationMs = prefs.getLong(KEY_DURATION_MS, 0L),
                    lyricPrev = prefs.getString(KEY_LYRIC_PREV, "").orEmpty(),
                    lyricCurrent = prefs.getString(KEY_LYRIC_CURRENT, "").orEmpty(),
                    lyricNext = prefs.getString(KEY_LYRIC_NEXT, "").orEmpty(),
                )
            }
            return EMPTY
        }

        private fun prefs(context: Context) =
            context.getSharedPreferences("bitchord_widget", Context.MODE_PRIVATE)

        private const val KEY_MEDIA_ID = "media_id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ARTWORK = "artwork"
        private const val KEY_PLAYING = "playing"
        private const val KEY_HAS_PREVIOUS = "has_previous"
        private const val KEY_HAS_NEXT = "has_next"
        private const val KEY_LIKED = "liked"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_QUALITY_BADGE = "quality_badge"
        private const val KEY_IS_LOSSLESS = "is_lossless"
        private const val KEY_POSITION_MS = "position_ms"
        private const val KEY_DURATION_MS = "duration_ms"
        private const val KEY_LYRIC_PREV = "lyric_prev"
        private const val KEY_LYRIC_CURRENT = "lyric_current"
        private const val KEY_LYRIC_NEXT = "lyric_next"
    }
}
