/*
 * Copyright (C) 2024-2026 Kushagra Singh and BitChord contributors <https://github.com/kushagrasinghx/BitChord>
 * Copyright (C) 2026 Shivanshu (code4nigel) <https://github.com/code4nigel/ChordPlay>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.data.innertube

import com.music.bitchord.data.MonotonicClock
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PlayerConfig
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParser
import com.metrolist.innertubex.extraction.strategy.PlaybackClientCatalog
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.SabrChunk
import com.metrolist.innertubex.sabr.SabrVideoStream
import kotlinx.coroutines.flow.Flow

import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import com.metrolist.innertubex.models.response.PlayerResponse
import com.music.bitchord.data.Http
import com.music.bitchord.data.LocaleTags
import com.music.bitchord.data.TrackLog
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** YouTube stream extraction through InnerTubeX's live-benchmarked client catalog and cipher tiers. */
object InnerTubeXResolver {

    private const val TAG = "BitChord"

    /** A stream InnerTubeX found, and the identity its media fetch has to wear. */
    class Extracted(
        val videoId: String,
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double?,
        val clientName: String,
        /** InnerTubeX's catalog id for the exact client variant; what exclusions key on. */
        val profileId: String,
        val headers: Map<String, String>,
        val isLive: Boolean = false,
        val isHls: Boolean = false,
    )

    /**
     * Where the remote player config is remembered between runs — the phone's
     * SharedPreferences, a properties file on the desktop.
     */
    interface ConfigStore {
        fun getString(key: String): String?
        fun getLong(key: String): Long?
        fun putString(key: String, value: String)
        fun putLong(key: String, value: Long)
    }

    /** Whether InnerTubeX's DEBUG lines reach the track log — the phone's debug builds. */
    @Volatile
    var debugLogging: Boolean = false

    private var prefs: ConfigStore? = null
    private var poTokens: TokenProvider? = null
    private var playerDir: File? = null
    private var warmup: Job? = null

    /**
     * @param filesDir where the preprocessed EJS players are kept.
     * @param poTokenProvider the platform's BotGuard minter — the phone's
     *   WebView one. Null where there is none, which leaves the clients that
     *   need a PoToken out of the catalog.
     */
    fun init(filesDir: File, store: ConfigStore, poTokenProvider: TokenProvider?) {
        prefs = store
        poTokens = poTokenProvider
        playerDir = File(filesDir, "innertubex_players").apply { mkdirs() }
        scope.launch {
            cipherService.setPreprocessedPlayerCache(::readPlayer, ::writePlayer)
            warm(WARM_DELAY_MS)
        }
    }

    /**
     * Pays the cold costs before a track needs them: the player config, the EJS
     * solver (8.7s in QuickJS when zemer-cipher lacks the player's hash), and the
     * BotGuard WebView behind WEB_REMIX's PoToken. Measured cold, those put an
     * age-restricted track 15-20s from first audio when paid on the play path.
     */
    private fun warm(delayMs: Long) {
        warmup?.cancel()
        warmup = scope.launch {
            delay(delayMs)
            val start = MonotonicClock.nowMs()
            runCatching {
                syncInnerTubeSession()
                extractor.prewarm()
            }.onFailure { if (it is CancellationException) throw it }
                .onFailure { TrackLog.w(TAG, "InnerTubeX warm-up failed: ${it.message}") }
                .onSuccess { TrackLog.d(TAG, "InnerTubeX warmed in ${MonotonicClock.nowMs() - start}ms") }
        }
    }

    /**
     * EJS preprocessed players, kept across processes. Solving a player from
     * scratch is the 8.7s step; a preprocessed one is reused per player version,
     * so only the first launch after YouTube rotates its player pays it.
     */
    private fun readPlayer(key: String): String? =
        playerDir?.let { File(it, key) }?.takeIf { it.isFile }?.readText()

    private fun writePlayer(key: String, value: String?) {
        val dir = playerDir ?: return
        val file = File(dir, key)
        if (value == null) {
            file.delete()
            return
        }
        val tmp = File(dir, "$key.tmp")
        tmp.writeText(value)
        tmp.renameTo(file)
        // Players rotate every few days; only the newest are worth their megabytes.
        dir.listFiles()?.filter { !it.name.endsWith(".tmp") }?.sortedByDescending { it.lastModified() }
            ?.drop(KEPT_PLAYERS)?.forEach { it.delete() }
    }

    /** The installed PoToken provider, or one that can mint nothing when there is not one. */
    private val tokenProvider = object : TokenProvider {
        override val capabilities: TokenProviderCapabilities
            get() = poTokens?.capabilities ?: TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?): PoTokenResult? =
            poTokens?.getPoToken(videoId, visitorData, cookie)

        override suspend fun close() {
            poTokens?.close()
        }
    }

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private val http = HttpClient(OkHttp) {
        // The shared transport, plus a look at each player answer for YouTube's
        // own reason when it turns a client away: see [PlayabilityLog].
        engine { preconfigured = Http.client.newBuilder().addInterceptor(PlayabilityLog.interceptor).build() }
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = false
    }

    private val logger = InnerTubeLogger { event ->
        if (event.level == InnerTubeLogLevel.DEBUG && !debugLogging) return@InnerTubeLogger
        val details = if (event.details.isEmpty()) "" else event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
        val line = "ITX ${event.tag}: ${event.message}$details"
        if (event.level == InnerTubeLogLevel.INFO || event.level == InnerTubeLogLevel.DEBUG) TrackLog.d(TAG, line) else TrackLog.w(TAG, line)
    }

    private val repository = object : PlayerConfigRepository {
        override val enabled: Boolean get() = prefs != null
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = prefs?.getString("json").orEmpty()
            set(value) { prefs?.putString("json", value) }
        override var cachedAtMs: Long
            get() = prefs?.getLong("cached_at_ms") ?: 0L
            set(value) { prefs?.putLong("cached_at_ms", value) }
        override var cachedSourceUrl: String
            get() = prefs?.getString("source_url").orEmpty()
            set(value) { prefs?.putString("source_url", value) }
        override var cachedEtag: String
            get() = prefs?.getString("etag").orEmpty()
            set(value) { prefs?.putString("etag", value) }
    }

    private val innerTube = InnerTube(http, logger = logger)
    private val remoteStore = RemotePlayerConfigStore(http, repository, logger)
    private val cipherService = YouTubeCipherService(http, remoteStore, logger)
    private val baseConfigParser = YtConfigParserImpl(http, innerTube, remoteStore, logger, cipherService)

    private val stsByPlayerUrl = ConcurrentHashMap<String, Int>()
    private val recentPlayerConfigs = ConcurrentHashMap<Boolean, CachedFallbackConfig>()

    @Volatile
    private var latestKnownSts: Int? = null

    private class CachedFallbackConfig(
        val cookieSnapshot: String?,
        val config: PlayerConfig,
        val fetchedAtMs: Long,
    )

    /**
     * Wraps [YtConfigParserImpl] so YouTube's newer 8-digit `signatureTimestamp` /
     * `STS` values (e.g. `20796001`) are still recovered when the upstream 5-digit
     * scanner returns `null`.
     */
    private val configParser = object : YtConfigParser {
        override suspend fun fetchConfig(videoId: String, useLoginCookies: Boolean): PlayerConfig {
            val cookieSnapshot = Innertube.cookie.takeIf { useLoginCookies }
            val resolved = ensureSignatureTimestamp(baseConfigParser.fetchConfig(videoId, useLoginCookies))
            rememberFallbackConfig(useLoginCookies, cookieSnapshot, resolved)
            return resolved
        }

        override suspend fun fetchEmbeddedConfig(videoId: String, useLoginCookies: Boolean): PlayerConfig =
            ensureSignatureTimestamp(baseConfigParser.fetchEmbeddedConfig(videoId, useLoginCookies))
    }

    private val extractor = InnerTubeExtractor(
        configParser = configParser,
        cipherService = cipherService,
        innerTube = innerTube,
        tokenProvider = tokenProvider,
        logger = logger,
    )

    fun cachedSignatureTimestamp(): Int? = latestKnownSts

    private suspend fun syncInnerTubeSession(): Innertube.StreamSessionSnapshot {
        val session = Innertube.ensureStreamSession()
        innerTube.locale = YouTubeLocale(gl = Innertube.currentRegion, hl = Innertube.currentLanguage)
        innerTube.replaceSession(
            cookie = session.cookie,
            visitorData = session.visitorData,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser,
            useLoginForBrowse = session.cookie != null,
            delegatedSessionId = session.delegatedSessionId,
        )
        return session
    }

    private fun rememberFallbackConfig(useLoginCookies: Boolean, cookieSnapshot: String?, config: PlayerConfig) {
        if (config.playerUrl.isBlank()) return
        recentPlayerConfigs[useLoginCookies] = CachedFallbackConfig(cookieSnapshot, config, MonotonicClock.nowMs())
    }

    private suspend fun fallbackPlayerConfig(videoId: String, useLoginCookies: Boolean): PlayerConfig {
        val cookieSnapshot = Innertube.cookie.takeIf { useLoginCookies }
        val cached = recentPlayerConfigs[useLoginCookies]
        if (cached != null &&
            cached.cookieSnapshot == cookieSnapshot &&
            cached.config.signatureTimestamp != null &&
            MonotonicClock.nowMs() - cached.fetchedAtMs < FALLBACK_CONFIG_TTL_MS
        ) {
            return cached.config
        }
        return configParser.fetchConfig(videoId, useLoginCookies)
    }

    private suspend fun ensureSignatureTimestamp(config: PlayerConfig): PlayerConfig {
        config.signatureTimestamp?.let { sts ->
            latestKnownSts = sts
            if (config.playerUrl.isNotBlank()) stsByPlayerUrl[config.playerUrl] = sts
            return config
        }
        val playerUrl = config.playerUrl.takeIf { isApprovedYouTubePlayerUrl(it) } ?: return config
        val recovered = stsByPlayerUrl[playerUrl] ?: fetchSignatureTimestampFromPlayerJs(playerUrl)?.also { sts ->
            stsByPlayerUrl[playerUrl] = sts
            TrackLog.d(TAG, "InnerTubeX recovered 5..9 digit STS=$sts from player JS")
        }
        if (recovered != null) {
            latestKnownSts = recovered
            return config.copy(signatureTimestamp = recovered)
        }
        return config
    }

    private suspend fun fetchSignatureTimestampFromPlayerJs(playerUrl: String): Int? =
        withTimeoutOrNull(PLAYER_STS_FETCH_TIMEOUT_MS) {
            runCatching {
                val response = http.get(playerUrl) {
                    header(HttpHeaders.UserAgent, YouTubeClient.USER_AGENT_WEB)
                    timeout {
                        requestTimeoutMillis = PLAYER_STS_FETCH_TIMEOUT_MS
                        connectTimeoutMillis = PLAYER_STS_FETCH_TIMEOUT_MS
                        socketTimeoutMillis = PLAYER_STS_FETCH_TIMEOUT_MS
                    }
                }
                if (!response.status.isSuccess()) return@runCatching null
                parseSignatureTimestamp(response.bodyAsText())
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** What each minted URL was, so its fetch can be dressed and its refusal attributed. */
    private val minted = ConcurrentHashMap<String, Extracted>()
    private val mintedVideoHeaders = ConcurrentHashMap<String, Map<String, String>>()

    /** Clients refused a track mid-playback, by videoId, and until when. */
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    /**
     * InnerTubeX picks one format per ask and has no bitrate ceiling of its own:
     * [maxKbps] only chooses between its smallest and best rungs, and
     * [requireM4a] asks for its best AAC-in-MP4.
     *
     * [premium] asks for YouTube Premium's ~256 kbps Opus rung (itag 774) via
     * signed-in clients instead of stopping at anonymous 160 kbps Opus. Ignored
     * when M4A is required, live, or the ceiling is under 256 kbps.
     *
     * @return a stream for [videoId], or null when every client InnerTubeX would
     *   try is refused or [skipClients] has ruled it out.
     * @throws com.metrolist.innertubex.extraction.StreamResolveException with a
     *   reason when InnerTubeX exhausted its catalog.
     */
    suspend fun extract(
        videoId: String,
        maxKbps: Int,
        skipClients: Set<String> = emptySet(),
        requireM4a: Boolean = false,
        allowHls: Boolean = false,
        isLive: Boolean = false,
        premium: Boolean = false,
        anonymousOnly: Boolean = false,
        client: String? = null,
    ): Extracted? {
        val session = syncInnerTubeSession()
        val initialAllowHls = allowHls || isLive
        val premiumOpus = premium && !requireM4a && !isLive && maxKbps >= PREMIUM_OPUS_KBPS
        val excludedNow = excludedFor(videoId) + skipClients +
            (if (anonymousOnly) ACCOUNT_CLIENT_IDS else emptySet())
        val hints = ContentHints(
            isLive = true.takeIf { isLive },
        )
            .withPremium(premiumOpus)
            .withStreamCapabilities(
                allowHls = initialAllowHls,
                allowSabr = false,
                allowBoundedRange = true,
            )
        val audioQuality = when {
            requireM4a -> AudioQuality.MP4
            maxKbps <= LOW_KBPS -> AudioQuality.LOW
            premiumOpus -> AudioQuality.HIGH
            else -> AudioQuality.AUTO
        }
        var resolveFailure: StreamResolveException? = null
        var stream: ExtractedStream? = if (client != null) {
            try {
                extractor.extract(
                    videoId = videoId,
                    hints = hints.copy(playbackClientOverrideId = client),
                    excludedClients = excludedNow,
                    audioQuality = audioQuality,
                    clientPlaybackNonce = generateClientPlaybackNonce(),
                )
            } catch (e: StreamResolveException) {
                resolveFailure = e
                null
            } ?: run {
                resolveFailure?.let { throw it }
                return null
            }
        } else {
            val signedIn = if (signedInFirst(premiumOpus, isLive, excludedNow)) {
                val attempt = try {
                    extractor.extract(
                        videoId = videoId,
                        hints = hints.copy(playbackClientOverrideId = SIGNED_IN_CLIENT),
                        excludedClients = excludedNow,
                        audioQuality = audioQuality,
                        clientPlaybackNonce = generateClientPlaybackNonce(),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    TrackLog.d(TAG, "signed-in $SIGNED_IN_CLIENT found nothing for $videoId: ${e.message}", about = videoId)
                    null
                }
                if (attempt != null && attempt.sabrBootstrap == null) {
                    attempt
                } else {
                    onSignedInFirstFailed()
                    null
                }
            } else {
                null
            }
            signedIn ?: try {
                extractor.extract(
                    videoId = videoId,
                    hints = hints,
                    excludedClients = excludedNow,
                    audioQuality = audioQuality,
                    clientPlaybackNonce = generateClientPlaybackNonce(),
                )
            } catch (e: StreamResolveException) {
                resolveFailure = e
                val summary = e.diagnostics?.attempts?.joinToString(", ") {
                    "${it.profileId ?: it.clientName}=${it.outcome}"
                }.orEmpty()
                if (summary.isNotEmpty()) {
                    TrackLog.w(TAG, "InnerTubeX diagnostics for $videoId (${e.reason}): $summary", about = videoId)
                }
                null
            }
        }
        if (stream == null) {
            if (!isLive && !anonymousOnly) {
                extractWithTokenizedFallback(
                    videoId = videoId,
                    maxKbps = maxKbps,
                    excluded = excludedNow,
                    requireM4a = requireM4a,
                    premiumOpus = premiumOpus,
                    session = session,
                )?.let { return it }
            }
            resolveFailure?.let { throw it }
            return null
        }

        var detectedLive = isLive || stream.mediaMetadata?.isLive == true || StreamResolver.isLiveUrl(stream.audioUrl)
        val initialIsHls = StreamResolver.isHlsManifestUrl(stream.audioUrl) ||
            stream.mimeType.orEmpty().contains("mpegurl", ignoreCase = true)
        if (detectedLive && !initialIsHls && !initialAllowHls) {
            TrackLog.d(TAG, "InnerTubeX detected live stream for $videoId; re-extracting with HLS enabled", about = videoId)
            val hlsStream = extractor.extract(
                videoId = videoId,
                hints = ContentHints(isLive = true).withStreamCapabilities(
                    allowHls = true,
                    allowSabr = false,
                    allowBoundedRange = true,
                ),
                excludedClients = excludedFor(videoId) + skipClients,
                audioQuality = AudioQuality.AUTO,
                clientPlaybackNonce = generateClientPlaybackNonce(),
            )
            if (hlsStream != null) {
                stream = hlsStream
                detectedLive = true
            }
        }

        check(stream.sabrBootstrap == null) { "SABR is not supported by this playback engine" }
        val mime = stream.mimeType.orEmpty()
        val videoMime = stream.videoMimeType.orEmpty()
        val audioIsHls = StreamResolver.isHlsManifestUrl(stream.audioUrl) ||
            mime.contains("mpegurl", ignoreCase = true)
        val videoFallbackHls = stream.videoUrl?.takeIf {
            StreamResolver.isHlsManifestUrl(it) || videoMime.contains("mpegurl", ignoreCase = true)
        }
        val resolvedUrl = when {
            audioIsHls -> stream.audioUrl
            detectedLive && videoFallbackHls != null -> videoFallbackHls
            else -> stream.audioUrl
        }
        val isHls = StreamResolver.isHlsManifestUrl(resolvedUrl) ||
            mime.contains("mpegurl", ignoreCase = true) ||
            (resolvedUrl == videoFallbackHls && videoMime.contains("mpegurl", ignoreCase = true))
        if (detectedLive && !isHls) {
            TrackLog.d(
                TAG,
                "InnerTubeX ${stream.profileId} returned non-HLS stream for live $videoId; falling back",
                about = videoId,
            )
            return null
        }
        val effectiveMime = if (resolvedUrl == videoFallbackHls && videoMime.isNotBlank()) videoMime else mime
        val extracted = Extracted(
            videoId = videoId,
            url = resolvedUrl,
            kbps = (stream.bitrate ?: 0) / 1000,
            mimeType = if (stream.codecs.isNullOrBlank()) effectiveMime else "$effectiveMime; codecs=\"${stream.codecs}\"",
            loudnessDb = stream.loudnessDb,
            clientName = stream.clientName,
            profileId = stream.profileId,
            headers = stream.headers,
            isLive = detectedLive,
            isHls = isHls,
        )
        if (minted.size >= MAX_REMEMBERED) minted.clear()
        minted[resolvedUrl] = extracted
        return extracted
    }

    // ---- Signed in first ----------------------------------------------------

    /** Signed-in asks that found nothing or whose link was refused, in a row. */
    @Volatile
    private var signedInFailures = 0

    /** Until when ([MonotonicClock]) ordinary songs skip the signed-in ask. */
    @Volatile
    private var signedInPausedUntil = 0L

    /**
     * Whether to ask the signed-in [SIGNED_IN_CLIENT] before InnerTubeX's usual
     * order. Left alone, InnerTubeX asks anonymous/other clients first; signed
     * in without Premium audio, asking YouTube Music's web client first with
     * the user's account gives better first-try success.
     */
    private fun signedInFirst(premiumOpus: Boolean, isLive: Boolean, excludedClients: Set<String>): Boolean =
        !premiumOpus && !isLive &&
            !Innertube.cookie.isNullOrBlank() &&
            excludedClients.none(::isSignedInClient) &&
            MonotonicClock.nowMs() >= signedInPausedUntil

    private fun isSignedInClient(profileId: String): Boolean =
        profileId == SIGNED_IN_CLIENT || profileId.startsWith("${SIGNED_IN_CLIENT}__")

    /**
     * How a probe of a link from [profileId] went, so the signed-in ask learns
     * when the account's links are refused. Other clients' links say nothing about it.
     */
    fun onProbed(profileId: String, playable: Boolean) {
        if (!isSignedInClient(profileId)) return
        if (playable) signedInFailures = 0 else onSignedInFirstFailed()
    }

    private fun onSignedInFirstFailed() {
        if (++signedInFailures < SIGNED_IN_FAILURE_LIMIT) return
        signedInFailures = 0
        signedInPausedUntil = MonotonicClock.nowMs() + SIGNED_IN_PAUSE_MS
        TrackLog.w(TAG, "signed-in $SIGNED_IN_CLIENT failed $SIGNED_IN_FAILURE_LIMIT times in a row; anonymous first for a while")
    }

    /** A music video's picture: a video-only stream (SABR, direct, or HLS), and the identity its fetch has to wear. */
    class VideoStream(
        val videoId: String,
        val url: String,
        val width: Int,
        val height: Int,
        val mimeType: String,
        val headers: Map<String, String>,
        /** Every height this video is offered at, largest first — what a quality picker lists. */
        val heights: List<Int>,
        /** InnerTubeX's catalog id for the client that minted [url]; what a refusal skips. */
        val profileId: String,
        val isHls: Boolean = false,
        val fallbackUrl: String? = null,
        val sabrBootstrap: SabrBootstrap? = null,
        val contentLengthBytes: Long? = null,
        val bitrate: Int? = null,
        val rangeChunkSizeBytes: Long = 1_048_576L,
        val isLive: Boolean = false,
    ) {
        val aspect: Float get() = if (height > 0) width.toFloat() / height else 0f
        val isSabr: Boolean get() = sabrBootstrap != null
    }

    /** Opens a SABR/UMP video chunk stream for [bootstrap] using InnerTubeX's shared HTTP stack. */
    @OptIn(ExperimentalSabrApi::class)
    fun openSabrVideoChunks(
        bootstrap: SabrBootstrap,
        initialPlayerTimeMs: Long = 0L,
        playbackPositionMs: () -> Long,
    ): Flow<SabrChunk> = SabrVideoStream(
        httpClient = http,
        bootstrap = bootstrap,
        playbackPositionMs = playbackPositionMs,
        initialPlayerTimeMs = initialPlayerTimeMs,
        logger = logger,
    ).chunks()

    /**
     * The picture for [videoId], at most [maxHeight] tall, for the player to
     * show over its own audio — as the web player's videoDeck does. The audio
     * this resolves alongside is ignored: the main player already has its own.
     *
     * [ageRestricted] matters more for video than for audio: asked for video,
     * InnerTubeX ranks the TV, VR and iOS clients first and WEB_REMIX last, and
     * several of those front-runners can't serve an age-gated video at all, so
     * the request budget goes on `LOGIN_REQUIRED`s. Saying so drops them, puts
     * the signed-in clients first and retries a refused one with a fresh PoToken.
     *
     * @param skipClients profiles refused for this picture already.
     * @return null when InnerTubeX found no video-only stream, which for a
     *   catalogue track (a still image as its "video") is the normal answer.
     * @throws com.metrolist.innertubex.extraction.StreamResolveException with
     *   [AGE_RESTRICTED][com.metrolist.innertubex.extraction.StreamResolveException.Reason.AGE_RESTRICTED]
     *   when every client asked was turned away by the age gate.
     */
    /**
     * Retries signed-in / BotGuard-attested web & TV clients with an explicit
     * `serviceIntegrityDimensions.poToken` when [InnerTubeExtractor] leaves
     * `poToken=false` on non-upload/non-age-restricted rejections (or skips TVHTML5).
     */
    private suspend fun extractWithTokenizedFallback(
        videoId: String,
        maxKbps: Int,
        excluded: Set<String>,
        requireM4a: Boolean,
        premiumOpus: Boolean,
        session: Innertube.StreamSessionSnapshot,
    ): Extracted? {
        val webRemixClient = session.webRemixVersion
            ?.takeIf { it.isNotBlank() }
            ?.let { YouTubeClient.WEB_REMIX.copy(clientVersion = it) }
            ?: YouTubeClient.WEB_REMIX
        val candidates = buildList {
            add("WEB_REMIX__TOKENIZED" to webRemixClient)
            add("TVHTML5__TOKENIZED" to YouTubeClient.TVHTML5)
            if (!session.cookie.isNullOrBlank()) {
                add("WEB_CREATOR__TOKENIZED" to YouTubeClient.WEB_CREATOR)
            }
        }.filterNot { (profileId, client) ->
            profileId in excluded || client.clientName in excluded
        }
        if (candidates.isEmpty()) return null

        val useLoginCookies = !session.cookie.isNullOrBlank()
        val playerConfig = runCatching { fallbackPlayerConfig(videoId, useLoginCookies) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
            ?: return null
        val visitorData = innerTube.sessionSnapshot().visitorData
            ?: playerConfig.visitorData
            ?: session.visitorData
            ?: return null

        val poToken = if (tokenProvider.capabilities.providers.isNotEmpty()) {
            runCatching { tokenProvider.getPoToken(videoId, visitorData, session.cookie) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
        } else {
            null
        }
        if (poToken == null && !useLoginCookies) return null

        for ((profileId, client) in candidates) {
            val responseText = runCatching {
                val httpResponse = innerTube.player(
                    client = client,
                    videoId = videoId,
                    signatureTimestamp = playerConfig.signatureTimestamp,
                    poToken = poToken?.playerRequestToken,
                    requestVisitorData = visitorData,
                )
                if (!httpResponse.status.isSuccess()) {
                    TrackLog.w(TAG, "InnerTubeX $profileId HTTP ${httpResponse.status.value} for $videoId", about = videoId)
                    return@runCatching null
                }
                httpResponse.bodyAsText()
            }.onFailure {
                if (it is CancellationException) throw it
                TrackLog.w(TAG, "InnerTubeX $profileId request failed for $videoId: ${it.message}", about = videoId)
            }.getOrNull() ?: continue

            val parsed = runCatching { json.decodeFromString<PlayerResponse>(responseText) }
                .onFailure { TrackLog.w(TAG, "InnerTubeX $profileId decode failed for $videoId: ${it.message}", about = videoId) }
                .getOrNull() ?: continue

            val status = parsed.playabilityStatus.status
            if (status != "OK") {
                TrackLog.w(
                    TAG,
                    "InnerTubeX $profileId rejected $videoId: status=$status reason=${parsed.playabilityStatus.reason.orEmpty()}",
                    about = videoId,
                )
                continue
            }

            val streamingData = parsed.streamingData ?: continue
            if (parsed.videoDetails?.isLiveContent == true) continue
            val rawAudio = (streamingData.formats.orEmpty() + streamingData.adaptiveFormats)
                .filter { format ->
                    format.width == null &&
                        (!format.url.isNullOrBlank() || !format.signatureCipher.isNullOrBlank() || !format.cipher.isNullOrBlank())
                }
            if (rawAudio.isEmpty()) continue

            val processed = runCatching { cipherService.processFormats(playerConfig.playerUrl, rawAudio) }
                .onFailure {
                    if (it is CancellationException) throw it
                    TrackLog.w(TAG, "InnerTubeX $profileId cipher failed for $videoId: ${it.message}", about = videoId)
                }
                .getOrNull().orEmpty()

            val chosen = pickFallbackAudioFormat(processed, maxKbps, requireM4a, premiumOpus) ?: continue
            val baseUrl = chosen.url?.takeIf { isApprovedMediaUrl(it) } ?: continue
            val withPot = appendQueryParamIfMissing(baseUrl, "pot", poToken?.streamingDataToken)
            val resolvedUrl = appendQueryParamIfMissing(withPot, "cpn", generateClientPlaybackNonce())
            val effectiveMime = chosen.mimeType.substringBefore(';').trim()
            val codecs = CODECS_REGEX.find(chosen.mimeType)?.groupValues?.getOrNull(1)
            val headers = buildFallbackHeaders(client)
            val extracted = Extracted(
                videoId = videoId,
                url = resolvedUrl,
                kbps = chosen.bitrate / 1000,
                mimeType = if (codecs.isNullOrBlank()) effectiveMime else "$effectiveMime; codecs=\"$codecs\"",
                loudnessDb = parsed.playerConfig?.audioConfig?.loudnessDb ?: chosen.loudnessDb,
                clientName = client.clientName,
                profileId = profileId,
                headers = headers,
                isLive = false,
                isHls = false,
            )
            if (minted.size >= MAX_REMEMBERED) minted.clear()
            minted[resolvedUrl] = extracted
            TrackLog.d(TAG, "InnerTubeX tokenized fallback succeeded via $profileId @ ${extracted.kbps}kbps", about = videoId)
            return extracted
        }
        return null
    }

    private fun buildFallbackHeaders(client: YouTubeClient): Map<String, String> {
        val headers = linkedMapOf(
            "User-Agent" to client.userAgent,
            "Accept" to "*/*",
            "Accept-Language" to LocaleTags.acceptLanguage(Innertube.currentLocaleTag),
        )
        when (client.clientName) {
            "WEB_REMIX" -> {
                headers["Origin"] = "https://music.youtube.com"
                headers["Referer"] = "https://music.youtube.com/"
            }
            "WEB_CREATOR" -> {
                headers["Origin"] = "https://studio.youtube.com"
                headers["Referer"] = "https://studio.youtube.com/"
            }
            "WEB", "TVHTML5" -> {
                headers["Origin"] = "https://www.youtube.com"
                headers["Referer"] = "https://www.youtube.com/"
            }
        }
        return headers
    }

    suspend fun extractVideo(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String> = emptySet(),
        ageRestricted: Boolean = false,
        allowHls: Boolean = false,
        allowSabr: Boolean = true,
        isLive: Boolean = false,
        client: String? = null,
    ): VideoStream? {
        syncInnerTubeSession()
        val initialAllowHls = allowHls || isLive
        val initialStream = extractor.extract(
            videoId = videoId,
            hints = ContentHints(
                isAgeRestricted = true.takeIf { ageRestricted },
                isLive = true.takeIf { isLive },
                wantVideo = true,
                maxVideoHeight = maxHeight,
                playbackClientOverrideId = client,
            ).withStreamCapabilities(
                allowHls = initialAllowHls,
                allowSabr = if (isLive) false else allowSabr,
                allowBoundedRange = true,
            ),
            excludedClients = excludedFor(videoId) + skipClients,
            audioQuality = AudioQuality.LOW,
            clientPlaybackNonce = generateClientPlaybackNonce(),
        )
        if (initialStream == null) {
            TrackLog.d(
                TAG,
                "video: InnerTubeX extract returned null (allowHls=$initialAllowHls, allowSabr=$allowSabr, ageRestricted=$ageRestricted, isLive=$isLive)",
                about = videoId,
            )
            return null
        }
        val stream = if (!initialAllowHls && initialStream.mediaMetadata?.isLive == true) {
            TrackLog.d(TAG, "video: InnerTubeX detected live stream for $videoId; switching to HLS", about = videoId)
            extractor.extract(
                videoId = videoId,
                hints = ContentHints(
                    isAgeRestricted = true.takeIf { ageRestricted },
                    isLive = true,
                    wantVideo = true,
                    maxVideoHeight = maxHeight,
                ).withStreamCapabilities(allowHls = true, allowSabr = false, allowBoundedRange = true),
                excludedClients = excludedFor(videoId) + skipClients,
                audioQuality = AudioQuality.LOW,
                clientPlaybackNonce = generateClientPlaybackNonce(),
            ) ?: initialStream
        } else {
            initialStream
        }
        val sabrBootstrap = stream.sabrVideoBootstrap?.takeIf { it.selectedVideoFormat != null && !isLive && stream.mediaMetadata?.isLive != true }
        if (sabrBootstrap != null) {
            val width = sabrBootstrap.selectedVideoWidth ?: stream.videoWidth ?: 0
            val height = sabrBootstrap.selectedVideoHeight ?: stream.videoHeight ?: 0
            val mime = sabrBootstrap.selectedVideoMimeType ?: stream.videoMimeType.orEmpty()
            val contentLength = sabrBootstrap.selectedVideoContentLengthBytes ?: stream.videoContentLengthBytes
            val bitrate = sabrBootstrap.selectedVideoBitrate ?: stream.videoBitrate
            val heights = (
                sabrBootstrap.videoVariants.map { it.height } +
                    stream.availableVideoHeights +
                    height
                )
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
            TrackLog.d(
                TAG,
                "video: ${width}x$height $mime ${stream.videoCodecs.orEmpty()} via ${stream.profileId} (sabr)",
                about = videoId,
            )
            return VideoStream(
                videoId = videoId,
                url = stream.videoUrl ?: "sabr-video://$videoId",
                width = width,
                height = height,
                mimeType = mime,
                headers = emptyMap(),
                heights = heights,
                profileId = stream.profileId,
                isHls = false,
                sabrBootstrap = sabrBootstrap,
                contentLengthBytes = contentLength,
                bitrate = bitrate,
                rangeChunkSizeBytes = stream.rangeChunkSizeBytes,
            )
        }
        // Live streams require HLS manifests; drop non-HLS sliding live segments.
        val rawUrl = stream.videoUrl ?: stream.audioUrl.takeIf { StreamResolver.isHlsManifestUrl(it) }
        val mime = stream.videoMimeType ?: stream.mimeType.orEmpty()
        val isHls = rawUrl != null && (
            "mpegurl" in mime.lowercase() || StreamResolver.isHlsManifestUrl(rawUrl)
            )
        val url = when {
            rawUrl == null -> null
            isHls -> rawUrl
            StreamResolver.isLiveUrl(rawUrl) -> null
            else -> rawUrl
        }
        if (url == null) {
            TrackLog.d(
                TAG,
                "video: InnerTubeX ${stream.profileId} returned no usable videoUrl (rawPresent=${rawUrl != null})",
                about = videoId,
            )
            return null
        }
        val detectedLive = isLive || stream.mediaMetadata?.isLive == true || StreamResolver.isLiveUrl(url)
        val width = stream.videoWidth ?: 0
        val height = stream.videoHeight ?: 0
        if (mintedVideoHeaders.size >= MAX_REMEMBERED) mintedVideoHeaders.clear()
        mintedVideoHeaders[url] = stream.headers
        TrackLog.d(
            TAG,
            "video: ${width}x$height $mime ${stream.videoCodecs.orEmpty()} via ${stream.profileId}" +
                (if (ageRestricted) " (age-restricted)" else "") +
                (if (isHls) " (hls)" else "") +
                (if (detectedLive) " (live)" else ""),
            about = videoId,
        )
        return VideoStream(
            videoId = videoId,
            url = url,
            width = width,
            height = height,
            mimeType = mime,
            headers = stream.headers,
            heights = (stream.availableVideoHeights + height)
                .filter { it > 0 }
                .distinct()
                .sortedDescending(),
            profileId = stream.profileId,
            isHls = isHls,
            contentLengthBytes = stream.videoContentLengthBytes,
            bitrate = stream.videoBitrate,
            rangeChunkSizeBytes = stream.rangeChunkSizeBytes,
            isLive = detectedLive,
        )
    }

    /**
     * A picture's URL was refused mid-playback: the same signal [onRefused]
     * acts on for audio, minus the exclusion — the picture keeps its own, so a
     * video-only refusal doesn't bench a client the audio is fine on.
     */
    fun onVideoRefused() {
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
    }

    private val _sessionGeneration = MutableStateFlow(0)

    /**
     * Bumped on every sign-in and sign-out, so what's remembered against the
     * old session elsewhere (the picture's "no video here" verdicts) can tell
     * it is stale.
     */
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    /** Headers the media fetch for [url] must carry, when InnerTubeX minted it. */
    fun headersFor(url: String): Map<String, String>? = minted[url]?.headers ?: mintedVideoHeaders[url]

    /**
     * Records that googlevideo refused [url] mid-playback.
     *
     * @return the videoId it was minted for, or null when InnerTubeX did not mint it.
     */
    fun onRefused(url: String): String? {
        val refused = minted.remove(url) ?: return null
        exclude(refused.videoId, refused.profileId)
        // A refused ciphered URL is the signal the remote cipher config may be stale; it has its own cooldown.
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
        return refused.videoId
    }

    fun exclude(videoId: String, profileId: String) {
        TrackLog.w(TAG, "InnerTubeX: $profileId refused $videoId; skipping it for this track", about = videoId)
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] = MonotonicClock.nowMs() + EXCLUDE_MS
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.clear()
        mintedVideoHeaders.clear()
        recentPlayerConfigs.clear()
        // Another account, or none: what the last one's signed-in asks met says nothing of it.
        signedInFailures = 0
        signedInPausedUntil = 0L
        // A new cookie or visitor means a new player config and PoToken binding.
        if (prefs != null) warm(0)
        _sessionGeneration.update { it + 1 }
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = MonotonicClock.nowMs()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }

    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val LOW_KBPS = 64
    private const val PREMIUM_OPUS_KBPS = 256
    private const val EXCLUDE_MS = 10 * 60 * 1000L
    /**
     * The anonymous visionOS client, used as a fast fallback for audio and video.
     * Named explicitly via [ContentHints.playbackClientOverrideId], InnerTubeX
     * lets it serve tracks/videos that its default ordering either skips or
     * tries too late.
     */
    const val VISIONOS_CLIENT = "VISIONOS_0_1"
    /** The signed-in client an ordinary song is asked of first: YouTube Music's web app. */
    private const val SIGNED_IN_CLIENT = "WEB_REMIX"
    private const val SIGNED_IN_FAILURE_LIMIT = 3
    private const val SIGNED_IN_PAUSE_MS = 30 * 60 * 1000L
    /** Every client in InnerTubeX's catalog that sends the account's cookie when there is one. */
    private val ACCOUNT_CLIENT_IDS: Set<String> by lazy {
        PlaybackClientCatalog.manifests.filter { it.client.loginSupported }.mapTo(HashSet()) { it.id }
    }
    private const val FALLBACK_CONFIG_TTL_MS = 30 * 60 * 1000L
    private const val PLAYER_STS_FETCH_TIMEOUT_MS = 8_000L
    private const val MAX_REMEMBERED = 64
    /** Off the cold-start path; the first tap on a track is rarely sooner. */
    private const val WARM_DELAY_MS = 2_000L
    private const val KEPT_PLAYERS = 3
    private val CODECS_REGEX = Regex("""codecs="([^"]+)"""")
}

private val SIGNATURE_TIMESTAMP_JS_REGEX =
    Regex("""\bsignatureTimestamp\s*:\s*(\d{5,9})(?![A-Za-z0-9_.])""")
private val SIGNATURE_TIMESTAMP_CONFIG_REGEX =
    Regex("""(?:"(?:STS|sts|signatureTimestamp)"|\b(?:STS|sts))\s*:\s*(\d{5,9})(?![A-Za-z0-9_.])""")

internal fun parseSignatureTimestamp(source: String): Int? =
    (SIGNATURE_TIMESTAMP_JS_REGEX.find(source) ?: SIGNATURE_TIMESTAMP_CONFIG_REGEX.find(source))
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()

internal fun isApprovedYouTubePlayerUrl(value: String): Boolean {
    val url = runCatching { Url(value) }.getOrNull() ?: return false
    return url.protocol == URLProtocol.HTTPS &&
        url.port == 443 &&
        (url.host == "youtube.com" || url.host.endsWith(".youtube.com")) &&
        url.encodedPath.startsWith("/s/player/") &&
        url.user == null &&
        url.password == null
}

private fun isApprovedMediaUrl(value: String): Boolean {
    val url = runCatching { Url(value) }.getOrNull() ?: return false
    return url.protocol == URLProtocol.HTTPS &&
        url.port == 443 &&
        (
            url.host == "googlevideo.com" || url.host.endsWith(".googlevideo.com") ||
                url.host == "youtube.com" || url.host.endsWith(".youtube.com")
            ) &&
        url.encodedPath == "/videoplayback" &&
        url.user == null &&
        url.password == null
}

internal fun appendQueryParamIfMissing(url: String, key: String, value: String?): String {
    if (value.isNullOrBlank()) return url
    val query = url.substringBefore('#').substringAfter('?', "")
    if (query.split('&').any { it.substringBefore('=') == key }) return url
    val fragmentStart = url.indexOf('#').takeIf { it >= 0 } ?: url.length
    val separator = if (url.indexOf('?').let { it >= 0 && it < fragmentStart }) "&" else "?"
    val encoded = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    return buildString(url.length + key.length + encoded.length + 2) {
        append(url, 0, fragmentStart)
        append(separator)
        append(key)
        append('=')
        append(encoded)
        append(url, fragmentStart, url.length)
    }
}

internal fun pickFallbackAudioFormat(
    formats: List<PlayerResponse.StreamingData.Format>,
    maxKbps: Int,
    requireM4a: Boolean,
    premiumOpus: Boolean,
): PlayerResponse.StreamingData.Format? {
    val usable = formats.filter { !it.url.isNullOrBlank() && it.width == null }
    if (usable.isEmpty()) return null
    val containerPool = if (requireM4a) {
        usable.filter { it.mimeType.contains("mp4", ignoreCase = true) || it.mimeType.contains("m4a", ignoreCase = true) }
            .ifEmpty { usable }
    } else {
        usable.filter { it.mimeType.contains("opus", ignoreCase = true) || it.mimeType.contains("webm", ignoreCase = true) }
            .ifEmpty { usable }
    }
    if (maxKbps <= 64) {
        return containerPool.minByOrNull { it.bitrate }
    }
    val ceilingBps = if (maxKbps == Int.MAX_VALUE) Int.MAX_VALUE else maxKbps * 1000
    val filteredPool = if (premiumOpus) {
        containerPool
    } else {
        containerPool.filter { it.itag != 774 }.ifEmpty { containerPool }
    }
    val withinCeiling = filteredPool.filter { it.bitrate <= ceilingBps }
    return (withinCeiling.maxByOrNull { it.bitrate } ?: filteredPool.minByOrNull { it.bitrate })
}
