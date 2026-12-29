package com.music.bitchord.data.sources

import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.bitchord.data.sources.lossless.VerificationRequired
import com.music.bitchord.playback.StreamContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * The built-in Tidal or Qobuz source. Silent — no search, no stream — until the listener has
 * passed the broker's one-time check from the sources screen, so an unverified source costs the
 * resolver nothing.
 */
class LosslessSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    val provider: LosslessProvider = providerFor(config.kind)

    override val configId: String get() = config.id
    override val kind: SourceKind get() = config.kind
    override val displayName: String get() = config.label.ifBlank { kind.label }

    override suspend fun health(): SourceHealth =
        if (provider.session.verified.value) SourceHealth.Ok("Verified") else SourceHealth.Rejected("Verifies when turned on")

    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
    ): List<Song> {
        if (!provider.session.verified.value) return emptyList()
        return provider.search(query, limit).map { track ->
            Song(
                videoId = SourceRegistry.trackKey(config.id, track.id),
                title = track.title,
                artist = track.artist.ifBlank { "Unknown Artist" },
                albumName = track.album,
                thumbnailUrl = track.coverUrl,
                durationText = track.durationSec?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" },
                sourceQuality = "LOSSLESS",
                isExplicit = track.explicit,
            )
        }
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        if (!provider.session.verified.value) return null
        val stream = try {
            provider.stream(trackId)
        } catch (e: VerificationRequired) {
            TrackLog.w(TAG, "${provider.label}: verification ended (run out or broker wants its captcha); verify again on the Sources screen")
            return null
        } ?: return null
        stream.transport?.let { StreamContainer.declare(stream.url, it) }
        val host = runCatching { java.net.URI(stream.url).host?.lowercase().orEmpty() }.getOrDefault("")
        val headers = if (host == "api.zarz.moe" || host == "media.zarz.moe") {
            mapOf("User-Agent" to LosslessProvider.userAgent)
        } else {
            emptyMap()
        }
        TrackLog.d(TAG, "  ✓ ${provider.label} ${stream.format.summary} ${stream.url.take(96)}")
        return SourceStream(url = stream.url, format = stream.format, headers = headers)
    }

    companion object {
        private const val TAG = "YouPlay"

        fun providerFor(kind: SourceKind): LosslessProvider = when (kind) {
            SourceKind.QOBUZ -> LosslessProvider.Qobuz
            SourceKind.APPLE_MUSIC -> LosslessProvider.AppleMusic
            else -> LosslessProvider.Tidal
        }

        /**
         * The switch is the only control, on every platform: turning it on always verifies afresh (the old session
         * is dropped first), turning it off drops the session. Returns the provider to verify, or null.
         */
        fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
            provider.session.forget()
            return provider.takeIf { on }
        }

        /** [provider]'s session losses, starting with one already standing when collection begins. */
        fun lossesOf(provider: LosslessProvider): Flow<Unit> =
            com.music.bitchord.data.sources.lossless.LosslessWatch.lossesOf(provider)

        fun kindOf(provider: LosslessProvider): SourceKind = when (provider) {
            LosslessProvider.Qobuz -> SourceKind.QOBUZ
            LosslessProvider.AppleMusic -> SourceKind.APPLE_MUSIC
            else -> SourceKind.TIDAL
        }

        /** Whether lossless is in use on the phones: the quality for the connection in hand asks for it. */
        val losslessInUse: Flow<Boolean> = combine(
            AppSettings.audioQualityWifi, AppSettings.audioQualityCellular,
            AppSettings.meteredConnection,
        ) { _, _, _ -> AppSettings.effectiveAudioQuality == AudioQuality.LOSSLESS }

        /** Switches every [provider] row off in [SourceRegistry]; true when one was on. */
        private fun switchOffInRegistry(provider: LosslessProvider): Boolean {
            val on = SourceRegistry.configs.value.filter { it.kind == kindOf(provider) && it.enabled }
            on.forEach { SourceRegistry.setEnabled(it.id, false) }
            return on.isNotEmpty()
        }

        /** How often a held session's end date is compared with the clock. */
        const val CHECK_EVERY_MS = com.music.bitchord.data.sources.lossless.LosslessWatch.CHECK_EVERY_MS

        /**
         * A lost session switches its source off at once and notifies once lossless is in use, then
         * watches the clock every [CHECK_EVERY_MS]. See [com.music.bitchord.data.sources.lossless.LosslessWatch].
         */
        fun watchExpiry(
            scope: CoroutineScope,
            inUse: Flow<Boolean> = losslessInUse,
            switchOff: (LosslessProvider) -> Boolean = ::switchOffInRegistry,
            notify: suspend (LosslessProvider) -> Unit,
        ) = com.music.bitchord.data.sources.lossless.LosslessWatch.watchExpiry(scope, inUse, switchOff, notify)
    }
}
