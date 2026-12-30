package com.music.bitchord.data.listentogether

import android.os.SystemClock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

/**
 * Lightweight embedded HTTP/1.1 + RFC 6455 WebSocket party server hosted on the
 * creator's Android device for same-Wi-Fi / Mobile Hotspot Listen Together sessions.
 *
 * Speaks the exact wire protocol of `backend/` so YouPlay, ChordPlay, and BitChord
 * can all join the same local party using `http://<lan-ip>:<port>`.
 */
class LocalPartyServer(
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val rng = SecureRandom()
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var pool: java.util.concurrent.ExecutorService? = null
    private var heartbeatExec: ScheduledExecutorService? = null
    private var closeDeadlineExec: ScheduledExecutorService? = null

    @Volatile
    var port: Int = 0
        private set

    @Volatile
    var activePartyCode: String? = null
        private set

    @Volatile
    var activeHostName: String = ""
        private set

    @Volatile
    private var party: HostedParty? = null
    private val partyLock = Any()
    private val sockets = ConcurrentHashMap<String, ClientSocket>()
    private val closingSockets = ConcurrentHashMap.newKeySet<ClientSocket>()

    data class LiveStats(val code: String, val hostName: String, val memberCount: Int, val maxMembers: Int)

    fun liveStats(): LiveStats? = synchronized(partyLock) {
        val p = party ?: return null
        val host = p.members.values.firstOrNull { it.isHost }?.displayName ?: activeHostName
        LiveStats(p.code, host, p.members.size, p.maxMembers)
    }

    /** Starts listening on `0.0.0.0:0` (or [preferredPort]). Returns the bound port. */
    fun start(preferredPort: Int = DEFAULT_PORT): Int {
        if (running.get()) return port
        val socket = runCatching { ServerSocket(preferredPort, 32, InetAddress.getByName("0.0.0.0")) }
            .getOrElse { ServerSocket(0, 32, InetAddress.getByName("0.0.0.0")) }
        serverSocket = socket
        port = socket.localPort
        // Bounded pool: one connection handler per LAN peer, capped so a hostile
        // peer cannot spawn unbounded threads. Excess connections are closed.
        val clientThreads = ThreadFactory { r ->
            Thread(r, "YouPlay-LocalPartyClient").apply { isDaemon = true }
        }
        val executor = ThreadPoolExecutor(
            0,
            MAX_CLIENT_THREADS,
            60L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
            clientThreads,
        )
        pool = executor
        running.set(true)

        acceptThread = Thread({
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                try {
                    executor.execute { handleClient(client) }
                } catch (_: RejectedExecutionException) {
                    runCatching { client.close() }
                }
            }
        }, "YouPlay-LocalPartyAccept").apply {
            isDaemon = true
            start()
        }

        heartbeatExec = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "YouPlay-LocalPartyHeartbeat").apply { isDaemon = true }
        }.also { exec ->
            exec.scheduleAtFixedRate({ broadcastHeartbeat() }, 3, 4, TimeUnit.SECONDS)
        }
        closeDeadlineExec = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "YouPlay-LocalPartyCloseDeadline").apply { isDaemon = true }
        }
        return port
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        heartbeatExec?.shutdownNow()
        heartbeatExec = null
        closeDeadlineExec?.shutdownNow()
        closeDeadlineExec = null
        sockets.values.forEach { it.close() }
        sockets.clear()
        closingSockets.toList().forEach { it.close() }
        closingSockets.clear()
        synchronized(partyLock) {
            party = null
            activePartyCode = null
            activeHostName = ""
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        pool?.shutdownNow()
        pool = null
        port = 0
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            val requestLine = LanPartyTransport.readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1].substringBefore('?')
            val headers = LanPartyTransport.readHeaders(input)
            val origin = headers["origin"]

            if (!origin.isNullOrBlank() && allowedOrigin(origin) == null) {
                writeHttp(output, 403, "text/plain", "", origin)
                return
            }

            if (method == "OPTIONS") {
                writeHttp(output, 204, "text/plain", "", origin)
                return
            }

            if (method == "GET" && rawTarget.startsWith("/ws/parties/")) {
                val code = rawTarget.removePrefix("/ws/parties/").trim('/').uppercase()
                handleWebSocket(socket, input, output, headers, code, origin)
                return
            }

            when {
                method == "GET" && rawTarget == "/healthz" ->
                    writeJson(output, 200, """{"ok":true}""", origin)

                method == "GET" && rawTarget == "/api/time" ->
                    writeJson(output, 200, """{"serverMs":${nowMs()}}""", origin)

                method == "POST" && rawTarget == "/api/parties" -> {
                    val body = String(
                        LanPartyTransport.readHttpBody(input, headers, MAX_REQUEST_BODY_BYTES),
                        StandardCharsets.UTF_8,
                    )
                    handleCreate(output, body, origin)
                }

                method == "GET" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/preview") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/preview").trim('/').uppercase()
                    handlePreview(output, code, origin)
                }

                method == "POST" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/join") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/join").trim('/').uppercase()
                    val body = String(
                        LanPartyTransport.readHttpBody(input, headers, MAX_REQUEST_BODY_BYTES),
                        StandardCharsets.UTF_8,
                    )
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleJoin(output, code, body, bearer, origin)
                }

                method == "POST" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/leave") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/leave").trim('/').uppercase()
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleLeave(output, code, bearer, origin)
                }

                method == "GET" && rawTarget.startsWith("/api/parties/") -> {
                    val code = rawTarget.removePrefix("/api/parties/").trim('/').uppercase()
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleGetParty(output, code, bearer, origin)
                }

                else -> writeError(output, 404, "not_found", "Not found.", origin)
            }
        } catch (_: Throwable) {
            // Client dropped or malformed request; ignore cleanly.
        } finally {
            if (!socket.isClosed) {
                runCatching { socket.close() }
            }
        }
    }

    private fun handleCreate(output: BufferedOutputStream, body: String, origin: String?) {
        val req = runCatching { json.decodeFromString(JoinRequest.serializer(), body) }.getOrNull()
            ?: return writeError(output, 400, "invalid_json", "Invalid JSON body.", origin)
        val displayName = req.displayName.trim().take(80)
        if (req.userId.isBlank() || req.deviceId.isBlank() || displayName.isBlank()) {
            return writeError(output, 422, "validation_error", "Missing identity fields.", origin)
        }
        val max = (req.maxMembers ?: 5).coerceIn(2, 10)
        val now = nowMs()
        val code = randomCode()
        val memberId = randomHex(12)
        val token = randomHex(24)
        val member = HostedMember(
            memberId = memberId,
            userId = req.userId.trim(),
            deviceId = req.deviceId.trim(),
            displayName = displayName,
            avatarUrl = req.avatarUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            token = token,
            isHost = true,
            connected = false,
            joinedAtMs = now,
            lastSeenMs = now,
        )
        val snapshot: PartySnapshot
        val youWire: PartyMember
        val staleSockets: List<ClientSocket>
        val oldCode: String?
        synchronized(partyLock) {
            oldCode = party?.code
            val newParty = HostedParty(
                code = code,
                createdAtMs = now,
                maxMembers = max,
                autoplayEnabled = req.autoplayEnabled ?: false,
                anchorMs = now,
                updatedAtMs = now,
            )
            newParty.members[memberId] = member
            party = newParty
            activePartyCode = code
            activeHostName = displayName
            snapshot = newParty.toSnapshot(now)
            youWire = member.toWire()
            // A new party replaces any previous hosted party. Close the old
            // party's WebSocket clients so stale members never receive the new
            // party's broadcasts.
            staleSockets = sockets.values.toList()
            sockets.clear()
        }
        val byeFrame = buildJsonObject {
            put("type", "bye")
            put("reason", "party_replaced")
            if (oldCode != null) put("code", oldCode)
        }.toString()
        closeWithByeAsync(staleSockets, byeFrame)
        val membership = PartyMembership(code = code, token = token, you = youWire, party = snapshot, serverMs = now)
        writeJson(output, 201, json.encodeToString(membership), origin)
    }

    private fun handlePreview(output: BufferedOutputStream, code: String, origin: String?) {
        val preview = synchronized(partyLock) {
            val p = party?.takeIf { it.code == code } ?: return@synchronized null
            val ordered = p.members.values.sortedBy { it.joinedAtMs }
            val host = ordered.firstOrNull { it.isHost }?.displayName.orEmpty()
            PartyPreview(
                code = p.code,
                hostName = host,
                memberCount = ordered.size,
                maxMembers = p.maxMembers,
                isFull = ordered.size >= p.maxMembers,
                members = ordered.map {
                    PartyPreviewMember(displayName = it.displayName, avatarUrl = it.avatarUrl, isHost = it.isHost)
                },
            )
        } ?: return writeError(output, 404, "no_such_party", "No party with that code.", origin)
        writeJson(output, 200, json.encodeToString(preview), origin)
    }

    private fun handleJoin(output: BufferedOutputStream, code: String, body: String, bearer: String?, origin: String?) {
        val req = runCatching { json.decodeFromString(JoinRequest.serializer(), body) }.getOrNull()
            ?: return writeError(output, 400, "invalid_json", "Invalid JSON body.", origin)
        val displayName = req.displayName.trim().take(80)
        if (req.userId.isBlank() || req.deviceId.isBlank() || displayName.isBlank()) {
            return writeError(output, 422, "validation_error", "Missing identity fields.", origin)
        }
        val now = nowMs()
        var error: Triple<Int, String, String>? = null
        var membership: PartyMembership? = null
        var membersFrame: String? = null
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code }
            if (p == null) {
                error = Triple(404, "no_such_party", "No party with that code.")
                return@synchronized
            }
            // Identity binds to the bearer token, or to the same user id on
            // the same device. A device id alone is not enough to take over
            // another member's slot.
            val existing = p.members.values.firstOrNull {
                tokenMatches(it.token, bearer) ||
                    (it.deviceId == req.deviceId.trim() && it.userId == req.userId.trim())
            }
            if (existing == null && p.members.size >= p.maxMembers) {
                error = Triple(409, "party_full", "This party is full.")
                return@synchronized
            }
            val member = if (existing != null) {
                existing.copy(
                    displayName = displayName,
                    avatarUrl = req.avatarUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    lastSeenMs = now,
                ).also { p.members[it.memberId] = it }
            } else {
                HostedMember(
                    memberId = randomHex(12),
                    userId = req.userId.trim(),
                    deviceId = req.deviceId.trim(),
                    displayName = displayName,
                    avatarUrl = req.avatarUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    token = randomHex(24),
                    isHost = false,
                    connected = false,
                    joinedAtMs = now,
                    lastSeenMs = now,
                ).also { p.members[it.memberId] = it }
            }
            membership = PartyMembership(
                code = p.code,
                token = member.token,
                you = member.toWire(),
                party = p.toSnapshot(now),
                serverMs = now,
            )
            membersFrame = membersFrameJson(p)
        }
        val failure = error
        if (failure != null) return writeError(output, failure.first, failure.second, failure.third, origin)
        val resultMembership = membership ?: return
        writeJson(output, 200, json.encodeToString(resultMembership), origin)
        membersFrame?.let { broadcast(it) }
    }

    private fun handleGetParty(output: BufferedOutputStream, code: String, bearer: String?, origin: String?) {
        val snapshot = synchronized(partyLock) {
            val p = party?.takeIf { it.code == code } ?: return@synchronized null
            if (p.members.values.none { tokenMatches(it.token, bearer) }) return@synchronized PartySnapshot(code = "__UNAUTH__")
            p.toSnapshot(nowMs())
        } ?: return writeError(output, 404, "no_such_party", "No party with that code.", origin)
        if (snapshot.code == "__UNAUTH__") return writeError(output, 401, "unauthorized", "Bad token.", origin)
        writeJson(output, 200, json.encodeToString(snapshot), origin)
    }

    private fun handleLeave(output: BufferedOutputStream, code: String, bearer: String?, origin: String?) {
        var membersFrame: String? = null
        var kickSocket: ClientSocket? = null
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code } ?: return@synchronized
            val member = p.members.values.firstOrNull { tokenMatches(it.token, bearer) }
                ?: return@synchronized
            p.members.remove(member.memberId)
            kickSocket = sockets.remove(member.memberId)
            if (member.isHost && p.members.isNotEmpty()) {
                val nextHost = p.members.values.minByOrNull { it.joinedAtMs }!!
                p.members[nextHost.memberId] = nextHost.copy(isHost = true)
                activeHostName = nextHost.displayName
            }
            membersFrame = if (p.members.isNotEmpty()) membersFrameJson(p) else null
        }
        kickSocket?.close()
        writeJson(output, 200, """{"ok":true}""", origin)
        membersFrame?.let { broadcast(it) }
    }

    private fun handleWebSocket(
        socket: Socket,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        headers: Map<String, String>,
        code: String,
        origin: String?,
    ) {
        val wsKey = headers["sec-websocket-key"] ?: return writeError(output, 400, "bad_ws", "Missing Sec-WebSocket-Key", origin)
        val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
        val now = nowMs()
        var authError: Triple<Int, String, String>? = null
        var authed: HostedMember? = null
        var authedParty: HostedParty? = null
        var welcomeJson: String? = null
        var membersJson: String? = null
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code }
            if (p == null) {
                authError = Triple(404, "no_such_party", "No party with that code.")
                return@synchronized
            }
            val found = p.members.values.firstOrNull { tokenMatches(it.token, bearer) }
            if (found == null) {
                authError = Triple(401, "bad_token", "Bad token.")
                return@synchronized
            }
            val member = found.copy(connected = true, lastSeenMs = now)
            p.members[member.memberId] = member
            authed = member
            authedParty = p
            welcomeJson = buildJsonObject {
                put("type", "welcome")
                put("you", json.encodeToJsonElement(member.toWire()))
                put("party", json.encodeToJsonElement(p.toSnapshot(now)))
                put("serverMs", now)
            }.toString()
            membersJson = membersFrameJson(p)
        }
        val failure = authError
        if (failure != null) return writeError(output, failure.first, failure.second, failure.third, origin)
        val member = authed ?: return
        val welcome = welcomeJson ?: return
        val membersFrame = membersJson ?: return

        val accept = LanPartyTransport.computeWsAccept(wsKey)
        val upgradeResp = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $accept\r\n\r\n")
        }
        output.write(upgradeResp.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
        socket.soTimeout = 0

        val client = ClientSocket(member.memberId, socket, output)
        var displaced: ClientSocket? = null
        val registered = synchronized(partyLock) {
            val current = party
            if (running.get() && current != null && current === authedParty && current.members.containsKey(member.memberId)) {
                displaced = sockets.put(member.memberId, client)
                true
            } else {
                false
            }
        }
        displaced?.close()
        if (!registered) {
            client.close()
            return
        }
        client.sendText(welcome)
        broadcast(membersFrame)

        try {
            while (running.get()) {
                val text = readServerWsText(input, client) ?: break
                handleWsFrame(member.memberId, client, text)
            }
        } finally {
            if (sockets.remove(member.memberId, client)) {
                val afterMembers = synchronized(partyLock) {
                    val p = party ?: return@synchronized null
                    p.members[member.memberId]?.let {
                        p.members[member.memberId] = it.copy(connected = false, lastSeenMs = nowMs())
                    }
                    membersFrameJson(p)
                }
                if (afterMembers != null) broadcast(afterMembers)
            }
            client.close()
        }
    }

    private fun handleWsFrame(memberId: String, client: ClientSocket, text: String) {
        val frame = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val now = nowMs()
        when (frame["type"]?.jsonPrimitive?.contentOrNull) {
            "ping" -> {
                val clientMs = frame["clientMs"]?.jsonPrimitive?.longOrNull ?: return
                val pong = buildJsonObject {
                    put("type", "pong")
                    put("clientMs", clientMs)
                    put("serverMs", now)
                }.toString()
                client.sendText(pong)
            }

            "report" -> synchronized(partyLock) {
                val p = party ?: return@synchronized
                p.members[memberId]?.let { p.members[memberId] = it.copy(lastSeenMs = now, connected = true) }
            }

            "sync" -> {
                val stateJson = synchronized(partyLock) { party?.let { stateFrameJson(it, now) } } ?: return
                client.sendText(stateJson)
            }

            "syncQueue" -> {
                val queueJson = synchronized(partyLock) { party?.let { queueFrameJson(it) } } ?: return
                client.sendText(queueJson)
            }

            "control" -> handleControl(memberId, client, frame, now)
        }
    }

    private fun handleControl(memberId: String, client: ClientSocket, frame: JsonObject, now: Long) {
        val action = frame["action"]?.jsonPrimitive?.contentOrNull ?: return
        var outState: String? = null
        var outQueue: String? = null
        var outMembers: String? = null
        var outActivity: String? = null
        var kickTarget: ClientSocket? = null
        var errorToSend: String? = null

        synchronized(partyLock) {
            val p = party ?: return
            val sender = p.members[memberId] ?: return
            val hostOnlyAction = action == "kick" || action == "setMaxMembers" || action == "setHostOnlyControl"
            if (hostOnlyAction && !sender.isHost) {
                // Never block on socket I/O while holding the party lock.
                errorToSend = errorFrameJson("forbidden", "Only the host can do that.")
                return@synchronized
            }
            if (p.hostOnlyControl && !sender.isHost) {
                errorToSend = errorFrameJson("controls_locked", "Only the host can control playback.")
                return@synchronized
            }

            var detail = ""
            when (action) {
                "play" -> {
                    val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull ?: p.positionAt(now)
                    p.positionMs = pos.coerceAtLeast(0L)
                    p.isPlaying = true
                    p.anchorMs = now + PLAY_LEAD_MS
                    p.touch(memberId, now)
                }

                "pause" -> {
                    val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull ?: p.positionAt(now)
                    p.positionMs = pos.coerceAtLeast(0L)
                    p.isPlaying = false
                    p.anchorMs = now
                    p.touch(memberId, now)
                }

                "seek" -> {
                    val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull ?: return
                    p.positionMs = pos.coerceAtLeast(0L)
                    p.anchorMs = if (p.isPlaying) now + PLAY_LEAD_MS else now
                    p.touch(memberId, now)
                }

                "setTrack" -> {
                    val track = frame["track"]?.let {
                        runCatching { json.decodeFromJsonElement(PartyTrack.serializer(), it) }.getOrNull()
                    } ?: return
                    val pos = frame["positionMs"]?.jsonPrimitive?.longOrNull ?: 0L
                    val playing = frame["isPlaying"]?.jsonPrimitive?.booleanOrNull ?: true
                    p.track = track
                    p.positionMs = pos.coerceAtLeast(0L)
                    p.isPlaying = playing
                    p.anchorMs = if (playing) now + PLAY_LEAD_MS else now
                    p.startedBy = memberId
                    p.startedByName = sender.displayName
                    val idx = p.queue.indexOfFirst { it.videoId == track.videoId }
                    if (idx >= 0) p.queueIndex = idx
                    detail = track.title
                    p.touch(memberId, now)
                }

                "setQueue" -> {
                    val items = decodeTrackList(frame["queue"]) ?: return
                    val idx = frame["queueIndex"]?.jsonPrimitive?.intOrNull ?: -1
                    p.queue.clear()
                    p.queue.addAll(items.take(MAX_QUEUE))
                    p.queueIndex = idx.coerceIn(-1, p.queue.lastIndex)
                    p.touchQueue(memberId, now)
                    outQueue = queueFrameJson(p)
                }

                "queueAdd" -> {
                    val items = decodeTrackList(frame["tracks"]) ?: return
                    val playNext = frame["playNext"]?.jsonPrimitive?.booleanOrNull ?: false
                    if (playNext && p.queueIndex >= 0) {
                        val insertAt = (p.queueIndex + 1).coerceAtMost(p.queue.size)
                        p.queue.addAll(insertAt, items)
                    } else {
                        p.queue.addAll(items)
                    }
                    if (p.queue.size > MAX_QUEUE) p.queue.subList(MAX_QUEUE, p.queue.size).clear()
                    detail = items.firstOrNull()?.title.orEmpty()
                    p.touchQueue(memberId, now)
                    outQueue = queueFrameJson(p)
                }

                "queueRemove" -> {
                    val vid = frame["videoId"]?.jsonPrimitive?.contentOrNull ?: return
                    val idx = p.queue.indexOfFirst { it.videoId == vid }
                    if (idx >= 0) {
                        p.queue.removeAt(idx)
                        if (idx < p.queueIndex) p.queueIndex--
                        if (p.queueIndex >= p.queue.size) p.queueIndex = p.queue.lastIndex
                        p.touchQueue(memberId, now)
                        outQueue = queueFrameJson(p)
                    }
                }

                "queueClear" -> {
                    p.queue.clear()
                    p.queueIndex = -1
                    p.touchQueue(memberId, now)
                    outQueue = queueFrameJson(p)
                }

                "queueMove" -> {
                    val from = frame["fromIndex"]?.jsonPrimitive?.intOrNull ?: return
                    val to = frame["toIndex"]?.jsonPrimitive?.intOrNull ?: return
                    if (from in p.queue.indices && to in p.queue.indices && from != to) {
                        val moved = p.queue.removeAt(from)
                        p.queue.add(to, moved)
                        p.queueIndex = when (p.queueIndex) {
                            from -> to
                            in (from + 1)..to -> p.queueIndex - 1
                            in to until from -> p.queueIndex + 1
                            else -> p.queueIndex
                        }
                        p.touchQueue(memberId, now)
                        outQueue = queueFrameJson(p)
                    }
                }

                "next" -> {
                    if (p.queueIndex + 1 in p.queue.indices) {
                        p.queueIndex++
                        p.track = p.queue[p.queueIndex]
                        p.positionMs = 0L
                        p.isPlaying = true
                        p.anchorMs = now + PLAY_LEAD_MS
                        p.startedBy = memberId
                        p.startedByName = sender.displayName
                        detail = p.track?.title.orEmpty()
                        p.touch(memberId, now)
                    }
                }

                "previous" -> {
                    if (p.queueIndex - 1 in p.queue.indices) {
                        p.queueIndex--
                        p.track = p.queue[p.queueIndex]
                        p.positionMs = 0L
                        p.isPlaying = true
                        p.anchorMs = now + PLAY_LEAD_MS
                        p.startedBy = memberId
                        p.startedByName = sender.displayName
                        detail = p.track?.title.orEmpty()
                        p.touch(memberId, now)
                    } else {
                        p.positionMs = 0L
                        p.anchorMs = if (p.isPlaying) now + PLAY_LEAD_MS else now
                        p.touch(memberId, now)
                    }
                }

                "setAutoplay" -> {
                    p.autoplayEnabled = frame["enabled"]?.jsonPrimitive?.booleanOrNull ?: return
                    p.touch(memberId, now)
                }

                "setHostOnlyControl" -> {
                    p.hostOnlyControl = frame["enabled"]?.jsonPrimitive?.booleanOrNull ?: return
                    outMembers = membersFrameJson(p)
                }

                "setMaxMembers" -> {
                    val value = frame["maxMembers"]?.jsonPrimitive?.intOrNull ?: return
                    p.maxMembers = value.coerceIn(maxOf(2, p.members.size), 10)
                    outMembers = membersFrameJson(p)
                }

                "kick" -> {
                    val targetId = frame["memberId"]?.jsonPrimitive?.contentOrNull ?: return
                    val removed = p.members.remove(targetId)
                    if (removed != null) {
                        kickTarget = sockets.remove(targetId)
                        detail = removed.displayName
                        outMembers = membersFrameJson(p)
                    }
                }

                else -> return
            }

            if (action !in setOf("setHostOnlyControl", "setMaxMembers", "kick")) {
                outState = stateFrameJson(p, now)
            }
            outActivity = buildJsonObject {
                put("type", "activity")
                put("action", action)
                put("by", sender.displayName)
                put("atMs", now)
                put("detail", detail)
            }.toString()
        }

        errorToSend?.let { client.sendText(it) }
        kickTarget?.let {
            closeWithByeAsync(listOf(it), """{"type":"bye","reason":"kicked"}""")
        }
        if (outQueue != null) broadcast(outQueue)
        if (outState != null) broadcast(outState)
        if (outMembers != null) broadcast(outMembers)
        if (outActivity != null) broadcast(outActivity)
    }

    private fun broadcastHeartbeat() {
        if (!running.get()) return
        val frame = synchronized(partyLock) {
            val p = party ?: return@synchronized null
            if (!p.isPlaying || sockets.isEmpty()) return@synchronized null
            stateFrameJson(p, nowMs())
        } ?: return
        broadcast(frame)
    }

    private fun broadcast(text: String) {
        sockets.values.forEach { it.sendText(text) }
    }

    private fun decodeTrackList(element: JsonElement?): List<PartyTrack>? {
        val arr = element as? JsonArray ?: return null
        return arr.mapNotNull { runCatching { json.decodeFromJsonElement(PartyTrack.serializer(), it) }.getOrNull() }
    }

    private fun stateFrameJson(p: HostedParty, now: Long): String = buildJsonObject {
        put("type", "state")
        put("playback", json.encodeToJsonElement(p.toPlayback(now)))
        put("serverMs", now)
    }.toString()

    private fun queueFrameJson(p: HostedParty): String = buildJsonObject {
        put("type", "queue")
        put("queue", json.encodeToJsonElement(PartyQueue(seq = p.queueSeq, index = p.queueIndex, items = p.queue.toList())))
    }.toString()

    private fun membersFrameJson(p: HostedParty): String = buildJsonObject {
        put("type", "members")
        put("members", json.encodeToJsonElement(p.members.values.sortedBy { it.joinedAtMs }.map { it.toWire() }))
        put("maxMembers", p.maxMembers)
        put("hostOnlyControl", p.hostOnlyControl)
    }.toString()

    private fun errorFrameJson(code: String, message: String): String = buildJsonObject {
        put("type", "error")
        put("error", code)
        put("message", message)
    }.toString()

    private fun writeJson(output: OutputStream, status: Int, jsonBody: String, origin: String? = null) =
        writeHttp(output, status, "application/json; charset=utf-8", jsonBody, origin)

    private fun writeError(output: OutputStream, status: Int, code: String, message: String, origin: String? = null) =
        writeJson(output, status, json.encodeToString(ApiError(code = code, message = message)), origin)

    private fun writeHttp(
        output: OutputStream,
        status: Int,
        contentType: String,
        body: String,
        origin: String? = null,
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            201 -> "Created"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            422 -> "Unprocessable Entity"
            else -> "Error"
        }
        val allowed = allowedOrigin(origin)
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            if (allowed != null) {
                append("Access-Control-Allow-Origin: $allowed\r\n")
                append("Vary: Origin\r\n")
                append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
                append("Access-Control-Allow-Headers: Content-Type, Authorization\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
    }

    /**
     * Only known web origins and loopback dev pages may call the LAN server
     * cross-origin. Native clients send no Origin header and are unaffected.
     * A wildcard here lets any web page on the phone or LAN drive a party.
     */
    private fun allowedOrigin(origin: String?): String? {
        val value = origin?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value in ALLOWED_WEB_ORIGINS) return value
        return runCatching {
            val uri = java.net.URI(value)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()?.removePrefix("[")?.removeSuffix("]")
            if ((scheme == "http" || scheme == "https") &&
                (host == "localhost" || host == "127.0.0.1" || host == "::1")
            ) value else null
        }.getOrNull()
    }

    private fun tokenMatches(stored: String, presented: String?): Boolean {
        if (presented.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            stored.toByteArray(StandardCharsets.UTF_8),
            presented.toByteArray(StandardCharsets.UTF_8),
        )
    }

    private fun readServerWsText(input: BufferedInputStream, client: ClientSocket): String? {
        while (true) {
            val b0 = input.read()
            if (b0 < 0) return null
            val b1 = input.read()
            if (b1 < 0) return null
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            when (length) {
                126L -> {
                    val hi = LanPartyTransport.readByteOrEof(input)
                    val lo = LanPartyTransport.readByteOrEof(input)
                    length = ((hi shl 8) or lo).toLong()
                }
                127L -> {
                    length = 0L
                    repeat(8) { length = (length shl 8) or LanPartyTransport.readByteOrEof(input).toLong() }
                }
            }
            // RFC 6455: clients must mask; control frames are capped at 125 bytes.
            if (!masked) return null
            if (length < 0 || length > MAX_WS_FRAME_BYTES) return null
            if ((opcode == 0x8 || opcode == 0x9 || opcode == 0xA) && length > 125L) return null
            val maskKey = LanPartyTransport.readFully(input, 4)
            val payload = LanPartyTransport.readFully(input, length.toInt())
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
            }
            when (opcode) {
                0x1 -> return String(payload, StandardCharsets.UTF_8)
                0x8 -> return null
                0x9 -> client.sendFrame(0xA, payload)
                else -> continue
            }
        }
    }

    private fun randomCode(): String = buildString(CODE_LENGTH) {
        repeat(CODE_LENGTH) { append(CODE_ALPHABET[rng.nextInt(CODE_ALPHABET.length)]) }
    }

    private fun closeWithByeAsync(targets: List<ClientSocket>, byeJson: String?) {
        if (targets.isEmpty()) return
        if (byeJson == null) {
            targets.forEach { it.close() }
            return
        }
        val exec = pool
        if (exec == null) {
            targets.forEach { it.close() }
            return
        }
        val scheduler = closeDeadlineExec
        targets.forEach { target ->
            if (!closingSockets.add(target)) return@forEach
            val killer = runCatching {
                scheduler?.schedule({
                    closingSockets.remove(target)
                    target.close()
                }, CLOSE_GRACE_MS, TimeUnit.MILLISECONDS)
            }.getOrNull()
            try {
                exec.execute {
                    try {
                        target.sendText(byeJson)
                        target.sendCloseIfOpen()
                    } finally {
                        killer?.cancel(false)
                        closingSockets.remove(target)
                        target.close()
                    }
                }
            } catch (_: RejectedExecutionException) {
                killer?.cancel(false)
                closingSockets.remove(target)
                target.close()
            }
        }
    }

    private fun randomHex(bytes: Int): String =
        ByteArray(bytes).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private class ClientSocket(
        val memberId: String,
        private val socket: Socket,
        private val output: BufferedOutputStream,
    ) {
        private val writeLock = ReentrantLock()
        private val closed = AtomicBoolean(false)

        fun sendText(text: String) = sendFrame(0x1, text.toByteArray(StandardCharsets.UTF_8))

        fun sendFrame(opcode: Int, payload: ByteArray) {
            if (closed.get()) return
            runCatching {
                writeLock.lock()
                try {
                    if (closed.get()) return
                    writeFrameLocked(opcode, payload)
                } finally {
                    writeLock.unlock()
                }
            }
        }

        fun sendCloseIfOpen() {
            if (closed.get() || !writeLock.tryLock()) return
            try {
                if (closed.get()) return
                runCatching { writeFrameLocked(0x8, ByteArray(0)) }
            } finally {
                writeLock.unlock()
            }
        }

        private fun writeFrameLocked(opcode: Int, payload: ByteArray) {
            output.write(0x80 or (opcode and 0x0F))
            val len = payload.size
            when {
                len <= 125 -> output.write(len)
                len <= 65535 -> {
                    output.write(126)
                    output.write((len ushr 8) and 0xFF)
                    output.write(len and 0xFF)
                }
                else -> {
                    output.write(127)
                    val l = len.toLong()
                    for (shift in 56 downTo 0 step 8) output.write(((l ushr shift) and 0xFF).toInt())
                }
            }
            output.write(payload)
            output.flush()
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            // Never wait on writeLock or socket output here: closing the socket
            // is what unblocks a sender stalled on a full TCP send buffer.
            runCatching { socket.close() }
        }
    }

    private data class HostedMember(
        val memberId: String,
        val userId: String,
        val deviceId: String,
        val displayName: String,
        val avatarUrl: String?,
        val token: String,
        val isHost: Boolean,
        val connected: Boolean,
        val joinedAtMs: Long,
        val lastSeenMs: Long,
    ) {
        fun toWire() = PartyMember(
            memberId = memberId,
            userId = userId,
            displayName = displayName,
            avatarUrl = avatarUrl,
            isHost = isHost,
            connected = connected,
            joinedAtMs = joinedAtMs,
            lastSeenMs = lastSeenMs,
        )
    }

    private class HostedParty(
        val code: String,
        val createdAtMs: Long,
        var maxMembers: Int,
        var hostOnlyControl: Boolean = false,
        var autoplayEnabled: Boolean = false,
        var track: PartyTrack? = null,
        val queue: MutableList<PartyTrack> = mutableListOf(),
        var queueIndex: Int = -1,
        var isPlaying: Boolean = false,
        var positionMs: Long = 0L,
        var anchorMs: Long = 0L,
        var seq: Long = 0L,
        var queueSeq: Long = 0L,
        var updatedBy: String? = null,
        var startedBy: String? = null,
        var startedByName: String? = null,
        var updatedAtMs: Long = 0L,
        val members: LinkedHashMap<String, HostedMember> = LinkedHashMap(),
    ) {
        fun positionAt(now: Long): Long {
            if (!isPlaying) return positionMs
            val elapsed = (now - anchorMs).coerceAtLeast(0L)
            val pos = positionMs + elapsed
            val dur = track?.durationMs
            return if (dur != null && dur > 0L) minOf(pos, dur) else pos
        }

        fun touch(by: String?, now: Long) {
            seq++
            updatedBy = by
            updatedAtMs = now
        }

        fun touchQueue(by: String?, now: Long) {
            queueSeq++
            updatedBy = by
            updatedAtMs = now
        }

        fun toPlayback(now: Long) = PartyPlayback(
            seq = seq,
            track = track,
            queueSeq = queueSeq,
            queueLength = queue.size,
            queueIndex = queueIndex,
            isPlaying = isPlaying,
            positionMs = positionMs,
            anchorMs = anchorMs,
            effectivePositionMs = positionAt(now),
            updatedBy = updatedBy,
            startedBy = startedBy,
            startedByName = startedByName,
            autoplayEnabled = autoplayEnabled,
            updatedAtMs = updatedAtMs,
        )

        fun toSnapshot(now: Long) = PartySnapshot(
            code = code,
            createdAtMs = createdAtMs,
            maxMembers = maxMembers,
            hostOnlyControl = hostOnlyControl,
            members = members.values.sortedBy { it.joinedAtMs }.map { it.toWire() },
            playback = toPlayback(now),
            queue = PartyQueue(seq = queueSeq, index = queueIndex, items = queue.toList()),
            serverMs = now,
        )
    }

    companion object {
        const val DEFAULT_PORT = 8934
        const val CODE_LENGTH = 6
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val PLAY_LEAD_MS = 350L
        private const val MAX_QUEUE = 200
        private const val MAX_CLIENT_THREADS = 32
        private const val MAX_REQUEST_BODY_BYTES = 1 shl 20
        private const val MAX_WS_FRAME_BYTES = 8L * 1024L * 1024L
        private const val CLOSE_GRACE_MS = 250L
        private val ALLOWED_WEB_ORIGINS = setOf(
            "https://bitchord.kushagrasingh.in",
            "https://sayan201.github.io",
        )
    }
}
