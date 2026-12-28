package com.music.bitchord.data.sources.lossless

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Where session records are kept. Each platform points these at its own
 * (preferably encrypted) store at startup; until then nothing persists.
 */
object LosslessStore {
    var read: (key: String) -> String? = { null }
    var write: (key: String, value: String?) -> Unit = { _, _ -> }

    /**
     * Saves a DASH manifest the provider handed over as text and returns a URL the player can
     * open it from, or null where the player can't play DASH — the stream is passed over.
     */
    var manifestFile: (name: String, mpd: String) -> String? = { _, _ -> null }
}

/** The broker wants its one-time browser check (a captcha) before it will answer. */
class VerificationRequired(val url: String = "") : Exception("Verification required")

class ZarzException(message: String) : Exception(message)

/**
 * A signed session with the `api.zarz.moe` broker the SpotiFLAC / Mornye Tidal and Qobuz
 * extensions stream through (LGPL-3.0, github.com/mornyeapp/Mornye — `signed_session/`).
 *
 * The handshake: `/bootstrap` either hands back a session or a challenge URL; the challenge is a
 * captcha page that redirects to [CALLBACK] carrying a `grant`, which `/session/exchange` trades
 * for a session id and secret. Every call after that is HMAC-signed with a key that rolls every
 * [WINDOW_SECONDS]. The broker scopes a session to [appVersion], so each provider holds its own.
 */
class ZarzSession(
    val appVersion: String,
    /** The broker; tests point it at a local stand-in so an expired session's bootstrap never leaves the machine. */
    var base: String = BASE,
    private val userAgent: () -> String,
) {

    @Serializable
    private data class Record(
        @SerialName("install_id") val installId: String = randomHex(16),
        @SerialName("session_id") val sessionId: String = "",
        @SerialName("session_secret") val sessionSecret: String = "",
        @SerialName("expires_at") val expiresAt: String = "",
    ) {
        fun expiry(): Instant? = expiresAt.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }
        fun usable(now: Instant) = held() && (expiry()?.let { now < it } ?: true)
        fun held() = sessionId.isNotBlank() && sessionSecret.isNotBlank()
        fun cleared() = copy(sessionId = "", sessionSecret = "", expiresAt = "")
    }

    private val key = "zarz_session_" + appVersion.substringBefore('@')
    private val mutex = Mutex()
    @Volatile
    private var record: Record = LosslessStore.read(key)
        ?.let { runCatching { json.decodeFromString(Record.serializer(), it) }.getOrNull() }
        ?: Record()
    // Held, not usable: a session that ran out while the app was closed is asked to be granted again (as Mornye
    // does) by the first [renewOrCheck] or request, and only reported lost when the broker wants its captcha.
    private val _verified = MutableStateFlow(record.held())

    /** Whether a usable session is held, for the sources screens. */
    val verified: StateFlow<Boolean> get() = _verified

    private val _expiresAt = MutableStateFlow(record.expiry()?.takeIf { record.usable(Instant.now()) }?.toEpochMilli())
    /**
     * When the session held ends, as the broker stated it (epoch ms), or null when none is held or it states no end.
     * Moves later when the session is renewed, which happens by itself during its last hour of use.
     */
    val expiresAtMs: StateFlow<Long?> get() = _expiresAt

    private val _expired = MutableStateFlow(false)
    /** The last session ran out or was revoked (not [forget]); cleared once verified again or switched by hand. */
    val expired: StateFlow<Boolean> get() = _expired

    private val _lost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /**
     * Fires when a session the listener held is lost: past its end, or refused by the broker. Each platform turns
     * the source off and says so once. Not replayed (an old loss must not be reported twice); a listener that
     * starts after one, such as a session found expired at launch, reads [expired] — see
     * [com.music.bitchord.data.sources.lossless.LosslessSource.lossesOf].
     */
    val lost: SharedFlow<Unit> get() = _lost

    /**
     * Reports a session that has passed its end as lost without waiting for the next request: a capped quality never
     * makes one, and the sources screen would go on saying "Verified" for a session that no longer works.
     */
    fun check() {
        val now = Instant.now()
        if (!record.usable(now)) lose(record, "past its end (${record.expiresAt}, clock $now)")
    }

    /**
     * Renews a session in its last hour (no captcha), then [check]s it. Called by the expiry watcher, so a session
     * is extended even when nothing streams through it; requests alone would leave an idle one to run out.
     */
    suspend fun renewOrCheck() {
        refresh(onlyIfDue = true)
        regrantIfPastEnd()
        check()
    }

    /**
     * A session past its end gets one bootstrap before it counts as lost, as in Mornye: the broker often grants this
     * install a new session outright, with no captcha. A failed or challenged bootstrap leaves it for [check].
     */
    private suspend fun regrantIfPastEnd(): Boolean {
        val held = record
        if (!held.held() || held.usable(Instant.now())) return false
        val again = try {
            regranted(held) && record.usable(Instant.now())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
        if (again) TrackLog.d(TAG, "$appVersion: session ran out; granted again without a captcha until ${record.expiresAt}")
        return again
    }

    /**
     * Renews now, whatever time is left (an expiry reminder was tapped): the new end (epoch ms), or null when there
     * was no session to renew or the broker refused, which leaves verifying again by hand.
     */
    suspend fun renewNow(): Long? {
        val renewed = refresh(onlyIfDue = false)
        check()
        return if (renewed) _expiresAt.value else null
    }

    /** Drops [stale] (if still the one held) and reports it lost; [why] goes to the track log. */
    private fun lose(stale: Record, why: String) {
        if (record != stale || stale.sessionId.isBlank()) return
        TrackLog.w(TAG, "$appVersion: verification lost: $why")
        save(stale.cleared())
        _expired.value = true
        _lost.tryEmit(Unit)
    }

    /** Re-reads the store; platforms call this once [LosslessStore] is wired, in case it was read before. */
    fun reload() {
        record = LosslessStore.read(key)
            ?.let { runCatching { json.decodeFromString(Record.serializer(), it) }.getOrNull() }
            ?: record
        // Past its end is not lost yet: see [_verified]. The expiry watcher's first pass asks again or reports it.
        _verified.value = record.held()
        _expiresAt.value = record.expiry()?.takeIf { record.usable(Instant.now()) }?.toEpochMilli()
    }

    private fun save(next: Record) {
        record = next
        LosslessStore.write(key, json.encodeToString(Record.serializer(), next))
        _verified.value = next.usable(Instant.now())
        _expiresAt.value = next.expiry()?.takeIf { _verified.value }?.toEpochMilli()
        if (_verified.value) _expired.value = false
    }

    /** Drops the session by hand (the switch): no [lost] report, and no longer [expired]. */
    fun forget() {
        _expired.value = false
        save(record.cleared())
    }

    /**
     * The captcha page to show, or "" when the broker granted a session outright. Bootstrap is
     * unsigned; the `state` it carries is echoed back on the callback and is not checked here — the
     * grant is only ever read from a page this app opened itself.
     *
     * [callback] is where the page sends its grant: the default is caught inside an in-app WebView;
     * desktop passes a loopback URL so the check can run in the real browser, which the captcha
     * accepts where an embedded old WebKit does not.
     */
    suspend fun verificationUrl(callback: String = CALLBACK): String = mutex.withLock {
        val body = bootstrap()
        if (granted(body)) return ""
        val url = body.str("auth_url").ifBlank { body.str("challenge_url") }.ifBlank {
            body.str("challenge_id").takeIf { it.isNotBlank() }?.let {
                "$base/challenge?id=${encode(it)}&cb=${encode("$CALLBACK?cb_version=v2grant")}"
            }
        } ?: throw ZarzException("Verification service returned neither a session nor a challenge")
        if (callback == CALLBACK) return url
        // As Mornye-Python's desktop flow: the challenge page with `cb` replaced outright.
        val parsed = body.str("challenge_url").ifBlank { url }.toHttpUrlOrNull()
            ?: throw ZarzException("Verification service returned an unusable challenge URL")
        parsed.newBuilder().setQueryParameter("cb", callback).build().toString()
    }

    /** Asks [base] for a session for this install: one outright, or a challenge (see [verificationUrl]). */
    private suspend fun bootstrap(): JsonObject {
        val response = send(
            "GET",
            "$base/bootstrap?app_version=${encode(appVersion)}&install_id=${record.installId}",
            null,
            emptyMap(),
        )
        if (response.first !in 200..299) throw ZarzException("Verification service returned HTTP ${response.first}")
        return parse(response)
    }

    /** Keeps the session a bootstrap [body] granted outright; false when it holds a challenge instead. */
    private fun granted(body: JsonObject): Boolean {
        val session = body.str("session_id")
        if (session.isBlank() || body.str("session_secret").isBlank()) return false
        save(record.copy(sessionId = session, sessionSecret = body.str("session_secret"), expiresAt = body.str("expires_at")))
        return true
    }

    /**
     * After a VERIFY_REQUIRED: whether the broker hands this install a session again without its captcha. The
     * session refused is still alive (renewals and tickets go through), so it is not dropped while the broker will
     * grant another. A failed bootstrap throws, which fails this request and keeps the session.
     */
    private suspend fun regranted(stale: Record): Boolean = mutex.withLock {
        if (record != stale) return@withLock true
        granted(bootstrap())
    }

    /** Trades the grant from the captcha callback for a session. */
    suspend fun completeGrant(grant: String) = mutex.withLock {
        val body = buildJsonObject {
            put("grant", grant)
            put("install_id", record.installId)
            put("app_version", appVersion)
            put("platform", PLATFORM)
        }.toString()
        val response = send("POST", "$base/session/exchange", body, mapOf("Content-Type" to "application/json"))
        if (response.first !in 200..299) throw ZarzException("Verification was not accepted (HTTP ${response.first})")
        val fields = parse(response)
        if (fields.str("session_id").isBlank() || fields.str("session_secret").isBlank()) {
            throw ZarzException("Verification response held no session")
        }
        save(record.copy(sessionId = fields.str("session_id"), sessionSecret = fields.str("session_secret"), expiresAt = fields.str("expires_at")))
        TrackLog.d(TAG, "$appVersion: verified")
    }

    /**
     * A signed POST to [path] under [base]. Throws [VerificationRequired] when the broker wants
     * the captcha again — the session is dropped then, so the sources screen shows "Verify".
     * [headers] are asked for again on each attempt: a ticket is spent by the first one.
     */
    suspend fun post(path: String, body: JsonObject, headers: suspend () -> Map<String, String> = { emptyMap() }): JsonObject =
        call("POST", path, body.toString(), headers)

    /** A signed GET; [path] may carry a query, which (as in Mornye) is not part of the signature. */
    suspend fun get(path: String): JsonObject = call("GET", path, null) { emptyMap() }

    private suspend fun call(method: String, path: String, text: String?, headers: suspend () -> Map<String, String>): JsonObject {
        refresh(onlyIfDue = true)
        var providerRetries = 0
        var renewed = false
        var bootstrapped = false
        while (true) {
            val current = record
            if (!current.usable(Instant.now())) {
                if (!bootstrapped) {
                    bootstrapped = true
                    if (regrantIfPastEnd()) continue
                }
                mutex.withLock { lose(current, "past its end (${current.expiresAt}, clock ${Instant.now()})") }
                throw VerificationRequired()
            }
            val signed = signedHeaders(
                current, method, "/v2" + path.substringBefore('?'), text.orEmpty(),
                System.currentTimeMillis(), randomHex(12),
            )
            val json = if (text != null) mapOf("Content-Type" to "application/json") else emptyMap()
            val response = send(method, base + path, text, signed + json + headers())
            val error = runCatching { parse(response) }.getOrNull()
            val code = error?.str("code")?.uppercase().orEmpty()
            val origin = error?.str("origin")?.lowercase().orEmpty()
            when {
                response.first in 200..299 -> return parse(response)
                response.first == 503 && origin == "provider" && code == "PROVIDER_UNAVAILABLE" && providerRetries < 2 -> {
                    providerRetries++
                    delay(PROVIDER_RETRY_MS)
                }
                (response.first == 401 && code == "SESSION_INVALID") || (response.first == 428 && code == "VERIFY_REQUIRED") -> {
                    val why = "HTTP ${response.first} $code for ${path.substringBefore('?')}" +
                        (error?.str("error")?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty())
                    // One refusal used to end the session for good, before its stated end: a request signed with the
                    // secret a renewal had just replaced, or one that crossed a signing window in flight, was enough.
                    // Signed again with what is held now, it is lost only if refused a second time. A 401 is a stale
                    // secret, so renew first. A 428 is the broker wanting its check again while the session itself
                    // still renews (seen 2026-12-17, Tidal and Qobuz in the same second): renewing doesn't answer
                    // that, a fresh bootstrap may, and only when it hands back a captcha is the session lost.
                    // Then, as Mornye does for both refusals, a bootstrap: the broker often grants this install a
                    // new session outright.
                    if (record != current) continue
                    if (response.first == 401 && !renewed) {
                        renewed = true
                        TrackLog.w(TAG, "$appVersion: $why; renewing and asking again")
                        refresh(onlyIfDue = false)
                        continue
                    }
                    if (!bootstrapped) {
                        bootstrapped = true
                        if (regranted(current)) {
                            TrackLog.w(TAG, "$appVersion: $why; granted again without a captcha, asking again")
                            continue
                        }
                    }
                    mutex.withLock { lose(current, why) }
                    throw VerificationRequired()
                }
                else -> throw ZarzException(
                    "HTTP ${response.first} for $path" + (error?.str("error")?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()),
                )
            }
        }
    }

    /** Mornye refreshes within the last hour of a session's life; a failure leaves the old one in use. */
    private suspend fun refresh(onlyIfDue: Boolean): Boolean = mutex.withLock {
        val now = Instant.now()
        val expiry = record.expiry() ?: return@withLock false
        if (!record.usable(now) || (onlyIfDue && expiry.epochSecond - now.epochSecond > 3600L)) return@withLock false
        val text = buildJsonObject { put("install_id", record.installId) }.toString()
        try {
            val signed = signedHeaders(record, "POST", "/v2/session/refresh", text, now.toEpochMilli(), randomHex(12))
            val response = send("POST", "$base/session/refresh", text, signed + ("Content-Type" to "application/json"))
            if (response.first in 200..299) {
                val fields = parse(response)
                save(
                    record.copy(
                        sessionId = fields.str("session_id").ifBlank { record.sessionId },
                        sessionSecret = fields.str("session_secret").ifBlank { record.sessionSecret },
                        expiresAt = fields.str("expires_at").ifBlank { record.expiresAt },
                    ),
                )
                TrackLog.d(TAG, "$appVersion: session renewed until ${record.expiresAt}")
                true
            } else {
                TrackLog.w(TAG, "$appVersion: session refresh returned HTTP ${response.first}")
                false
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            TrackLog.w(TAG, "$appVersion: session refresh failed: ${e.message}")
            false
        }
    }

    private suspend fun send(method: String, url: String, body: String?, headers: Map<String, String>): Pair<Int, String> =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val requestBuilder = Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("User-Agent", userAgent())
            headers.forEach { (key, value) -> requestBuilder.header(key, value) }
            when (method.uppercase()) {
                "POST" -> requestBuilder.post((body.orEmpty()).toRequestBody((headers["Content-Type"] ?: "application/json").toMediaType()))
                else -> requestBuilder.get()
            }
            val call = Http.transportClient.newCall(requestBuilder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    if (cont.isActive) cont.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    try {
                        response.use { res ->
                            val result = res.code to res.body?.string().orEmpty()
                            if (cont.isActive) cont.resumeWith(Result.success(result))
                        }
                    } catch (e: Throwable) {
                        if (cont.isActive) cont.resumeWith(Result.failure(e))
                    }
                }
            })
        }

    private fun parse(response: Pair<Int, String>): JsonObject =
        json.parseToJsonElement(response.second).jsonObject

    private fun JsonObject.str(name: String): String =
        this[name]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()

    private fun signedHeaders(record: Record, method: String, path: String, body: String, nowMs: Long, nonce: String): Map<String, String> =
        signedHeaders(record.sessionId, record.sessionSecret, appVersion, method, path, body, nowMs, nonce)

    companion object {
        const val BASE = "https://api.zarz.moe/v2"
        /** Where the captcha page sends its grant. Never opened by the OS: the WebView catches it. */
        const val CALLBACK = "mornye://session-grant"
        private const val SCHEME = "ZARZ-HMAC-V1"
        private const val PREFIX = "X-Zarz-"
        private const val PLATFORM = "extension"
        private const val WINDOW_SECONDS = 300L
        internal const val PROVIDER_RETRY_MS = 1_500L
        private const val TAG = "YouPlay"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** The `grant` on a captcha callback, or null when [url] is not one. */
        fun grantFrom(url: String, callback: String = CALLBACK): String? {
            if (!url.startsWith(callback)) return null
            return url.substringAfter('?', "").split('&')
                .firstOrNull { it.startsWith("grant=") }
                ?.removePrefix("grant=")
                ?.let { runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrNull() ?: it }
                ?.takeIf { it.isNotBlank() }
        }

        /** Hex SHA-256, as the broker hashes ticket resources and bodies. */
        fun sha256Hex(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        /** Ported from Mornye's `protocol::signed_headers`; pure so it can be checked against fixed inputs. */
        fun signedHeaders(
            sessionId: String,
            sessionSecret: String,
            appVersion: String,
            method: String,
            path: String,
            body: String,
            nowMs: Long,
            nonce: String,
        ): Map<String, String> {
            val iso = Instant.ofEpochMilli(nowMs).toString()
            val timestamp = iso.substringBefore('.').removeSuffix("Z") + "." + (nowMs % 1000).toString().padStart(3, '0') + "Z"
            val hash = sha256Hex(body)
            val window = (nowMs / 1000) / WINDOW_SECONDS
            val rolling = hmac(sessionSecret, "$window:$sessionId")
            val signing = listOf(SCHEME, method, path, "", hash, timestamp, nonce, sessionId, appVersion, PLATFORM).joinToString("\n")
            return mapOf(
                "Session" to sessionId,
                "Timestamp" to timestamp,
                "Nonce" to nonce,
                "Body-SHA256" to hash,
                "Signature" to hmac(rolling, signing),
                "App-Version" to appVersion,
                "Platform" to PLATFORM,
            ).mapKeys { PREFIX + it.key }
        }

        private fun hmac(key: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
            val raw = mac.doFinal(message.toByteArray(StandardCharsets.UTF_8))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        }

        private fun randomHex(bytes: Int): String =
            (UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""))
                .take(bytes * 2)
    }
}

private fun encode(value: String): String =
    java.net.URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
