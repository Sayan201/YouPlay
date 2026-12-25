package com.music.bitchord.data.sponsorblock

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

enum class SponsorBlockSkipMode {
    AUTO_SKIP,
    MANUAL_SKIP,
    ;

    companion object {
        fun fromStorage(raw: String?): SponsorBlockSkipMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: AUTO_SKIP
    }
}

enum class SponsorBlockCategory(val apiKey: String) {
    MUSIC_OFFTOPIC("music_offtopic"),
    SPONSOR("sponsor"),
    SELFPROMO("selfpromo"),
    INTERACTION("interaction"),
    INTRO("intro"),
    OUTRO("outro"),
    PREVIEW("preview"),
    FILLER("filler"),
    ;

    companion object {
        fun fromApiKey(raw: String): SponsorBlockCategory? =
            entries.firstOrNull { it.apiKey.equals(raw, ignoreCase = true) }

        fun parseStorageSet(raw: String?): Set<SponsorBlockCategory> {
            if (raw.isNullOrBlank()) return emptySet()
            return raw.split(',')
                .mapNotNull { token ->
                    val trimmed = token.trim()
                    entries.firstOrNull { it.name == trimmed || it.apiKey == trimmed }
                }
                .toSet()
        }

        fun toStorageString(categories: Set<SponsorBlockCategory>): String =
            entries.filter { it in categories }.joinToString(",") { it.name }
    }
}

data class SponsorSegment(
    val uuid: String,
    val category: SponsorBlockCategory,
    val startMs: Long,
    val endMs: Long,
)

data class SponsorSkipMatch(
    val segment: SponsorSegment,
    val skippedUuids: List<String>,
    val skippedEndMs: Long,
    val targetMs: Long,
    val reachesEnd: Boolean,
)

data class SponsorBlockSkipNotice(
    val trackId: String,
    val skippedUuids: List<String>,
    val category: SponsorBlockCategory,
    val skippedFromMs: Long,
    val skippedToMs: Long,
    val manual: Boolean = false,
) {
    val segmentUuid: String get() = skippedUuids.firstOrNull().orEmpty()
}

@Serializable
private data class SponsorBlockVideoPayload(
    @SerialName("videoID") val videoId: String = "",
    val segments: List<SponsorBlockSegmentPayload> = emptyList(),
)

@Serializable
private data class SponsorBlockSegmentPayload(
    val segment: List<Double> = emptyList(),
    @SerialName("UUID") val uuid: String = "",
    val category: String = "",
    val actionType: String = "skip",
)

/**
 * Fetches crowdsourced SponsorBlock skip segments using privacy-preserving
 * 4-character SHA-256 videoId hash prefix lookups and caches results in memory.
 */
object SponsorBlockRepository {
    private const val TAG = "SponsorBlock"
    private const val ENDPOINT = "https://sponsor.ajay.app/api/skipSegments"
    private const val AGENT = "YouPlay (https://github.com/Sayan201/YouPlay)"
    private const val TIMEOUT_SECONDS = 5L
    private const val MAX_CACHE_ENTRIES = 256
    private const val HASH_PREFIX_CHARS = 4
    private const val MIN_SEGMENT_DURATION_MS = 400L
    private const val END_MARGIN_MS = 250L
    private const val ADJACENT_GAP_MS = 250L
    private const val TRACK_END_CLAMP_MS = 100L

    private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val categoriesQueryParam = URLEncoder.encode(
        SponsorBlockCategory.entries.joinToString(prefix = "[", postfix = "]") { "\"${it.apiKey}\"" },
        StandardCharsets.UTF_8.name(),
    )
    private val actionTypesQueryParam = URLEncoder.encode("[\"skip\"]", StandardCharsets.UTF_8.name())

    private val client by lazy {
        Http.client.newBuilder()
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .connectTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, List<SponsorSegment>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorSegment>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val inFlightByPrefix = HashMap<String, CompletableDeferred<Map<String, List<SponsorSegment>>?>>()

    fun isValidYouTubeVideoId(videoId: String?): Boolean =
        !videoId.isNullOrBlank() && videoIdRegex.matches(videoId)

    fun cachedSegments(videoId: String): List<SponsorSegment>? = synchronized(cacheLock) {
        cache[videoId]
    }

    suspend fun segmentsFor(videoId: String): List<SponsorSegment> = segmentsFor(videoId, ::defaultFetch)

    internal suspend fun segmentsFor(
        videoId: String,
        fetcher: (String) -> FetchOutcome,
    ): List<SponsorSegment> {
        if (!isValidYouTubeVideoId(videoId)) return emptyList()
        cachedSegments(videoId)?.let { return it }

        val prefix = sha256Hex(videoId).take(HASH_PREFIX_CHARS)
        var ownDeferred: CompletableDeferred<Map<String, List<SponsorSegment>>?>? = null
        val waitDeferred: CompletableDeferred<Map<String, List<SponsorSegment>>?> = synchronized(cacheLock) {
            cache[videoId]?.let { cached ->
                return@segmentsFor cached
            }
            val existing = inFlightByPrefix[prefix]
            if (existing != null) {
                existing
            } else {
                val created = CompletableDeferred<Map<String, List<SponsorSegment>>?>()
                inFlightByPrefix[prefix] = created
                ownDeferred = created
                created
            }
        }

        if (ownDeferred == null) {
            val resultMap = runCatching { waitDeferred.await() }.getOrNull()
            return resultMap?.get(videoId) ?: cachedSegments(videoId) ?: emptyList()
        }

        val outcome = try {
            withContext(Dispatchers.IO) {
                fetcher(buildPrefixUrl(prefix))
            }
        } catch (_: Throwable) {
            FetchOutcome.Failure
        }

        val resolvedMap: Map<String, List<SponsorSegment>>? = when (outcome) {
            is FetchOutcome.NotFound -> mapOf(videoId to emptyList())
            is FetchOutcome.Success -> parsePrefixResponse(outcome.body)
            is FetchOutcome.Failure -> null
        }

        synchronized(cacheLock) {
            if (resolvedMap != null) {
                for ((id, segments) in resolvedMap) {
                    cache[id] = segments
                }
                if (videoId !in resolvedMap) {
                    cache[videoId] = emptyList()
                }
            }
            inFlightByPrefix.remove(prefix)
        }
        ownDeferred?.complete(resolvedMap)

        val segments = resolvedMap?.get(videoId).orEmpty()
        if (segments.isNotEmpty()) {
            TrackLog.d(
                TAG,
                "Loaded ${segments.size} segment(s) (${segments.joinToString { it.category.apiKey }})",
                about = videoId,
            )
        }
        return segments
    }

    internal fun buildPrefixUrl(prefix: String): String =
        "$ENDPOINT/$prefix?categories=$categoriesQueryParam&actionTypes=$actionTypesQueryParam"

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(v.toString(16))
        }
        return sb.toString()
    }

    internal fun parsePrefixResponse(body: String): Map<String, List<SponsorSegment>> {
        val payloads = runCatching {
            json.decodeFromString<List<SponsorBlockVideoPayload>>(body)
        }.getOrNull() ?: return emptyMap()

        val result = LinkedHashMap<String, List<SponsorSegment>>(payloads.size)
        for (entry in payloads) {
            val id = entry.videoId.trim()
            if (!isValidYouTubeVideoId(id)) continue
            val parsed = entry.segments.mapNotNull { seg ->
                if (!seg.actionType.equals("skip", ignoreCase = true)) return@mapNotNull null
                if (seg.segment.size < 2) return@mapNotNull null
                val category = SponsorBlockCategory.fromApiKey(seg.category) ?: return@mapNotNull null
                val uuid = seg.uuid.trim()
                if (uuid.isEmpty()) return@mapNotNull null
                val startMs = (seg.segment[0] * 1000.0).roundToLong().coerceAtLeast(0L)
                val endMs = (seg.segment[1] * 1000.0).roundToLong()
                if (endMs - startMs < MIN_SEGMENT_DURATION_MS) return@mapNotNull null
                SponsorSegment(
                    uuid = uuid,
                    category = category,
                    startMs = startMs,
                    endMs = endMs,
                )
            }.sortedBy { it.startMs }
            result[id] = parsed
        }
        return result
    }

    /**
     * Returns a skip target if [positionMs] falls inside any enabled, non-suppressed segment,
     * coalescing back-to-back or overlapping enabled segments into a single jump.
     */
    fun findSkipMatch(
        segments: List<SponsorSegment>,
        enabledCategories: Set<SponsorBlockCategory>,
        positionMs: Long,
        suppressedUuids: Set<String>,
        durationMs: Long = 0L,
    ): SponsorSkipMatch? {
        if (segments.isEmpty() || enabledCategories.isEmpty() || positionMs < 0L) return null
        val eligible = segments.filter {
            it.category in enabledCategories &&
                it.uuid !in suppressedUuids &&
                it.endMs - it.startMs >= MIN_SEGMENT_DURATION_MS
        }.sortedBy { it.startMs }

        val first = eligible.firstOrNull {
            positionMs >= it.startMs && positionMs < (it.endMs - END_MARGIN_MS)
        } ?: return null

        var combinedEndMs = first.endMs
        val visited = LinkedHashSet<String>(4).apply { add(first.uuid) }
        var extended = true
        while (extended) {
            extended = false
            for (candidate in eligible) {
                if (candidate.uuid in visited) continue
                if (candidate.startMs <= combinedEndMs + ADJACENT_GAP_MS && candidate.endMs > combinedEndMs) {
                    combinedEndMs = candidate.endMs
                    visited.add(candidate.uuid)
                    extended = true
                }
            }
        }

        val reachesEnd = durationMs > 0L && combinedEndMs >= durationMs - END_MARGIN_MS
        val targetMs = if (reachesEnd) {
            (durationMs - TRACK_END_CLAMP_MS).coerceAtLeast(0L)
        } else {
            combinedEndMs
        }
        if (targetMs <= positionMs + 100L && !reachesEnd) return null

        return SponsorSkipMatch(
            segment = first,
            skippedUuids = visited.toList(),
            skippedEndMs = combinedEndMs,
            targetMs = targetMs,
            reachesEnd = reachesEnd,
        )
    }

    /**
     * Returns UUIDs of enabled segments that strictly contain [positionMs], used when a listener
     * manually scrubs directly into a segment so playback doesn't immediately bounce them back out.
     */
    fun segmentsContaining(
        segments: List<SponsorSegment>,
        enabledCategories: Set<SponsorBlockCategory>,
        positionMs: Long,
    ): List<String> = segments
        .filter {
            it.category in enabledCategories &&
                positionMs >= it.startMs &&
                positionMs < (it.endMs - END_MARGIN_MS)
        }
        .map { it.uuid }

    internal fun clearCacheForTest() {
        synchronized(cacheLock) {
            cache.clear()
            inFlightByPrefix.clear()
        }
    }

    internal sealed interface FetchOutcome {
        data class Success(val body: String) : FetchOutcome
        data object NotFound : FetchOutcome
        data object Failure : FetchOutcome
    }

    private fun defaultFetch(url: String): FetchOutcome = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", AGENT)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            when {
                response.code == 404 -> FetchOutcome.NotFound
                response.isSuccessful -> {
                    val body = response.body?.string()
                    if (body.isNullOrBlank()) FetchOutcome.NotFound else FetchOutcome.Success(body)
                }
                else -> FetchOutcome.Failure
            }
        }
    }.getOrElse { FetchOutcome.Failure }
}
