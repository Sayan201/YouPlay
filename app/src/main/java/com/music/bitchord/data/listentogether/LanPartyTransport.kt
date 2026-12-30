package com.music.bitchord.data.listentogether

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Address classification rules shared between [ListenTogether], [LocalPartyServer],
 * and [LanPartyTransport].
 *
 * Only loopback and RFC1918/link-local addresses may ever use plain HTTP/WS;
 * public remote servers still strictly require HTTPS/WSS.
 */
object LanAddressRules {
    private val LOCAL_DEV_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")

    fun normalizeHost(host: String?): String =
        host?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]")?.substringBefore('%').orEmpty()

    fun isLocalDevHost(host: String?): Boolean = normalizeHost(host) in LOCAL_DEV_HOSTS

    fun isPrivateLanHost(host: String?): Boolean {
        val h = normalizeHost(host)
        if (h.isEmpty()) return false
        if (isLocalDevHost(h)) return true

        val ipv4 = parseIpv4(h)
        if (ipv4 != null) {
            val a = ipv4[0]
            val b = ipv4[1]
            return a == 10 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254)
        }
        // RFC 4193 unique-local IPv6 (fc00::/7) and RFC 4291 link-local (fe80::/10)
        return h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80:")
    }

    fun isPrivateLanUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "ws") return false
        return isPrivateLanHost(uri.host)
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val n = parts[i].toIntOrNull() ?: return null
            if (n !in 0..255) return null
            out[i] = n
        }
        return out
    }
}

/** Minimal HTTP response returned by [LanPartyTransport]. */
internal data class LanHttpResponse(
    val statusCode: Int,
    val body: String,
) {
    val isSuccess: Boolean get() = statusCode in 200..299
}

/**
 * Pure `java.net.Socket` HTTP/1.1 + RFC 6455 WebSocket client used exclusively for
 * private LAN/Hotspot party addresses (`192.168.x.x`, `10.x.x.x`, `172.16-31.x.x`,
 * loopback). Bypasses OkHttp's `NetworkSecurityPolicy` cleartext check on `prod`
 * builds without weakening `android:usesCleartextTraffic="false"` for remote traffic.
 */
internal object LanPartyTransport {
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val rng = SecureRandom()

    fun get(url: String, bearerToken: String? = null, timeoutMs: Int = 5_000): LanHttpResponse =
        request("GET", url, body = null, bearerToken = bearerToken, timeoutMs = timeoutMs)

    fun post(
        url: String,
        jsonBody: String,
        bearerToken: String? = null,
        timeoutMs: Int = 6_000,
    ): LanHttpResponse =
        request("POST", url, body = jsonBody, bearerToken = bearerToken, timeoutMs = timeoutMs)

    private fun request(
        method: String,
        url: String,
        body: String?,
        bearerToken: String?,
        timeoutMs: Int,
    ): LanHttpResponse {
        val uri = URI(url)
        val host = uri.host ?: error("Missing host in $url")
        require(LanAddressRules.isPrivateLanHost(host)) { "Refusing plaintext LAN call to non-local host: $host" }
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath.orEmpty().ifEmpty { "/" })
            uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }
        val bodyBytes = body?.toByteArray(StandardCharsets.UTF_8)

        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            val out = BufferedOutputStream(socket.getOutputStream())
            val req = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: ${hostHeader(host, port)}\r\n")
                append("Connection: close\r\n")
                if (!bearerToken.isNullOrBlank()) {
                    append("Authorization: Bearer $bearerToken\r\n")
                }
                if (bodyBytes != null) {
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("\r\n")
            }
            out.write(req.toByteArray(StandardCharsets.US_ASCII))
            if (bodyBytes != null) out.write(bodyBytes)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readAsciiLine(input) ?: error("Empty response from local party server")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: error("Invalid HTTP status line: $statusLine")
            val headers = readHeaders(input)
            val respBytes = readHttpBody(input, headers)
            return LanHttpResponse(statusCode, String(respBytes, StandardCharsets.UTF_8))
        }
    }

    /** Active RFC 6455 client WebSocket connection for LAN parties. */
    class LanWebSocket(private val socket: Socket, private val input: BufferedInputStream, private val output: BufferedOutputStream) : AutoCloseable {
        private val writeLock = Any()

        fun setReadTimeout(timeoutMs: Int) {
            socket.soTimeout = timeoutMs
        }

        fun sendText(text: String) {
            val payload = text.toByteArray(StandardCharsets.UTF_8)
            sendFrame(opcode = 0x1, payload = payload)
        }

        fun sendPong(payload: ByteArray = ByteArray(0)) {
            sendFrame(opcode = 0xA, payload = payload)
        }

        private fun sendFrame(opcode: Int, payload: ByteArray) {
            val mask = ByteArray(4).also { rng.nextBytes(it) }
            synchronized(writeLock) {
                output.write(0x80 or (opcode and 0x0F))
                val len = payload.size
                when {
                    len <= 125 -> output.write(0x80 or len)
                    len <= 65535 -> {
                        output.write(0x80 or 126)
                        output.write((len ushr 8) and 0xFF)
                        output.write(len and 0xFF)
                    }
                    else -> {
                        output.write(0x80 or 127)
                        val l = len.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            output.write(((l ushr shift) and 0xFF).toInt())
                        }
                    }
                }
                output.write(mask)
                val masked = ByteArray(len)
                for (i in 0 until len) {
                    masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                }
                output.write(masked)
                output.flush()
            }
        }

        /** Reads the next complete text frame, auto-replying to Ping frames. Returns null on clean Close/EOF. */
        fun readText(): String? {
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
                        val hi = readByteOrEof(input)
                        val lo = readByteOrEof(input)
                        length = ((hi shl 8) or lo).toLong()
                    }
                    127L -> {
                        length = 0L
                        repeat(8) { length = (length shl 8) or readByteOrEof(input).toLong() }
                    }
                }
                if (length < 0 || length > 8L * 1024L * 1024L) {
                    error("WebSocket frame too large: $length")
                }
                val maskKey = if (masked) readFully(input, 4) else null
                val payload = readFully(input, length.toInt())
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
                    }
                }
                when (opcode) {
                    0x1 -> return String(payload, StandardCharsets.UTF_8)
                    0x8 -> return null // Close
                    0x9 -> runCatching { sendPong(payload) } // Ping -> Pong
                    else -> continue
                }
            }
        }

        override fun close() {
            runCatching {
                synchronized(writeLock) {
                    output.write(0x88)
                    output.write(0x80)
                    output.write(ByteArray(4))
                    output.flush()
                }
            }
            runCatching { socket.close() }
        }
    }

    fun openWebSocket(wsUrl: String, bearerToken: String, connectTimeoutMs: Int = 6_000): LanWebSocket {
        val uri = URI(wsUrl)
        val host = uri.host ?: error("Missing host in $wsUrl")
        require(LanAddressRules.isPrivateLanHost(host)) { "Refusing plaintext WS to non-local host: $host" }
        val port = if (uri.port > 0) uri.port else 80
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }

        val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
        val wsKey = Base64.getEncoder().encodeToString(keyBytes)
        val expectedAccept = computeWsAccept(wsKey)

        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = 0 // Long-lived party socket; heartbeats keep it alive
            val out = BufferedOutputStream(socket.getOutputStream())
            val req = buildString {
                append("GET $path HTTP/1.1\r\n")
                append("Host: ${hostHeader(host, port)}\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Key: $wsKey\r\n")
                append("Sec-WebSocket-Version: 13\r\n")
                append("Authorization: Bearer $bearerToken\r\n")
                append("\r\n")
            }
            out.write(req.toByteArray(StandardCharsets.US_ASCII))
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readAsciiLine(input) ?: error("Empty WebSocket handshake response")
            if (!statusLine.contains(" 101")) {
                error("WebSocket upgrade rejected: $statusLine")
            }
            val headers = readHeaders(input)
            val accept = headers["sec-websocket-accept"].orEmpty()
            if (accept != expectedAccept) {
                error("Invalid Sec-WebSocket-Accept header")
            }
            return LanWebSocket(socket, input, out)
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    internal fun computeWsAccept(clientKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest((clientKey.trim() + WS_GUID).toByteArray(StandardCharsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    internal fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream(128)
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b < 0) return if (sawAny) buf.toString(StandardCharsets.US_ASCII.name()) else null
            sawAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString(StandardCharsets.US_ASCII.name())
    }

    internal fun readHeaders(input: InputStream): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                map[name] = value
            }
        }
        return map
    }

    internal fun readHttpBody(
        input: InputStream,
        headers: Map<String, String>,
        maxBytes: Int = MAX_HTTP_BODY_BYTES,
    ): ByteArray {
        val contentLen = headers["content-length"]?.toIntOrNull()
        if (contentLen != null) {
            if (contentLen <= 0) return ByteArray(0)
            require(contentLen <= maxBytes) { "HTTP body too large: $contentLen > $maxBytes" }
            return readFully(input, contentLen)
        }
        val transferEncoding = headers["transfer-encoding"]?.lowercase().orEmpty()
        if ("chunked" in transferEncoding) {
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val sizeLine = readAsciiLine(input)?.trim()?.substringBefore(';') ?: break
                val size = sizeLine.toIntOrNull(16) ?: break
                if (size == 0) {
                    readAsciiLine(input) // trailing CRLF
                    break
                }
                require(size >= 0 && size <= maxBytes - total) { "HTTP body too large" }
                out.write(readFully(input, size))
                total += size
                readAsciiLine(input) // CRLF after chunk
            }
            return out.toByteArray()
        }
        // No framing: read with a hard cap instead of unbounded readBytes().
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            require(out.size() + n <= maxBytes) { "HTTP body too large" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private const val MAX_HTTP_BODY_BYTES = 4 * 1024 * 1024

    internal fun readByteOrEof(input: InputStream): Int {
        val b = input.read()
        if (b < 0) throw EOFException("Unexpected EOF")
        return b
    }

    internal fun readFully(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(out, offset, count - offset)
            if (n < 0) throw EOFException("Unexpected EOF after $offset/$count bytes")
            offset += n
        }
        return out
    }

    private fun hostHeader(host: String, port: Int): String =
        if (host.contains(':') && !host.startsWith("[")) "[$host]:$port" else "$host:$port"
}

/** Finds the best active private LAN / Hotspot IPv4 address on this device. */
internal fun findLocalLanIpv4(): String? {
    val candidates = mutableListOf<Pair<Int, String>>()
    runCatching {
        val interfaces = java.net.NetworkInterface.getNetworkInterfaces() ?: return null
        while (interfaces.hasMoreElements()) {
            val nif = interfaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            val name = nif.name.orEmpty().lowercase()
            val priority = when {
                name.startsWith("wlan") || name.startsWith("ap") -> 0
                name.startsWith("swlan") || name.startsWith("eth") -> 1
                else -> 2
            }
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr: InetAddress = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val ip = addr.hostAddress ?: continue
                    if (LanAddressRules.isPrivateLanHost(ip)) {
                        candidates += priority to ip
                    }
                }
            }
        }
    }
    return candidates.minByOrNull { it.first }?.second
}
