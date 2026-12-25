package com.music.bitchord.playback

import android.os.SystemClock
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sponsorblock.SponsorBlockRepository
import com.music.bitchord.data.sponsorblock.SponsorBlockSkipMode
import com.music.bitchord.data.sponsorblock.SponsorBlockSkipNotice
import com.music.bitchord.data.sponsorblock.SponsorSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Shared in-process state bridging [PlaybackService]'s SponsorBlock skipper with [AndroidPlayerHost].
 */
object SponsorBlockPlaybackBridge {
    private val lock = Any()
    private val _skipNotice = MutableStateFlow<SponsorBlockSkipNotice?>(null)
    val skipNotice: StateFlow<SponsorBlockSkipNotice?> = _skipNotice.asStateFlow()

    private var activeTrackId: String? = null
    private val suppressedUuids = HashSet<String>()

    internal fun onActiveTrackReset(trackId: String?) {
        synchronized(lock) {
            activeTrackId = trackId
            suppressedUuids.clear()
        }
        _skipNotice.value = null
    }

    internal fun suppressForTrack(trackId: String, uuid: String) {
        synchronized(lock) {
            if (activeTrackId == trackId) {
                suppressedUuids.add(uuid)
            }
        }
    }

    internal fun suppressAllForTrack(trackId: String, uuids: Collection<String>) {
        if (uuids.isEmpty()) return
        synchronized(lock) {
            if (activeTrackId == trackId) {
                suppressedUuids.addAll(uuids)
            }
        }
    }

    internal fun suppressedSnapshot(trackId: String): Set<String> = synchronized(lock) {
        if (activeTrackId == trackId) suppressedUuids.toSet() else emptySet()
    }

    internal fun publishNotice(notice: SponsorBlockSkipNotice) {
        _skipNotice.value = notice
    }

    fun suppressAndClearNotice(notice: SponsorBlockSkipNotice) {
        suppressAllForTrack(notice.trackId, notice.skippedUuids)
        if (_skipNotice.value?.segmentUuid == notice.segmentUuid) {
            _skipNotice.value = null
        }
    }

    fun dismissNotice(notice: SponsorBlockSkipNotice? = null) {
        if (notice == null || _skipNotice.value?.segmentUuid == notice.segmentUuid) {
            _skipNotice.value = null
        }
    }
}

/**
 * Coordinates SponsorBlock segment loading, position monitoring, auto-skipping,
 * and manual-scrub tolerance for [PlaybackService].
 */
internal class SponsorBlockPlaybackController(
    private val scope: CoroutineScope,
    private val currentTrackId: () -> String?,
    private val isEligibleForSponsorBlock: () -> Boolean,
    private val isPlaying: () -> Boolean,
    private val currentPositionMs: () -> Long,
    private val currentDurationMs: () -> Long,
    private val seekToMs: (Long) -> Unit,
) {
    private var loadedTrackId: String? = null
    private var segments: List<SponsorSegment> = emptyList()
    private var loadJob: Job? = null
    private var tickerJob: Job? = null
    private var noticeDismissJob: Job? = null

    private var internalSeekTargetMs: Long = -1L
    private var internalSeekUntilElapsedMs: Long = 0L

    fun onTrackChanged(trackId: String?) {
        loadedTrackId = trackId
        segments = emptyList()
        internalSeekTargetMs = -1L
        internalSeekUntilElapsedMs = 0L
        loadJob?.cancel()
        loadJob = null
        tickerJob?.cancel()
        tickerJob = null
        noticeDismissJob?.cancel()
        noticeDismissJob = null
        SponsorBlockPlaybackBridge.onActiveTrackReset(trackId)

        if (trackId != null && shouldRunForCurrentState(trackId)) {
            fetchSegments(trackId)
        }
    }

    fun onPlayingChanged(playing: Boolean) {
        if (playing) {
            ensureActive()
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    fun onSettingsChanged() {
        val enabled = AppSettings.sponsorBlockEnabled.value
        val categories = AppSettings.sponsorBlockCategories.value
        if (!enabled || categories.isEmpty()) {
            loadJob?.cancel()
            loadJob = null
            tickerJob?.cancel()
            tickerJob = null
            noticeDismissJob?.cancel()
            noticeDismissJob = null
            SponsorBlockPlaybackBridge.dismissNotice()
            return
        }
        ensureActive()
    }

    fun onQualitySourceChanged() {
        if (!isEligibleForSponsorBlock()) {
            tickerJob?.cancel()
            tickerJob = null
            SponsorBlockPlaybackBridge.dismissNotice()
        } else {
            ensureActive()
        }
    }

    fun onSeekDiscontinuity(newPositionMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (internalSeekTargetMs >= 0L && now <= internalSeekUntilElapsedMs &&
            abs(newPositionMs - internalSeekTargetMs) <= INTERNAL_SEEK_TOLERANCE_MS
        ) {
            internalSeekTargetMs = -1L
            internalSeekUntilElapsedMs = 0L
            return
        }
        internalSeekTargetMs = -1L
        internalSeekUntilElapsedMs = 0L
        SponsorBlockPlaybackBridge.dismissNotice()

        val trackId = currentTrackId() ?: return
        if (loadedTrackId != trackId || segments.isEmpty()) return
        val containing = SponsorBlockRepository.segmentsContaining(
            segments = segments,
            enabledCategories = AppSettings.sponsorBlockCategories.value,
            positionMs = newPositionMs,
        )
        SponsorBlockPlaybackBridge.suppressAllForTrack(trackId, containing)
    }

    fun release() {
        loadJob?.cancel()
        tickerJob?.cancel()
        noticeDismissJob?.cancel()
        SponsorBlockPlaybackBridge.onActiveTrackReset(null)
    }

    private fun ensureActive() {
        val trackId = currentTrackId() ?: return
        if (!shouldRunForCurrentState(trackId)) {
            tickerJob?.cancel()
            tickerJob = null
            return
        }
        if (loadedTrackId != trackId || (segments.isEmpty() && loadJob?.isActive != true &&
                SponsorBlockRepository.cachedSegments(trackId) == null)
        ) {
            fetchSegments(trackId)
        } else if (segments.isEmpty()) {
            SponsorBlockRepository.cachedSegments(trackId)?.let { cached ->
                segments = cached
            }
        }
        if (segments.isNotEmpty() && isPlaying()) {
            evaluateCurrentPosition()
            startTicker()
        }
    }

    private fun fetchSegments(trackId: String) {
        loadedTrackId = trackId
        val cached = SponsorBlockRepository.cachedSegments(trackId)
        if (cached != null) {
            segments = cached
            if (cached.isNotEmpty() && isPlaying()) {
                evaluateCurrentPosition()
                startTicker()
            }
            return
        }
        loadJob?.cancel()
        loadJob = scope.launch(Dispatchers.IO) {
            val loaded = SponsorBlockRepository.segmentsFor(trackId)
            withContext(Dispatchers.Main) {
                if (loadedTrackId != trackId || currentTrackId() != trackId) return@withContext
                segments = loaded
                if (loaded.isNotEmpty() && isPlaying() && shouldRunForCurrentState(trackId)) {
                    evaluateCurrentPosition()
                    startTicker()
                }
            }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                val trackId = currentTrackId()
                if (trackId == null || !isPlaying() || !shouldRunForCurrentState(trackId) || segments.isEmpty()) {
                    tickerJob = null
                    break
                }
                evaluateCurrentPosition()
            }
        }
    }

    private fun evaluateCurrentPosition() {
        val trackId = currentTrackId() ?: return
        if (!shouldRunForCurrentState(trackId) || segments.isEmpty()) return
        val positionMs = currentPositionMs().coerceAtLeast(0L)
        val durationMs = currentDurationMs().coerceAtLeast(0L)
        val match = SponsorBlockRepository.findSkipMatch(
            segments = segments,
            enabledCategories = AppSettings.sponsorBlockCategories.value,
            positionMs = positionMs,
            suppressedUuids = SponsorBlockPlaybackBridge.suppressedSnapshot(trackId),
            durationMs = durationMs,
        ) ?: return

        SponsorBlockPlaybackBridge.suppressAllForTrack(trackId, match.skippedUuids)
        val isManual = AppSettings.sponsorBlockSkipMode.value == SponsorBlockSkipMode.MANUAL_SKIP
        if (isManual) {
            TrackLog.d(
                "SponsorBlock",
                "Prompting manual skip for ${match.segment.category.apiKey} (${match.segment.startMs}ms -> ${match.targetMs}ms)",
                about = trackId,
            )
            val notice = SponsorBlockSkipNotice(
                trackId = trackId,
                skippedUuids = match.skippedUuids,
                category = match.segment.category,
                skippedFromMs = match.segment.startMs,
                skippedToMs = match.targetMs,
                manual = true,
            )
            SponsorBlockPlaybackBridge.publishNotice(notice)
            noticeDismissJob?.cancel()
            noticeDismissJob = scope.launch(Dispatchers.Main) {
                val remainMs = (match.targetMs - positionMs).coerceIn(3_000L, MANUAL_NOTICE_TIMEOUT_MS)
                delay(remainMs)
                SponsorBlockPlaybackBridge.dismissNotice(notice)
            }
            return
        }

        internalSeekTargetMs = match.targetMs
        internalSeekUntilElapsedMs = SystemClock.elapsedRealtime() + INTERNAL_SEEK_WINDOW_MS
        TrackLog.d(
            "SponsorBlock",
            "Skipping ${match.segment.category.apiKey} (${match.segment.startMs}ms -> ${match.targetMs}ms)",
            about = trackId,
        )
        seekToMs(match.targetMs)

        val notice = SponsorBlockSkipNotice(
            trackId = trackId,
            skippedUuids = match.skippedUuids,
            category = match.segment.category,
            skippedFromMs = match.segment.startMs,
            skippedToMs = match.targetMs,
            manual = false,
        )
        SponsorBlockPlaybackBridge.publishNotice(notice)
        noticeDismissJob?.cancel()
        noticeDismissJob = scope.launch(Dispatchers.Main) {
            delay(NOTICE_TIMEOUT_MS)
            SponsorBlockPlaybackBridge.dismissNotice(notice)
        }
    }

    private fun shouldRunForCurrentState(trackId: String): Boolean {
        if (!AppSettings.sponsorBlockEnabled.value) return false
        if (AppSettings.sponsorBlockCategories.value.isEmpty()) return false
        if (!SponsorBlockRepository.isValidYouTubeVideoId(trackId)) return false
        if (ListenTogether.state.value.controlsLocked) return false
        return isEligibleForSponsorBlock()
    }

    private companion object {
        const val POLL_INTERVAL_MS = 250L
        const val INTERNAL_SEEK_WINDOW_MS = 1_200L
        const val MANUAL_NOTICE_TIMEOUT_MS = 15_000L
        const val INTERNAL_SEEK_TOLERANCE_MS = 1_500L
        const val NOTICE_TIMEOUT_MS = 6_000L
    }
}
