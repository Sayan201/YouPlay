package com.music.bitchord.data.listentogether

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.Socket
import java.nio.charset.StandardCharsets

class LocalPartyTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    @Test
    fun `LanAddressRules accepts loopback RFC1918 and link-local while rejecting public hosts`() {
        assertTrue(LanAddressRules.isPrivateLanHost("localhost"))
        assertTrue(LanAddressRules.isPrivateLanHost("127.0.0.1"))
        assertTrue(LanAddressRules.isPrivateLanHost("192.168.43.1"))
        assertTrue(LanAddressRules.isPrivateLanHost("10.0.0.42"))
        assertTrue(LanAddressRules.isPrivateLanHost("172.16.5.9"))
        assertTrue(LanAddressRules.isPrivateLanHost("172.31.255.1"))
        assertTrue(LanAddressRules.isPrivateLanHost("169.254.1.2"))
        assertTrue(LanAddressRules.isPrivateLanHost("fe80::1"))

        assertFalse(LanAddressRules.isPrivateLanHost("172.32.0.1"))
        assertFalse(LanAddressRules.isPrivateLanHost("8.8.8.8"))
        assertFalse(LanAddressRules.isPrivateLanHost("example.com"))
        assertFalse(LanAddressRules.isPrivateLanUrl("https://192.168.1.5:8934"))
        assertTrue(LanAddressRules.isPrivateLanUrl("http://192.168.1.5:8934"))
        assertTrue(LanAddressRules.isPrivateLanUrl("ws://192.168.43.1:8934/ws/parties/ABC234"))
        assertFalse(LanAddressRules.isPrivateLanUrl("http://example.com:8934"))
    }

    @Test(timeout = 15_000)
    fun `LocalPartyServer and LanPartyTransport support guest create preview join ws sync and leave`() {
        var fakeClock = 1_000_000L
        val server = LocalPartyServer(nowMs = { fakeClock })
        val port = server.start(preferredPort = 0)
        val base = "http://127.0.0.1:$port"
        val wsBase = "ws://127.0.0.1:$port"

        try {
            val health = LanPartyTransport.get("$base/healthz")
            assertEquals(200, health.statusCode)
            assertTrue(health.body.contains("\"ok\":true"))

            val hostReq = JoinRequest(userId = "guest-host", deviceId = "dev-1", displayName = "Host Phone", maxMembers = 4)
            val createdResp = LanPartyTransport.post("$base/api/parties", json.encodeToString(hostReq))
            assertEquals(201, createdResp.statusCode)
            val hostMember = json.decodeFromString(PartyMembership.serializer(), createdResp.body)
            assertTrue(hostMember.you.isHost)

            val previewResp = LanPartyTransport.get("$base/api/parties/${hostMember.code}/preview")
            assertEquals(200, previewResp.statusCode)
            val preview = json.decodeFromString(PartyPreview.serializer(), previewResp.body)
            assertEquals("Host Phone", preview.hostName)
            assertEquals(1, preview.memberCount)

            val guestReq = JoinRequest(userId = "guest-2", deviceId = "dev-2", displayName = "Guest Phone")
            val joinResp = LanPartyTransport.post("$base/api/parties/${hostMember.code}/join", json.encodeToString(guestReq))
            assertEquals(200, joinResp.statusCode)
            val guestMember = json.decodeFromString(PartyMembership.serializer(), joinResp.body)
            assertFalse(guestMember.you.isHost)

            LanPartyTransport.openWebSocket("$wsBase/ws/parties/${hostMember.code}", hostMember.token).use { hostWs ->
                LanPartyTransport.openWebSocket("$wsBase/ws/parties/${hostMember.code}", guestMember.token).use { guestWs ->
                    hostWs.setReadTimeout(4_000)
                    guestWs.setReadTimeout(4_000)
                    val hostWelcome = json.parseToJsonElement(hostWs.readText()!!).jsonObject
                    assertEquals("welcome", hostWelcome["type"]?.jsonPrimitive?.content)

                    val guestWelcome = json.parseToJsonElement(guestWs.readText()!!).jsonObject
                    assertEquals("welcome", guestWelcome["type"]?.jsonPrimitive?.content)

                    // Verify ping/pong clock handshake
                    hostWs.sendText("""{"type":"ping","clientMs":42}""")
                    var sawPong = false
                    repeat(5) {
                        if (sawPong) return@repeat
                        val msg = json.parseToJsonElement(hostWs.readText()!!).jsonObject
                        if (msg["type"]?.jsonPrimitive?.content == "pong") {
                            assertEquals("42", msg["clientMs"]?.jsonPrimitive?.content)
                            sawPong = true
                        }
                    }
                    assertTrue(sawPong)

                    // Verify host setTrack reaches guest over WebSocket
                    fakeClock += 500L
                    hostWs.sendText(
                        buildJsonObject {
                            put("type", "control")
                            put("action", "setTrack")
                            put("positionMs", 15_000L)
                            put("isPlaying", true)
                            put("track", json.encodeToJsonElement(PartyTrack.serializer(), PartyTrack(videoId = "abc123", title = "Test Song", artist = "Tester")))
                        }.toString(),
                    )
                    var guestSawTrack = false
                    repeat(6) {
                        if (guestSawTrack) return@repeat
                        val msg = json.parseToJsonElement(guestWs.readText()!!).jsonObject
                        if (msg["type"]?.jsonPrimitive?.content == "state") {
                            val playback = json.decodeFromJsonElement(PartyPlayback.serializer(), msg["playback"]!!)
                            if (playback.track?.videoId == "abc123" && playback.isPlaying) {
                                assertEquals(15_000L, playback.positionMs)
                                guestSawTrack = true
                            }
                        }
                    }
                    assertTrue(guestSawTrack)

                    // Verify hostOnlyControl blocks guest control: wait for the server to broadcast
                    // hostOnlyControl=true before the guest sends pause so threads cannot race.
                    hostWs.sendText("""{"type":"control","action":"setHostOnlyControl","enabled":true}""")
                    var guestSawHostOnly = false
                    repeat(8) {
                        if (guestSawHostOnly) return@repeat
                        val msg = json.parseToJsonElement(guestWs.readText()!!).jsonObject
                        if (msg["type"]?.jsonPrimitive?.content == "members" &&
                            msg["hostOnlyControl"]?.jsonPrimitive?.content == "true"
                        ) {
                            guestSawHostOnly = true
                        }
                    }
                    assertTrue(guestSawHostOnly)

                    guestWs.sendText("""{"type":"control","action":"pause"}""")
                    var guestSawLockError = false
                    repeat(8) {
                        if (guestSawLockError) return@repeat
                        val msg = json.parseToJsonElement(guestWs.readText()!!).jsonObject
                        if (msg["type"]?.jsonPrimitive?.content == "error") {
                            assertEquals("controls_locked", msg["error"]?.jsonPrimitive?.content)
                            guestSawLockError = true
                        }
                    }
                    assertTrue(guestSawLockError)
                }
            }

            val leaveResp = LanPartyTransport.post("$base/api/parties/${hostMember.code}/leave", "{}", bearerToken = guestMember.token)
            assertEquals(200, leaveResp.statusCode)
            val afterLeave = json.decodeFromString(
                PartyPreview.serializer(),
                LanPartyTransport.get("$base/api/parties/${hostMember.code}/preview").body,
            )
            assertEquals(1, afterLeave.memberCount)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `readHttpBody rejects chunked size overflow without allocating`() {
        val payload = "1\r\nx\r\n7fffffff\r\n".toByteArray(StandardCharsets.US_ASCII)
        val headers = mapOf("transfer-encoding" to "chunked")
        assertThrows(IllegalArgumentException::class.java) {
            LanPartyTransport.readHttpBody(ByteArrayInputStream(payload), headers, maxBytes = 1 shl 20)
        }
    }

    @Test(timeout = 10_000)
    fun `LocalPartyServer rejects disallowed Origin before routing`() {
        val server = LocalPartyServer(nowMs = { 1_000_000L })
        val port = server.start(preferredPort = 0)
        try {
            val hostReq = JoinRequest(userId = "host", deviceId = "dev-1", displayName = "Host")
            val created = LanPartyTransport.post("http://127.0.0.1:$port/api/parties", json.encodeToString(hostReq))
            assertEquals(201, created.statusCode)
            val originalCode = json.decodeFromString(PartyMembership.serializer(), created.body).code

            val evilBody = json.encodeToString(JoinRequest(userId = "evil", deviceId = "dev-x", displayName = "Evil"))
            val rawPost = buildString {
                append("POST /api/parties HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Origin: https://evil.example\r\n")
                append("Content-Type: text/plain\r\n")
                append("Content-Length: ${evilBody.toByteArray(StandardCharsets.UTF_8).size}\r\n")
                append("Connection: close\r\n\r\n")
                append(evilBody)
            }
            val response = Socket("127.0.0.1", port).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().write(rawPost.toByteArray(StandardCharsets.UTF_8))
                s.getOutputStream().flush()
                String(s.getInputStream().readBytes(), StandardCharsets.US_ASCII)
            }
            assertTrue(response.startsWith("HTTP/1.1 403 "))
            assertEquals(originalCode, server.activePartyCode)
        } finally {
            server.stop()
        }
    }

    @Test(timeout = 10_000)
    fun `LocalPartyServer accepts IPv6 loopback Origin`() {
        val server = LocalPartyServer(nowMs = { 1_000_000L })
        val port = server.start(preferredPort = 0)
        try {
            val rawOptions = buildString {
                append("OPTIONS /healthz HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Origin: http://[::1]:3000\r\n")
                append("Connection: close\r\n\r\n")
            }
            val response = Socket("127.0.0.1", port).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().write(rawOptions.toByteArray(StandardCharsets.UTF_8))
                s.getOutputStream().flush()
                String(s.getInputStream().readBytes(), StandardCharsets.US_ASCII)
            }
            assertTrue(response.startsWith("HTTP/1.1 204 "))
            assertTrue(response.contains("Access-Control-Allow-Origin: http://[::1]:3000"))
        } finally {
            server.stop()
        }
    }
}
