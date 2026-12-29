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
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
        val executor = Executors.newCachedThreadPool()
        pool = executor
        running.set(true)

        acceptThread = Thread({
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { executor.execute { handleClient(client) } }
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
        return port
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        heartbeatExec?.shutdownNow()
        heartbeatExec = null
        sockets.values.forEach { it.close() }
        sockets.clear()
        synchronized(partyLock) {
            party = null
            activePartyCode = null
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

            if (method == "OPTIONS") {
                writeHttp(output, 204, "text/plain", "")
                return
            }

            if (method == "GET" && rawTarget.startsWith("/ws/parties/")) {
                val code = rawTarget.removePrefix("/ws/parties/").trim('/').uppercase()
                handleWebSocket(socket, input, output, headers, code)
                return
            }

            when {
                method == "GET" && rawTarget == "/healthz" ->
                    writeJson(output, 200, """{"ok":true}""")

                method == "GET" && rawTarget == "/api/time" ->
                    writeJson(output, 200, """{"serverMs":${nowMs()}}""")

                method == "POST" && rawTarget == "/api/parties" -> {
                    val body = String(LanPartyTransport.readHttpBody(input, headers), StandardCharsets.UTF_8)
                    handleCreate(output, body)
                }

                method == "GET" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/preview") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/preview").trim('/').uppercase()
                    handlePreview(output, code)
                }

                method == "POST" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/join") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/join").trim('/').uppercase()
                    val body = String(LanPartyTransport.readHttpBody(input, headers), StandardCharsets.UTF_8)
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleJoin(output, code, body, bearer)
                }

                method == "POST" && rawTarget.startsWith("/api/parties/") && rawTarget.endsWith("/leave") -> {
                    val code = rawTarget.removePrefix("/api/parties/").removeSuffix("/leave").trim('/').uppercase()
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleLeave(output, code, bearer)
                }

                method == "GET" && rawTarget.startsWith("/api/parties/") -> {
                    val code = rawTarget.removePrefix("/api/parties/").trim('/').uppercase()
                    val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                    handleGetParty(output, code, bearer)
                }

                else -> writeError(output, 404, "not_found", "Not found.")
            }
        } catch (_: Throwable) {
            // Client dropped or malformed request; ignore cleanly.
        } finally {
            if (!socket.isClosed) {
                runCatching { socket.close() }
            }
        }
    }

    private fun handleCreate(output: BufferedOutputStream, body: String) {
        val req = runCatching { json.decodeFromString(JoinRequest.serializer(), body) }.getOrNull()
            ?: return writeError(output, 400, "invalid_json", "Invalid JSON body.")
        val displayName = req.displayName.trim().take(80)
        if (req.userId.isBlank() || req.deviceId.isBlank() || displayName.isBlank()) {
            return writeError(output, 422, "validation_error", "Missing identity fields.")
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
        synchronized(partyLock) {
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
        }
        val membership = PartyMembership(code = code, token = token, you = youWire, party = snapshot, serverMs = now)
        writeJson(output, 201, json.encodeToString(membership))
    }

    private fun handlePreview(output: BufferedOutputStream, code: String) {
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
        } ?: return writeError(output, 404, "no_such_party", "No party with that code.")
        writeJson(output, 200, json.encodeToString(preview))
    }

    private fun handleJoin(output: BufferedOutputStream, code: String, body: String, bearer: String?) {
        val req = runCatching { json.decodeFromString(JoinRequest.serializer(), body) }.getOrNull()
            ?: return writeError(output, 400, "invalid_json", "Invalid JSON body.")
        val displayName = req.displayName.trim().take(80)
        if (req.userId.isBlank() || req.deviceId.isBlank() || displayName.isBlank()) {
            return writeError(output, 422, "validation_error", "Missing identity fields.")
        }
        val now = nowMs()
        val membership: PartyMembership
        val membersFrame: String?
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code }
                ?: return writeError(output, 404, "no_such_party", "No party with that code.")
            val existing = p.members.values.firstOrNull {
                (!bearer.isNullOrBlank() && it.token == bearer) ||
                    (it.deviceId == req.deviceId.trim())
            }
            val member = if (existing != null) {
                existing.copy(
                    displayName = displayName,
                    avatarUrl = req.avatarUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    lastSeenMs = now,
                ).also { p.members[it.memberId] = it }
            } else {
                if (p.members.size >= p.maxMembers) {
                    return writeError(output, 409, "party_full", "This party is full.")
                }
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
        writeJson(output, 200, json.encodeToString(membership))
        if (membersFrame != null) broadcast(membersFrame)
    }

    private fun handleGetParty(output: BufferedOutputStream, code: String, bearer: String?) {
        val snapshot = synchronized(partyLock) {
            val p = party?.takeIf { it.code == code } ?: return@synchronized null
            if (bearer.isNullOrBlank() || p.members.values.none { it.token == bearer }) return@synchronized PartySnapshot(code = "__UNAUTH__")
            p.toSnapshot(nowMs())
        } ?: return writeError(output, 404, "no_such_party", "No party with that code.")
        if (snapshot.code == "__UNAUTH__") return writeError(output, 401, "unauthorized", "Bad token.")
        writeJson(output, 200, json.encodeToString(snapshot))
    }

    private fun handleLeave(output: BufferedOutputStream, code: String, bearer: String?) {
        val membersFrame: String?
        val kickSocket: ClientSocket?
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code }
                ?: return writeJson(output, 200, """{"ok":true}""")
            val member = p.members.values.firstOrNull { !bearer.isNullOrBlank() && it.token == bearer }
                ?: return writeJson(output, 200, """{"ok":true}""")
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
        writeJson(output, 200, """{"ok":true}""")
        if (membersFrame != null) broadcast(membersFrame)
    }

    private fun handleWebSocket(
        socket: Socket,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        headers: Map<String, String>,
        code: String,
    ) {
        val wsKey = headers["sec-websocket-key"] ?: return writeError(output, 400, "bad_ws", "Missing Sec-WebSocket-Key")
        val bearer = headers["authorization"]?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
        val now = nowMs()
        val authed: HostedMember
        val welcomeJson: String
        val membersJson: String
        synchronized(partyLock) {
            val p = party?.takeIf { it.code == code } ?: return writeError(output, 404, "no_such_party", "No party with that code.")
            val found = p.members.values.firstOrNull { !bearer.isNullOrBlank() && it.token == bearer }
                ?: return writeError(output, 401, "bad_token", "Bad token.")
            authed = found.copy(connected = true, lastSeenMs = now)
            p.members[authed.memberId] = authed
            welcomeJson = buildJsonObject {
                put("type", "welcome")
                put("you", json.encodeToJsonElement(authed.toWire()))
                put("party", json.encodeToJsonElement(p.toSnapshot(now)))
                put("serverMs", now)
            }.toString()
            membersJson = membersFrameJson(p)
        }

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

        val client = ClientSocket(socket, output)
        sockets.put(authed.memberId, client)?.close()
        client.sendText(welcomeJson)
        broadcast(membersJson)

        try {
            while (running.get()) {
                val text = readServerWsText(input, client) ?: break
                handleWsFrame(authed.memberId, client, text)
            }
        } finally {
            if (sockets.remove(authed.memberId, client)) {
                val afterMembers = synchronized(partyLock) {
                    val p = party ?: return@synchronized null
                    p.members[authed.memberId]?.let {
                        p.members[authed.memberId] = it.copy(connected = false, lastSeenMs = nowMs())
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

        synchronized(partyLock) {
            val p = party ?: return
            val sender = p.members[memberId] ?: return
            val hostOnlyAction = action == "kick" || action == "setMaxMembers" || action == "setHostOnlyControl"
            if (hostOnlyAction && !sender.isHost) {
                client.sendText(errorFrameJson("forbidden", "Only the host can do that."))
                return
            }
            if (p.hostOnlyControl && !sender.isHost) {
                client.sendText(errorFrameJson("controls_locked", "Only the host can control playback."))
                return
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

        kickTarget?.let {
            runCatching { it.sendText("""{"type":"bye","reason":"kicked"}""") }
            it.close()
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

    private fun writeJson(output: OutputStream, status: Int, jsonBody: String) =
        writeHttp(output, status, "application/json; charset=utf-8", jsonBody)

    private fun writeError(output: OutputStream, status: Int, code: String, message: String) =
        writeJson(output, status, json.encodeToString(ApiError(code = code, message = message)))

    private fun writeHttp(output: OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            201 -> "Created"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            409 -> "Conflict"
            422 -> "Unprocessable Entity"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) output.write(bytes)
        output.flush()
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
            if (length < 0 || length > 8L * 1024L * 1024L) return null
            val maskKey = if (masked) LanPartyTransport.readFully(input, 4) else null
            val payload = LanPartyTransport.readFully(input, length.toInt())
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
                }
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

    private fun randomHex(bytes: Int): String =
        ByteArray(bytes).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private class ClientSocket(private val socket: Socket, private val output: BufferedOutputStream) {
        private val lock = Any()
        fun sendText(text: String) = sendFrame(0x1, text.toByteArray(StandardCharsets.UTF_8))
        fun sendFrame(opcode: Int, payload: ByteArray) {
            runCatching {
                synchronized(lock) {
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
            }
        }

        fun close() {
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
    }
}
