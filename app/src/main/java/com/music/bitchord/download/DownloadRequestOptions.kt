package com.music.bitchord.download

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DownloadFormat
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.StreamFormat

/**
 * Per-request download choices picked in the download options sheet (or derived
 * from defaults for unattended sync).
 *
 * When [sourceConfigId] is null, Auto mode walks enabled sources in priority order.
 * When [sourceConfigId] is non-null, the download is **strict** to that source and
 * fails cleanly if the track isn't available there (never falling back to another
 * source or YouTube).
 */
data class DownloadRequestOptions(
    val sourceConfigId: String? = null,
    val sourceLabel: String? = null,
    val quality: DownloadQuality = DownloadQuality.LOSSLESS,
    val allowQualityFallback: Boolean = true,
    val format: DownloadFormat = DownloadFormat.AUTO,
) {
    val isStrictSource: Boolean get() = sourceConfigId != null

    companion object {
        fun fromSettings(): DownloadRequestOptions = DownloadRequestOptions(
            sourceConfigId = null,
            sourceLabel = null,
            quality = AppSettings.downloadQuality.value,
            allowQualityFallback = true,
            format = AppSettings.downloadFormat.value,
        )

        /**
         * Formats supported cleanly for [kind] without guaranteed container mismatch.
         * Qobuz and Tidal serve FLAC natively, so `M4A` is excluded unless Auto/MP3 is used.
         */
        fun supportedFormatsFor(kind: SourceKind?): List<DownloadFormat> = when (kind) {
            SourceKind.QOBUZ, SourceKind.TIDAL -> listOf(DownloadFormat.AUTO, DownloadFormat.MP3)
            else -> DownloadFormat.entries
        }

        fun coerceFormat(format: DownloadFormat, kind: SourceKind?): DownloadFormat {
            val supported = supportedFormatsFor(kind)
            return if (format in supported) format else DownloadFormat.AUTO
        }

        /**
         * Quality rungs genuinely meaningful for [kind] and [format].
         *
         * Built-in broker lossless sources (Qobuz, Tidal, Apple Music) ignore the request
         * tier and always return lossless FLAC/ALAC; when MP3 transcoding is selected,
         * High/Standard control the LAME target bitrate instead.
         */
        fun supportedQualitiesFor(kind: SourceKind?, format: DownloadFormat): List<DownloadQuality> =
            when (kind) {
                null -> listOf(DownloadQuality.LOSSLESS, DownloadQuality.HIGH, DownloadQuality.STANDARD)
                SourceKind.YOUTUBE -> listOf(DownloadQuality.HIGH, DownloadQuality.STANDARD)
                SourceKind.JIOSAAVN -> if (format == DownloadFormat.MP3) {
                    listOf(DownloadQuality.HIGH, DownloadQuality.STANDARD)
                } else {
                    listOf(DownloadQuality.HIGH)
                }
                SourceKind.TIDAL, SourceKind.QOBUZ, SourceKind.APPLE_MUSIC ->
                    if (format == DownloadFormat.MP3) {
                        listOf(DownloadQuality.HIGH, DownloadQuality.STANDARD)
                    } else {
                        listOf(DownloadQuality.LOSSLESS)
                    }
                SourceKind.ADDON, SourceKind.CUSTOM_MODULE, SourceKind.MODULE ->
                    if (format == DownloadFormat.MP3) {
                        listOf(DownloadQuality.LOSSLESS, DownloadQuality.HIGH, DownloadQuality.STANDARD)
                    } else {
                        listOf(DownloadQuality.LOSSLESS, DownloadQuality.HIGH)
                    }
            }

        fun coerceQuality(
            quality: DownloadQuality,
            kind: SourceKind?,
            format: DownloadFormat,
        ): DownloadQuality {
            val supported = supportedQualitiesFor(kind, format)
            if (quality in supported) return quality
            return when {
                DownloadQuality.HIGH in supported && quality == DownloadQuality.LOSSLESS -> DownloadQuality.HIGH
                DownloadQuality.LOSSLESS in supported && quality != DownloadQuality.LOSSLESS -> DownloadQuality.LOSSLESS
                else -> supported.first()
            }
        }

        /**
         * Whether [streamFormat] satisfies [requested] under [allowQualityFallback].
         * Dolby Atmos counts as meeting a Lossless ask, matching playback & [SourceResolver.forDownload].
         */
        fun satisfiesRequestedQuality(
            streamFormat: StreamFormat,
            requested: DownloadQuality,
            allowQualityFallback: Boolean,
        ): Boolean {
            if (allowQualityFallback) return true
            if (requested == DownloadQuality.LOSSLESS) {
                return streamFormat.isLossless == true || streamFormat.isDolbyAtmos
            }
            return true
        }
    }
}
