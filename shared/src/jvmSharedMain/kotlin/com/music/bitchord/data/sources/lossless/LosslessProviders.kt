package com.music.bitchord.data.sources.lossless

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.sources.StreamFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64

/** One catalogue row from a lossless provider, before a platform turns it into its own Song. */
data class LosslessTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationSec: Int?,
    val coverUrl: String?,
    val explicit: Boolean,
)

/** [transport] is `dash` when [url] is a manifest rather than the file itself. */
data class LosslessStream(val url: String, val format: StreamFormat, val transport: String? = null)

/**
 * The built-in Tidal and Qobuz sources: catalogue search against each service's own public web
 * API, streams through the broker the SpotiFLAC extensions use — see [ZarzSession]. Logic ported
 * from SpotiFLAC-Extension `tidal-web` and `qobuz-web` (LGPL-3.0).
 */
sealed class LosslessProvider(val id: String, val label: String, appVersion: String) {
    val session = ZarzSession(appVersion) { userAgent }

    abstract suspend fun search(query: String, limit: Int): List<LosslessTrack>

    /** Null when the provider has no lossless copy; throws [VerificationRequired] when unverified. */
    abstract suspend fun stream(trackId: String): LosslessStream?

    /** One-use ticket the broker wants before a stream call, bound to the track being asked for. */
    protected suspend fun ticket(
        provider: String,
        resource: String,
        hashPrefix: String = provider,
    ): String {
        val payload = session.post(
            "/tickets",
            buildJsonObject {
                put("capability", "download_ticket")
                put("provider", provider)
                put("resource_hash", ZarzSession.sha256Hex("$hashPrefix:track:${resource.lowercase()}"))
            },
        )
        return (payload.str("ticket_id").ifBlank { payload.str("ticket") }).ifBlank {
            throw ZarzException("Ticket response held no ticket")
        }
    }

    data object Tidal : LosslessProvider("tidal", "Tidal", "tidal-web@1.2.5") {
        private const val API = "https://tidal.com/v1"
        private const val CLIENT_ID = "txNoH4kkV41MfH25"
        private const val CLIENT_KEY = "dQjy0MinCEvxi1O4UmxvxWnDjt4cgHBPw8ll6nYBk98="
        private val tokenLock = Mutex()
        private var token = ""
        private var tokenExpires: Instant = Instant.EPOCH

        /** Tidal's signed-out web session: search answers nothing else since 2026-11-20. */
        private suspend fun accessToken(): String = tokenLock.withLock {
            if (token.isNotBlank() && Instant.now() < tokenExpires) return token
            val response = http(
                "https://auth.tidal.com/v1/oauth2/token",
                method = "POST",
                body = "client_id=$CLIENT_ID&client_secret=${encode(CLIENT_KEY)}&grant_type=client_credentials",
                contentType = "application/x-www-form-urlencoded",
            )
            val body = response.second?.jsonObject ?: throw ZarzException("Tidal token request failed (HTTP ${response.first})")
            token = body.str("access_token").ifBlank { throw ZarzException("Tidal gave no access token") }
            val lifetime = body["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600
            tokenExpires = Instant.now().plusSeconds((lifetime - 60).coerceAtLeast(60).toLong())
            token
        }

        override suspend fun search(query: String, limit: Int): List<LosslessTrack> {
            val url = "$API/search/tracks?query=${encode(query)}&limit=$limit&offset=0" +
                "&countryCode=US&locale=en_US&deviceType=BROWSER"
            val (code, body) = http(url, headers = mapOf("Authorization" to "Bearer ${accessToken()}"))
            if (code == 401) tokenLock.withLock { token = ""; tokenExpires = Instant.EPOCH }
            val items = body?.jsonObject?.get("items")?.jsonArray ?: throw ZarzException("Tidal search failed (HTTP $code)")
            return items.mapNotNull { element ->
                val track = element.jsonObject
                if (track["streamReady"]?.jsonPrimitive?.contentOrNull == "false") return@mapNotNull null
                val version = track.str("version")
                LosslessTrack(
                    id = track.str("id").ifBlank { return@mapNotNull null },
                    title = track.str("title") + if (version.isNotBlank()) " ($version)" else "",
                    artist = track["artists"]?.jsonArray?.joinToString(", ") { it.jsonObject.str("name") }
                        ?.ifBlank { null } ?: track["artist"]?.jsonObject?.str("name").orEmpty(),
                    album = track["album"]?.jsonObject?.str("title")?.ifBlank { null },
                    durationSec = track["duration"]?.jsonPrimitive?.intOrNull,
                    coverUrl = track["album"]?.jsonObject?.str("cover")?.takeIf { it.isNotBlank() }
                        ?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/640x640.jpg" },
                    explicit = track["explicit"]?.jsonPrimitive?.contentOrNull == "true",
                )
            }
        }

        // LOSSLESS (16/44.1). The broker answers with a plain FLAC URL or, more often now, a DASH
        // manifest of FLAC segments, which is saved where the player can open it.
        override suspend fun stream(trackId: String): LosslessStream? {
            val startedAt = Instant.now()
            var ticketAt = startedAt
            val payload = session.post(
                "/dl/tid",
                buildJsonObject {
                    put("id", trackId)
                    put("quality", "LOSSLESS")
                },
            ) { mapOf("X-Zarz-Ticket" to ticket("tid", trackId)).also { ticketAt = Instant.now() } }
            slowBroker("Tidal", trackId, startedAt, ticketAt)
            val data = payload["data"] as? JsonObject ?: return null
            if (data.str("assetPresentation").equals("PREVIEW", ignoreCase = true)) return null
            val manifest = Base64.getDecoder().decode(data.str("manifest").ifBlank { return null }).toString(StandardCharsets.UTF_8)
            val format = StreamFormat(
                codec = "flac",
                sampleRateHz = data["sampleRate"]?.jsonPrimitive?.intOrNull,
                bitDepth = data["bitDepth"]?.jsonPrimitive?.intOrNull,
            )
            if (!manifest.trimStart().startsWith("{")) {
                val file = LosslessStore.manifestFile("tidal-$trackId.mpd", manifest) ?: run {
                    TrackLog.w(TAG, "Tidal: $trackId is a DASH manifest, which this player can't open; skipping")
                    return null
                }
                // iOS's manifestFile rewrites the DASH manifest into an HLS playlist of the same
                // segments and hands back a local .m3u8 it can already open directly — no transport
                // flag to ask the host about. Android/Desktop still save the raw .mpd for their own
                // DASH engines, which do need the transport recorded before it is opened.
                val transport = if (file.endsWith(".m3u8", ignoreCase = true)) null else "dash"
                return LosslessStream(url = file, format = format, transport = transport)
            }
            val bts = json.parseToJsonElement(manifest).jsonObject
            val url = bts["urls"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull ?: return null
            val mime = bts.str("mimeType").lowercase()
            return LosslessStream(
                url = url,
                format = if ("flac" in mime || mime.isBlank()) format else format.copy(codec = mime.substringAfter('/')),
            )
        }
    }

    data object Qobuz : LosslessProvider("qobuz", "Qobuz", "qobuz-web@1.2.21") {
        private const val WIDGET_APP_ID = "735532640"
        private const val APP_ID = "798273057"

        /**
         * The broker's signed Qobuz catalogue first, as qobuz-web does; Qobuz's own public API, which
         * answers this app id with nothing for most queries, only when that fails.
         */
        override suspend fun search(query: String, limit: Int): List<LosslessTrack> {
            val params = "query=${encode(query)}&limit=$limit&offset=0"
            val body = try {
                session.get("/qbz/track/search?$params&app_id=$APP_ID")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: VerificationRequired) {
                throw e
            } catch (e: Throwable) {
                TrackLog.w(TAG, "Qobuz: signed search failed: ${e.message}")
                null
            }
                ?: http("https://www.qobuz.com/api.json/0.2/track/search?$params", headers = mapOf("X-App-Id" to WIDGET_APP_ID)).second?.jsonObject
            val items = body?.get("tracks")?.jsonObject?.get("items")?.jsonArray
                ?: throw ZarzException("Qobuz search returned no track list")
            return items.mapNotNull { element ->
                val track = element.jsonObject
                if (track["streamable"]?.jsonPrimitive?.contentOrNull == "false") return@mapNotNull null
                val version = track.str("version")
                val album = track["album"] as? JsonObject
                LosslessTrack(
                    id = track.str("id").ifBlank { return@mapNotNull null },
                    title = track.str("title") + if (version.isNotBlank()) " ($version)" else "",
                    artist = (track["performer"] as? JsonObject)?.str("name")?.ifBlank { null }
                        ?: (album?.get("artist") as? JsonObject)?.str("name").orEmpty(),
                    album = album?.str("title")?.ifBlank { null },
                    durationSec = track["duration"]?.jsonPrimitive?.intOrNull,
                    coverUrl = (album?.get("image") as? JsonObject)?.str("large")?.ifBlank { null },
                    explicit = track["parental_warning"]?.jsonPrimitive?.contentOrNull == "true",
                )
            }
        }

        override suspend fun stream(trackId: String): LosslessStream? {
            val trackUrl = "https://open.qobuz.com/track/$trackId"
            val startedAt = Instant.now()
            // The broker hashes the ticket on `url`, not the id — see qobuz-web's fetchProviderDownloadInfo.
            var ticketAt = startedAt
            val payload = session.post(
                "/dl/qbz",
                buildJsonObject {
                    put("quality", "hi-res-max")
                    put("upload_to_r2", false)
                    put("id", trackId)
                    put("type", "track")
                    put("url", trackUrl)
                },
            ) { mapOf("X-Zarz-Ticket" to ticket("qbz", trackUrl)).also { ticketAt = Instant.now() } }
            slowBroker("Qobuz", trackId, startedAt, ticketAt)
            val nested = payload["data"] as? JsonObject
            val url = listOf(payload, nested).firstNotNullOfOrNull { obj ->
                obj?.let { o -> listOf("download_url", "url", "link").map { o.str(it) }.firstOrNull(String::isNotBlank) }
            } ?: return null
            val rate = (payload["sampling_rate"] ?: nested?.get("sampling_rate"))?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            return LosslessStream(
                url = url,
                format = StreamFormat(
                    codec = "flac",
                    bitDepth = (payload["bit_depth"] ?: nested?.get("bit_depth"))?.jsonPrimitive?.intOrNull,
                    sampleRateHz = rate?.let { if (it < 1000) (it * 1000).toInt() else it.toInt() },
                ),
            )
        }
    }

    /**
     * Built-in Apple Music ALAC lossless source (Beta): catalogue search via Apple Music's
     * public web developer token (`amp-api.music.apple.com`), direct ALAC stream URLs via the
     * shared `api.zarz.moe/v2` broker. Ported from Mornye-Extension `apple-music` (LGPL-3.0).
     */
    data object AppleMusic : LosslessProvider("apple", "Apple Music", "apple-music@1.5.2") {
        private const val STOREFRONT = "us"
        private const val CATALOG_API = "https://amp-api.music.apple.com/v1/catalog/$STOREFRONT"
        private const val WEB_PAGE = "https://music.apple.com/us/browse"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val MAX_URL_CACHE = 256
        private const val MAX_TEXT_BYTES = 4 * 1024 * 1024
        private val DEV_TOKEN_PARAM = Regex("""devToken=([A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+)""")
        private val BUNDLE_INDEX_SRC = Regex("""src="(/assets/index[^"]*\.js)"""")
        private val BUNDLE_ANY_SRC = Regex("""src="(/assets/[^"]*\.js)"""")
        private val JWT_HEADERS = listOf(
            "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IldlYlBsYXlLaWQifQ.",
            "eyJ0eXAiOiJKV1QiLCJhbGciOiJFUzI1NiIsImtpZCI6IldlYlBsYXlLaWQifQ.",
        )
        private val APPLE_MEDIA_URL = Regex(
            """^https://(?:api\.zarz\.moe/v2/media/app/[A-Za-z0-9_-]{16,80}|media\.zarz\.moe/m/[a-f0-9]{48})\?token=[A-Za-z0-9_.-]+$""",
        )

        private val tokenLock = Mutex()
        private var token = ""
        private var tokenExpires: Instant = Instant.EPOCH

        private val trackUrlCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
                size > MAX_URL_CACHE
        }

        private suspend fun accessToken(): String = tokenLock.withLock {
            if (token.isNotBlank() && Instant.now() < tokenExpires) return token
            val page = httpText(WEB_PAGE, overrideUserAgent = WEB_USER_AGENT, maxBytes = MAX_TEXT_BYTES)
                ?: throw ZarzException("Failed to fetch music.apple.com developer token page")
            var found = extractDevToken(page)
            if (found == null) {
                val matches = BUNDLE_INDEX_SRC.findAll(page).toList()
                    .ifEmpty { BUNDLE_ANY_SRC.findAll(page).toList() }
                for (match in matches.take(6)) {
                    val path = match.groupValues.getOrNull(1) ?: continue
                    if ("-legacy" in path) continue
                    val bundle = httpText("https://music.apple.com$path", overrideUserAgent = WEB_USER_AGENT, maxBytes = MAX_TEXT_BYTES)
                        ?: continue
                    found = extractJwt(bundle)
                    if (found != null) break
                }
            }
            val resolved = found ?: throw ZarzException("Could not find Apple Music developer token")
            token = resolved
            tokenExpires = Instant.ofEpochMilli(tokenExpiryMs(resolved, System.currentTimeMillis()))
            resolved
        }

        override suspend fun search(query: String, limit: Int): List<LosslessTrack> {
            val clampedLimit = limit.coerceIn(1, 25)
            val url = "$CATALOG_API/search?term=${encode(query)}&types=songs&limit=$clampedLimit"
            var body: JsonElement? = null
            var lastCode = 0
            for (attempt in 0..1) {
                val devToken = accessToken()
                val (code, parsed) = http(
                    url,
                    headers = mapOf(
                        "Authorization" to "Bearer $devToken",
                        "Origin" to "https://music.apple.com",
                        "Referer" to "https://music.apple.com/",
                    ),
                    overrideUserAgent = WEB_USER_AGENT,
                )
                lastCode = code
                if (code == 401 && attempt == 0) {
                    tokenLock.withLock {
                        token = ""
                        tokenExpires = Instant.EPOCH
                    }
                    continue
                }
                body = parsed
                break
            }
            val items = body?.jsonObject
                ?.get("results")?.jsonObject
                ?.get("songs")?.jsonObject
                ?.get("data")?.jsonArray
                ?: throw ZarzException("Apple Music search failed (HTTP $lastCode)")
            return items.mapNotNull { element ->
                val track = element.jsonObject
                val id = track.str("id").ifBlank { return@mapNotNull null }
                val attr = track["attributes"] as? JsonObject ?: return@mapNotNull null
                val trackUrl = attr.str("url")
                if (trackUrl.startsWith("https://music.apple.com/", ignoreCase = true)) {
                    synchronized(trackUrlCache) { trackUrlCache[id] = trackUrl }
                }
                val artwork = (attr["artwork"] as? JsonObject)?.str("url")
                    ?.takeIf { it.isNotBlank() }
                    ?.replace("{w}", "640")
                    ?.replace("{h}", "640")
                LosslessTrack(
                    id = id,
                    title = attr.str("name"),
                    artist = attr.str("artistName"),
                    album = attr.str("albumName").ifBlank { null },
                    durationSec = attr["durationInMillis"]?.jsonPrimitive?.intOrNull?.div(1000),
                    coverUrl = artwork,
                    explicit = attr.str("contentRating").equals("explicit", ignoreCase = true),
                )
            }
        }

        // Direct ALAC stream only: Atmos/AC-3/AAC256 use async broker job polling which is too
        // slow for instant playback.
        override suspend fun stream(trackId: String): LosslessStream? {
            val cachedUrl = synchronized(trackUrlCache) { trackUrlCache[trackId] }
            val trackUrl = appleTrackUrl(trackId, cachedUrl, STOREFRONT)
            val startedAt = Instant.now()
            var ticketAt = startedAt
            val payload = session.post(
                "/dl/app/download",
                buildJsonObject {
                    put("url", trackUrl)
                    put("codec", "alac")
                },
            ) {
                mapOf("X-Zarz-Ticket" to ticket("app", trackUrl, hashPrefix = "apple"))
                    .also { ticketAt = Instant.now() }
            }
            slowBroker("Apple Music", trackId, startedAt, ticketAt)
            val codec = payload.str("codec")
            val requested = payload.str("requested_codec")
            val delivery = payload.str("delivery")
            val url = payload.str("download_url")
            if (codec != "alac" || (requested.isNotBlank() && requested != "alac") ||
                delivery != "direct_stream" || !isValidAppleMediaUrl(url)
            ) {
                TrackLog.w(TAG, "Apple Music: rejected unexpected ALAC stream payload for $trackId (codec=$codec, delivery=$delivery)")
                return null
            }
            val sampleRate = (payload["sampleRate"] ?: payload["sample_rate"])
                ?.jsonPrimitive?.intOrNull
            val bitDepth = (payload["bitDepth"] ?: payload["bit_depth"])
                ?.jsonPrimitive?.intOrNull
            return LosslessStream(
                url = url,
                format = StreamFormat(
                    codec = "alac",
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                ),
            )
        }

        internal fun extractDevToken(html: String): String? =
            DEV_TOKEN_PARAM.find(html)?.groupValues?.getOrNull(1) ?: extractJwt(html)

        internal fun extractJwt(text: String): String? {
            var idx = -1
            for (prefix in JWT_HEADERS) {
                idx = text.indexOf(prefix)
                if (idx >= 0) break
            }
            if (idx < 0) return null
            var end = idx
            while (end < text.length) {
                val c = text[end]
                val ok = (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') ||
                    c == '_' || c == '-' || c == '.'
                if (!ok) break
                end++
            }
            val candidate = text.substring(idx, end)
            val parts = candidate.split('.')
            return candidate.takeIf { parts.size == 3 && parts.all(String::isNotEmpty) }
        }

        internal fun tokenExpiryMs(jwt: String, nowMs: Long): Long {
            val fallback = nowMs + 12L * 60L * 60L * 1000L
            return runCatching {
                val payloadB64 = jwt.split('.').getOrNull(1) ?: return fallback
                val decoded = Base64.getUrlDecoder().decode(payloadB64).toString(StandardCharsets.UTF_8)
                val exp = json.parseToJsonElement(decoded).jsonObject["exp"]
                    ?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?: return fallback
                (exp * 1000L) - 300_000L
            }.getOrDefault(fallback)
        }

        internal fun appleTrackUrl(trackId: String, directUrl: String?, storefront: String = STOREFRONT): String {
            val trimmed = directUrl?.trim().orEmpty()
            return if (trimmed.startsWith("https://music.apple.com/", ignoreCase = true)) {
                trimmed
            } else {
                "https://music.apple.com/$storefront/song/$trackId"
            }
        }

        internal fun isValidAppleMediaUrl(value: String): Boolean =
            APPLE_MEDIA_URL.matches(value)
    }

    companion object {
        private const val TAG = "YouPlay"
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Sent on every broker and catalogue call. Matches what Mornye sends to api.zarz.moe
         * (`Mornye/{AppInfo.version}`, no `v`, no platform); bump with Mornye's releases.
         * Set at build time from LOSSLESS_USER_AGENT (local.properties or the environment).
         */
        const val userAgent: String = LOSSLESS_USER_AGENT

        val all: List<LosslessProvider> by lazy { listOf(Tidal, Qobuz, AppleMusic) }

        private val timedClient by lazy {
            Http.transportClient.newBuilder()
                .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }

        fun byId(id: String): LosslessProvider? = all.firstOrNull { it.id == id }

        private fun JsonObject.str(name: String): String =
            (this[name] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull.orEmpty()

        /** Names a broker stream that took over [SLOW_BROKER_MS], split into its ticket and download calls. */
        private fun slowBroker(label: String, trackId: String, startedAt: Instant, ticketAt: Instant) {
            val now = Instant.now()
            val total = now.toEpochMilli() - startedAt.toEpochMilli()
            if (total < SLOW_BROKER_MS) return
            TrackLog.d(
                TAG,
                "  🐢 $label broker took ${total}ms for $trackId " +
                    "(ticket ${ticketAt.toEpochMilli() - startedAt.toEpochMilli()}ms, " +
                    "link ${now.toEpochMilli() - ticketAt.toEpochMilli()}ms)",
            )
        }

        private const val SLOW_BROKER_MS = 3_000L

        private suspend fun http(
            url: String,
            method: String = "GET",
            headers: Map<String, String> = emptyMap(),
            body: String? = null,
            contentType: String? = null,
            overrideUserAgent: String? = null,
        ): Pair<Int, JsonElement?> = withContext(Dispatchers.IO) {
            val requestBuilder = Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("User-Agent", overrideUserAgent ?: userAgent)
            headers.forEach { (key, value) -> requestBuilder.header(key, value) }
            if (method.equals("POST", ignoreCase = true)) {
                requestBuilder.post((body.orEmpty()).toRequestBody((contentType ?: "application/json").toMediaType()))
            }
            val response = timedClient.newCall(requestBuilder.build()).execute()
            response.use {
                val code = it.code
                val text = it.body?.string().orEmpty()
                code to if (code in 200..299) runCatching { json.parseToJsonElement(text) }.getOrNull() else null
            }
        }

        private suspend fun httpText(
            url: String,
            overrideUserAgent: String? = null,
            maxBytes: Int = 4 * 1024 * 1024,
        ): String? = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url)
                .header("User-Agent", overrideUserAgent ?: userAgent)
                .build()
            val response = timedClient.newCall(request).execute()
            response.use {
                if (it.code !in 200..299) return@withContext null
                val stream = it.body?.byteStream() ?: return@withContext null
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toString(StandardCharsets.UTF_8.name())
            }
        }
    }
}

private fun encode(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
