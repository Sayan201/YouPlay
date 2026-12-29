package com.music.bitchord.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.DownloadFormat
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.sources.LosslessSource
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.SourceStream
import com.music.bitchord.data.sources.StreamFormat
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.download.DownloadRequestOptions
import com.music.bitchord.download.DownloadStore
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.screens.localizedLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private data class DownloadSourceOption(
    val configId: String,
    val displayName: String,
    val kind: SourceKind,
    val badges: List<String>,
    val needsVerification: Boolean,
)

/**
 * Mornye-style download picker rendered on [GlassBottomSheetOverlay].
 *
 * - For a **single song** ([song] != null), probes all enabled/verified sources plus
 *   YouTube in parallel and streams every available exact quality row live so one tap
 *   downloads that exact stream (with zero double-lookup or silent fallback).
 * - For **batches** ([song] == null), offers the Auto / strict-source + quality + format
 *   controls without flooding brokers up front.
 */
@Composable
fun DownloadOptionsSheet(
    title: String,
    songCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (DownloadRequestOptions) -> Unit,
    song: Song? = null,
) {
    if (song != null && songCount == 1) {
        SingleSongLiveDownloadSheet(
            song = song,
            title = title,
            onDismiss = onDismiss,
            onConfirm = onConfirm,
        )
        return
    }
    BatchDownloadOptionsSheet(
        title = title,
        songCount = songCount,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
private fun SingleSongLiveDownloadSheet(
    song: Song,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (DownloadRequestOptions) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val probeEntries = remember(song.videoId) { mutableStateMapOf<String, SourceResolver.DownloadProbeEntry>() }
    var probeGeneration by remember(song.videoId) { mutableIntStateOf(0) }
    var probing by remember(song.videoId) { mutableStateOf(true) }

    val youtubeConfig = remember(configs) {
        configs.firstOrNull { it.kind == SourceKind.YOUTUBE }
    }
    val youtubeId = youtubeConfig?.id ?: Downloads.YOUTUBE_DIRECT_ID
    val youtubeLabel = youtubeConfig?.displayName ?: "YouTube Music"

    LaunchedEffect(song.videoId, probeGeneration) {
        probing = true
        probeEntries.clear()
        val ytLoading = SourceResolver.DownloadProbeEntry(
            configId = youtubeId,
            displayName = youtubeLabel,
            kind = SourceKind.YOUTUBE,
            state = SourceResolver.DownloadProbeState.Loading,
        )
        probeEntries[youtubeId] = ytLoading
        try {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    launch {
                        SourceResolver.probeDownloadSources(
                            target = TrackMatcher.targetOf(song),
                            isStorable = { DownloadStore.storable(it) != null },
                            onUpdate = { entry ->
                                withContext(Dispatchers.Main.immediate) {
                                    probeEntries[entry.configId] = entry
                                }
                            },
                        )
                    }
                    launch {
                        var timedOut = true
                        val ytStream = withTimeoutOrNull(20_000L) {
                            try {
                                StreamResolver.resolveForDownload(
                                    videoId = song.videoId,
                                    maxKbps = DownloadQuality.HIGH.maxKbps,
                                    requireM4a = false,
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }.also { timedOut = false }
                        }
                        val state = when {
                            timedOut -> SourceResolver.DownloadProbeState.Unavailable("Timed out", timedOut = true)
                            ytStream == null -> SourceResolver.DownloadProbeState.Unavailable("Not found")
                            else -> {
                                val mime = ytStream.mimeType.lowercase()
                                val codecLabel = when {
                                    "opus" in mime -> "opus"
                                    "mp4" in mime || "aac" in mime || ytStream.downloadExtension == "m4a" -> "m4a"
                                    else -> ytStream.downloadExtension
                                }
                                SourceResolver.DownloadProbeState.Available(
                                    SourceStream(
                                        url = ytStream.url,
                                        format = StreamFormat(
                                            codec = codecLabel,
                                            kbps = ytStream.kbps.takeIf { it > 0 },
                                        ),
                                    ),
                                )
                            }
                        }
                        withContext(Dispatchers.Main.immediate) {
                            probeEntries[youtubeId] = ytLoading.copy(state = state)
                        }
                    }
                }
            }
        } finally {
            probing = false
        }
    }

    val allEntries = probeEntries.values.toList()
    val availableEntries = allEntries
        .filter { it.state is SourceResolver.DownloadProbeState.Available }
        .sortedByDescending { entry ->
            val fmt = (entry.state as SourceResolver.DownloadProbeState.Available).stream.format
            qualityRankScore(fmt, entry.kind)
        }
    val loadingEntries = allEntries
        .filter { it.state is SourceResolver.DownloadProbeState.Loading }
        .sortedBy { it.kind.rank }
    val unavailableEntries = allEntries
        .filter { it.state is SourceResolver.DownloadProbeState.Unavailable }
        .sortedWith(
            compareBy<SourceResolver.DownloadProbeEntry> {
                (it.state as SourceResolver.DownloadProbeState.Unavailable).needsVerification
            }.thenBy { it.kind.rank },
        )
    val stillLoading = probing || loadingEntries.isNotEmpty()

    GlassBottomSheetOverlay(
        onDismiss = onDismiss,
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 22.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { song.title },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (stillLoading) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 1.6.dp,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = if (availableEntries.isEmpty()) {
                                    stringResource(R.string.download_probe_checking)
                                } else {
                                    pluralStringResource(
                                        R.plurals.download_probe_available_count,
                                        availableEntries.size,
                                        availableEntries.size,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        } else {
                            Text(
                                text = if (availableEntries.isEmpty()) {
                                    stringResource(R.string.download_probe_none_found)
                                } else {
                                    pluralStringResource(
                                        R.plurals.download_probe_available_count,
                                        availableEntries.size,
                                        availableEntries.size,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (availableEntries.isEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
                IconButton(
                    enabled = !stillLoading,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        probeGeneration++
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.download_probe_retry),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = if (stillLoading) 0.35f else 0.9f,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableEntries.forEach { entry ->
                    val available = entry.state as SourceResolver.DownloadProbeState.Available
                    val fmt = available.stream.format
                    ProbedQualityRow(
                        entry = entry,
                        format = fmt,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (entry.kind != SourceKind.YOUTUBE) {
                                Downloads.rememberProbedStream(song.videoId, entry.configId, available.stream)
                            }
                            onConfirm(
                                DownloadRequestOptions(
                                    sourceConfigId = entry.configId,
                                    sourceLabel = entry.displayName,
                                    quality = if (fmt.isLossless == true || fmt.isDolbyAtmos) {
                                        DownloadQuality.LOSSLESS
                                    } else {
                                        DownloadQuality.HIGH
                                    },
                                    allowQualityFallback = entry.kind == SourceKind.YOUTUBE,
                                    format = DownloadFormat.AUTO,
                                ),
                            )
                        },
                    )
                }

                loadingEntries.forEach { entry ->
                    ProbedLoadingRow(entry = entry)
                }

                unavailableEntries.forEach { entry ->
                    val state = entry.state as SourceResolver.DownloadProbeState.Unavailable
                    val reasonText = when {
                        state.needsVerification -> stringResource(R.string.download_source_verify_needed)
                        state.timedOut -> stringResource(R.string.download_probe_timed_out)
                        state.reason == "Not found" -> stringResource(R.string.download_probe_not_found, entry.displayName)
                        else -> state.reason
                    }
                    SourceChoiceRow(
                        icon = iconForSource(entry.kind),
                        title = entry.displayName,
                        subtitle = reasonText,
                        badges = emptyList(),
                        selected = false,
                        enabled = false,
                        warning = state.needsVerification,
                        onClick = {},
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbedQualityRow(
    entry: SourceResolver.DownloadProbeEntry,
    format: StreamFormat,
    onClick: () -> Unit,
) {
    val tier = qualityTierLabel(format)
    val spec = formatSpecLabel(format)
    val isHiResOrLossless = format.isLossless == true || format.isDolbyAtmos
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isHiResOrLossless) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                },
            )
            .border(
                1.dp,
                if (isHiResOrLossless) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.52f)
                } else {
                    Color.White.copy(alpha = 0.10f)
                },
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = iconForSource(entry.kind),
            contentDescription = null,
            tint = if (isHiResOrLossless) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = tier,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
                if (spec != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = spec,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = stringResource(R.string.download),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ProbedLoadingRow(entry: SourceResolver.DownloadProbeEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = iconForSource(entry.kind),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.download_probe_checking_one),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
            )
        }
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            strokeWidth = 1.6.dp,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun qualityRankScore(format: StreamFormat, kind: SourceKind): Int {
    val hiRes = format.isLossless == true && ((format.bitDepth ?: 0) > 16 || (format.sampleRateHz ?: 0) > 48_000)
    return when {
        hiRes -> 5_000_000 + (format.sampleRateHz ?: 0)
        format.isLossless == true -> 4_000_000 + (format.sampleRateHz ?: 0)
        format.isDolbyAtmos -> 3_000_000
        else -> 1_000_000 + (format.kbps ?: 0) * 100 - kind.rank
    }
}

private fun qualityTierLabel(format: StreamFormat): String {
    val hiRes = format.isLossless == true && ((format.bitDepth ?: 0) > 16 || (format.sampleRateHz ?: 0) > 48_000)
    return when {
        hiRes -> "Hi-Res Lossless"
        format.isLossless == true -> "Lossless"
        format.isDolbyAtmos -> "Dolby Atmos"
        format.kbps != null -> "${format.kbps} kbps"
        else -> format.codec?.uppercase()?.ifBlank { "Audio" } ?: "Audio"
    }
}

private fun formatSpecLabel(format: StreamFormat): String? {
    val parts = buildList {
        format.bitDepth?.let { if (it > 0) add("${it}-bit") }
        format.sampleRateHz?.let { hz ->
            if (hz > 0) {
                val khz = hz / 1000f
                add(if (khz % 1f == 0f) "${khz.toInt()} kHz" else "%.1f kHz".format(khz))
            }
        }
        format.codec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun BatchDownloadOptionsSheet(
    title: String,
    songCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (DownloadRequestOptions) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()

    val sourceOptions = remember(configs) {
        configs
            .filter { it.enabled && it.isComplete && it.allowDownloads && !it.awaitsLosslessOutput }
            .sortedBy { it.kind.rank }
            .map { config ->
                val needsVerification = if (config.kind.isLossless) {
                    !LosslessSource.providerFor(config.kind).session.verified.value
                } else {
                    false
                }
                DownloadSourceOption(
                    configId = config.id,
                    displayName = config.displayName,
                    kind = config.kind,
                    badges = config.kind.labels.take(3),
                    needsVerification = needsVerification,
                )
            }
    }
    val autoChainLabel = remember(sourceOptions) {
        sourceOptions.filterNot { it.needsVerification }
            .joinToString(" → ") { it.displayName }
            .ifBlank { "YouTube Music" }
    }

    var selectedSourceId by remember { mutableStateOf<String?>(null) }
    var selectedFormat by remember { mutableStateOf(AppSettings.downloadFormat.value) }
    var selectedQuality by remember {
        mutableStateOf(
            DownloadRequestOptions.coerceQuality(
                AppSettings.downloadQuality.value,
                kind = null,
                format = AppSettings.downloadFormat.value,
            ),
        )
    }
    var allowQualityFallback by remember { mutableStateOf(true) }

    val selectedOption = sourceOptions.firstOrNull { it.configId == selectedSourceId }
    val selectedKind = selectedOption?.kind
    val supportedFormats = remember(selectedKind) {
        DownloadRequestOptions.supportedFormatsFor(selectedKind)
    }
    val supportedQualities = remember(selectedKind, selectedFormat) {
        DownloadRequestOptions.supportedQualitiesFor(selectedKind, selectedFormat)
    }
    val showFallbackToggle = selectedQuality == DownloadQuality.LOSSLESS

    GlassBottomSheetOverlay(
        onDismiss = onDismiss,
    ) { requestDismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 22.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.download_options_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = if (songCount > 1) {
                            pluralStringResource(R.plurals.download_options_batch_subtitle, songCount, songCount, title)
                        } else {
                            title
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            Spacer(Modifier.height(14.dp))

            // Source picker
            SectionHeading(
                text = stringResource(R.string.download_source),
                trailing = if (selectedOption != null) {
                    stringResource(R.string.download_source_strict_hint)
                } else {
                    null
                },
            )
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SourceChoiceRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.download_source_auto),
                    subtitle = autoChainLabel,
                    badges = emptyList(),
                    selected = selectedSourceId == null,
                    enabled = true,
                    warning = false,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedSourceId = null
                        selectedFormat = DownloadRequestOptions.coerceFormat(selectedFormat, null)
                        selectedQuality = DownloadRequestOptions.coerceQuality(selectedQuality, null, selectedFormat)
                        allowQualityFallback = true
                    },
                )

                sourceOptions.forEach { option ->
                    SourceChoiceRow(
                        icon = iconForSource(option.kind),
                        title = option.displayName,
                        subtitle = if (option.needsVerification) {
                            stringResource(R.string.download_source_verify_needed)
                        } else {
                            null
                        },
                        badges = option.badges,
                        selected = selectedSourceId == option.configId,
                        enabled = !option.needsVerification,
                        warning = option.needsVerification,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedSourceId = option.configId
                            selectedFormat = DownloadRequestOptions.coerceFormat(selectedFormat, option.kind)
                            selectedQuality = DownloadRequestOptions.coerceQuality(
                                selectedQuality,
                                option.kind,
                                selectedFormat,
                            )
                            // Specific source defaults to strict quality as well.
                            allowQualityFallback = false
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Quality pills
            SectionHeading(text = stringResource(R.string.download_quality))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                supportedQualities.forEach { quality ->
                    OptionPill(
                        label = quality.localizedLabel(),
                        selected = selectedQuality == quality,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedQuality = quality
                        },
                    )
                }
            }
            Text(
                text = qualityDescription(selectedQuality, selectedOption, selectedFormat),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )

            Spacer(Modifier.height(10.dp))

            // Format pills
            SectionHeading(text = stringResource(R.string.download_format))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                supportedFormats.forEach { format ->
                    OptionPill(
                        label = format.localizedLabel(),
                        selected = selectedFormat == format,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedFormat = format
                            selectedQuality = DownloadRequestOptions.coerceQuality(
                                selectedQuality,
                                selectedKind,
                                format,
                            )
                        },
                    )
                }
            }

            // Quality fallback toggle (applies when Lossless is requested)
            if (showFallbackToggle) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            allowQualityFallback = !allowQualityFallback
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.download_auto_quality_fallback),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = if (selectedOption != null) {
                                stringResource(
                                    R.string.download_auto_quality_fallback_source,
                                    selectedOption.displayName,
                                )
                            } else {
                                stringResource(R.string.download_auto_quality_fallback_auto)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    IosSwitch(
                        checked = allowQualityFallback,
                        onCheckedChange = { allowQualityFallback = it },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Primary action
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirm(
                        DownloadRequestOptions(
                            sourceConfigId = selectedOption?.configId,
                            sourceLabel = selectedOption?.displayName,
                            quality = selectedQuality,
                            allowQualityFallback = if (showFallbackToggle) allowQualityFallback else false,
                            format = selectedFormat,
                        ),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(50.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (songCount > 1) {
                        pluralStringResource(R.plurals.download_n_songs_button, songCount, songCount)
                    } else {
                        stringResource(R.string.download)
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SourceChoiceRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    badges: List<String>,
    selected: Boolean,
    enabled: Boolean,
    warning: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            Color.White.copy(alpha = 0.05f)
        },
        label = "dl_src_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        } else {
            Color.White.copy(alpha = 0.09f)
        },
        label = "dl_src_border",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.52f)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (warning) Icons.Rounded.WarningAmber else icon,
            contentDescription = null,
            tint = when {
                warning -> Color(0xFFFFB74D)
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                badges.forEach { badge ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (warning) Color(0xFFFFB74D) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun OptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        } else {
            Color.White.copy(alpha = 0.06f)
        },
        label = "dl_pill_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
        } else {
            Color.White.copy(alpha = 0.09f)
        },
        label = "dl_pill_border",
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun qualityDescription(
    quality: DownloadQuality,
    source: DownloadSourceOption?,
    format: DownloadFormat,
): String = when {
    format == DownloadFormat.MP3 -> when (quality) {
        DownloadQuality.STANDARD -> stringResource(R.string.download_quality_mp3_standard)
        else -> stringResource(R.string.download_quality_mp3_high)
    }
    source != null && source.kind == SourceKind.YOUTUBE -> when (quality) {
        DownloadQuality.STANDARD -> quality.detail
        else -> stringResource(R.string.download_quality_youtube_high)
    }
    source != null && source.kind == SourceKind.QOBUZ -> stringResource(R.string.download_quality_qobuz_flac)
    source != null && source.kind == SourceKind.TIDAL -> stringResource(R.string.download_quality_tidal_flac)
    source != null && source.kind == SourceKind.APPLE_MUSIC -> stringResource(R.string.download_quality_apple_alac)
    source != null && source.kind == SourceKind.JIOSAAVN -> stringResource(R.string.download_quality_jiosaavn_high)
    else -> quality.detail
}

private fun iconForSource(kind: SourceKind): ImageVector = when (kind) {
    SourceKind.YOUTUBE -> Icons.Rounded.PlayCircle
    SourceKind.JIOSAAVN -> Icons.Rounded.MusicNote
    SourceKind.ADDON -> Icons.Rounded.Extension
    SourceKind.CUSTOM_MODULE, SourceKind.MODULE -> Icons.Rounded.Cloud
    SourceKind.TIDAL, SourceKind.QOBUZ, SourceKind.APPLE_MUSIC -> Icons.Rounded.GraphicEq
}
