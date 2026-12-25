package com.music.bitchord.data.applemusic

import java.io.ByteArrayOutputStream
import java.util.ArrayDeque

/**
 * ISO-BMFF / fragmented-MP4 parser, init transformer, fragment rebuilder and
 * streaming sample feeder for Apple Music FairPlay-encrypted HLS media.
 *
 * Ported from the reference AppleMusicDecrypt v3 `mp4.py` contract: the output
 * init keeps decoder params but retypes `enca`/`encv` to the real sample entry
 * and strips `sinf` and encryption grouping boxes; each `moof` has encryption
 * boxes removed and `trun.data_offset` corrected so the decrypted `mdat`
 * payload lines up again. Only boxes that actually change are rebuilt;
 * everything else is emitted byte-exact.
 */
internal class Mp4ParseException(message: String) : Exception(message)

internal data class SubSamplePattern(val clearBytes: Int, val protectedBytes: Long)

internal data class SampleSpec(
    val descIndex: Int,
    val offset: Long,
    val length: Long,
    val iv: ByteArray?,
    val subSamplePatterns: List<SubSamplePattern>,
    val duration: Long?,
    val cts: Long?,
    val trackId: Long = 1L,
)

internal data class TrackInfo(
    val trackId: Long,
    val codec: String,
    val decoderParams: ByteArray?,
    val ivSize: Int = 0,
    val cryptByteBlock: Int = 0,
    val skipByteBlock: Int = 0,
    val defaultKid: ByteArray? = null,
    val constantIv: ByteArray? = null,
    val schemeType: String? = null,
    val protected: Boolean = false,
)

internal data class InitInfo(
    val ftyp: ByteArray,
    val moov: ByteArray,
    val tracks: Map<Long, TrackInfo>,
    val outputInit: ByteArray,
    val creationTime: Long?,
    val modificationTime: Long?,
    val nextOffset: Long,
)

private const val PIFF_SENC_UUID_HEX = "a2394f525a9b4f14a2446c427c648df4"

private val TRANSFORM_CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "stsd")
private val FRAGMENT_CONTAINERS = setOf("moof", "traf")
private val VIDEO_ENTRY_TYPES = setOf("encv", "avc1", "hvc1", "hev1", "vp09")
private val VIDEO_CONFIG_TYPES = mapOf("avcC" to "avc1", "hvcC" to "hvc1", "vpcC" to "vp09")
private val CODE_TO_ENTRY = mapOf(
    "alac" to "alac",
    "aac" to "mp4a",
    "ec3" to "ec-3",
    "ac3" to "ac-3",
    "avc1" to "avc1",
    "hvc1" to "hvc1",
    "hev1" to "hev1",
    "vp09" to "vp09",
)
private val CODEC_ENTRY_TYPES = mapOf(
    "alac" to "alac",
    "mp4a" to "aac",
    "ec-3" to "ec3",
    "ac-3" to "ac3",
    "avc1" to "avc1",
    "hvc1" to "hvc1",
    "hev1" to "hev1",
    "vp09" to "vp09",
)

private fun u16(d: ByteArray, o: Int): Int =
    ((d[o].toInt() and 0xFF) shl 8) or (d[o + 1].toInt() and 0xFF)

private fun u32(d: ByteArray, o: Int): Long =
    ((d[o].toLong() and 0xFF) shl 24) or
        ((d[o + 1].toLong() and 0xFF) shl 16) or
        ((d[o + 2].toLong() and 0xFF) shl 8) or
        (d[o + 3].toLong() and 0xFF)

private fun s32(d: ByteArray, o: Int): Int = u32(d, o).toInt()

private fun u64(d: ByteArray, o: Int): Long =
    ((u32(d, o) and 0xFFFFFFFFL) shl 32) or (u32(d, o + 4) and 0xFFFFFFFFL)

private fun putU32(d: ByteArray, o: Int, v: Long) {
    d[o] = ((v ushr 24) and 0xFF).toByte()
    d[o + 1] = ((v ushr 16) and 0xFF).toByte()
    d[o + 2] = ((v ushr 8) and 0xFF).toByte()
    d[o + 3] = (v and 0xFF).toByte()
}

private fun putI32(d: ByteArray, o: Int, v: Int) = putU32(d, o, v.toLong() and 0xFFFFFFFFL)

private fun putU64(d: ByteArray, o: Int, v: Long) {
    putU32(d, o, v ushr 32)
    putU32(d, o + 4, v)
}

private fun ascii(d: ByteArray, o: Int, len: Int = 4): String =
    String(d, o, len, Charsets.ISO_8859_1)

private fun hex(bytes: ByteArray): String =
    bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

private fun slice(d: ByteArray, from: Int, to: Int): ByteArray = d.copyOfRange(from, to)

private data class BoxHeader(
    val type: String,
    val size: Long,
    val headerSize: Int,
    val usertype: ByteArray? = null,
)

private data class BoxInfo(
    val type: String,
    val start: Int,
    val size: Int,
    val headerSize: Int,
    val usertype: ByteArray? = null,
) {
    val payloadStart: Int get() = start + headerSize
    val payloadEnd: Int get() = start + size
    val end: Int get() = start + size
}

private fun boxHeader(data: ByteArray, offset: Int, end: Int = data.size): BoxHeader {
    if (offset + 8 > data.size) {
        throw Mp4ParseException(
            "truncated box header at offset $offset (need 8 bytes, have ${data.size - offset})",
        )
    }
    val size32 = u32(data, offset)
    val type = ascii(data, offset + 4)
    var headerSize = 8
    var usertype: ByteArray? = null
    val size: Long
    when (size32) {
        1L -> {
            if (offset + 16 > data.size) {
                throw Mp4ParseException("truncated 64-bit box header at offset $offset")
            }
            size = u64(data, offset + 8)
            headerSize = 16
        }
        0L -> size = (end - offset).toLong()
        else -> size = size32
    }
    if (type == "uuid") {
        if (offset + headerSize + 16 > data.size) {
            throw Mp4ParseException("truncated uuid box header at offset $offset")
        }
        usertype = slice(data, offset + headerSize, offset + headerSize + 16)
        headerSize += 16
    }
    if (size < headerSize) {
        throw Mp4ParseException("box '$type' at offset $offset has size $size < header $headerSize")
    }
    return BoxHeader(type, size, headerSize, usertype)
}

private fun iterChildren(data: ByteArray, start: Int, end: Int): Sequence<BoxInfo> = sequence {
    var pos = start
    while (pos < end) {
        val h = boxHeader(data, pos, end)
        if (h.size > Int.MAX_VALUE) throw Mp4ParseException("box '${h.type}' too large")
        val size = h.size.toInt()
        if (pos.toLong() + h.size > end.toLong()) {
            throw Mp4ParseException("child box '${h.type}' at offset $pos overruns parent end $end")
        }
        yield(BoxInfo(h.type, pos, size, h.headerSize, h.usertype))
        pos += size
    }
}

private fun makeBox(
    type: String,
    prefix: ByteArray,
    payload: ByteArray,
    usertype: ByteArray? = null,
): ByteArray {
    val body = ByteArray(prefix.size + payload.size)
    System.arraycopy(prefix, 0, body, 0, prefix.size)
    System.arraycopy(payload, 0, body, prefix.size, payload.size)
    val hdrExtra = if (usertype != null) 16 else 0
    val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
    val total = body.size.toLong() + 8L + hdrExtra
    val out = ByteArrayOutputStream(total.toInt())
    if (total < 0xFFFFFFFFL) {
        val hdr = ByteArray(8)
        putU32(hdr, 0, total)
        System.arraycopy(typeBytes, 0, hdr, 4, 4)
        out.write(hdr)
    } else {
        val hdr = ByteArray(16)
        putU32(hdr, 0, 1L)
        System.arraycopy(typeBytes, 0, hdr, 4, 4)
        putU64(hdr, 8, total + 8L)
        out.write(hdr)
    }
    if (usertype != null) out.write(usertype)
    out.write(body)
    return out.toByteArray()
}

private class Node(
    val type: String,
    var raw: ByteArray? = null,
    var children: MutableList<Node>? = null,
    var prefix: ByteArray = ByteArray(0),
    val usertype: ByteArray? = null,
    var parent: Node? = null,
) {
    var dirty: Boolean = false

    fun markDirty() {
        var n: Node? = this
        while (n != null && !n.dirty) {
            n.dirty = true
            n = n.parent
        }
    }
}

private fun encodeNode(node: Node): ByteArray {
    val raw = node.raw
    if (raw != null && !node.dirty) return raw
    val children = node.children
    val payload: ByteArray = if (children != null) {
        val out = ByteArrayOutputStream()
        for (c in children) out.write(encodeNode(c))
        out.toByteArray()
    } else {
        ByteArray(0)
    }
    return makeBox(node.type, node.prefix, payload, node.usertype)
}

private fun rawNode(raw: ByteArray): Node {
    val h = boxHeader(raw, 0, raw.size)
    return Node(h.type, raw = raw, usertype = h.usertype)
}

private fun groupingIsEncryption(raw: ByteArray): Boolean {
    return try {
        val h = boxHeader(raw, 0, raw.size)
        if (h.type != "sbgp" && h.type != "sgpd") return false
        if (h.headerSize + 8 > raw.size) return false
        val g = ascii(raw, h.headerSize + 4)
        g == "seig" || g == "seam"
    } catch (_: Mp4ParseException) {
        false
    }
}

private data class TencInfo(
    val version: Int,
    val isProtected: Int,
    val ivSize: Int,
    val cryptByteBlock: Int,
    val skipByteBlock: Int,
    val defaultKid: ByteArray,
    val constantIv: ByteArray?,
)

private data class SampleEntryParse(
    val codec: String,
    val decoderParams: ByteArray?,
    val frma: ByteArray?,
    val schemeType: ByteArray?,
    val tencIvSize: Int,
    val tencCryptByteBlock: Int,
    val tencSkipByteBlock: Int,
    val tencDefaultKid: ByteArray?,
    val tencConstantIv: ByteArray?,
    val protected: Boolean,
    val newType: String?,
    val keptChildren: List<ByteArray>,
    val entryHeaderSize: Int,
    val entryHeaderLen: Int,
)

private fun findChildBox(raw: ByteArray, want: String): ByteArray? {
    val top = try {
        boxHeader(raw, 0, raw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    for (start in intArrayOf(top.headerSize, top.headerSize + 28)) {
        var pos = start
        while (pos + 8 <= raw.size) {
            val ch = try {
                boxHeader(raw, pos, raw.size)
            } catch (_: Mp4ParseException) {
                break
            }
            if (ch.size > Int.MAX_VALUE) break
            val csz = ch.size.toInt()
            if (pos.toLong() + ch.size > raw.size.toLong()) break
            if (ch.type == want) return slice(raw, pos, pos + csz)
            pos += csz
        }
    }
    return null
}

private fun parseTencRaw(raw: ByteArray): TencInfo? {
    val h = try {
        boxHeader(raw, 0, raw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    if (h.headerSize + 24 > raw.size) return null
    val vaf = u32(raw, h.headerSize)
    val version = (vaf ushr 24).toInt()
    var p = h.headerSize + 4
    p += 1 // reserved
    var crypt = 0
    var skip = 0
    if (version > 0) {
        val cs = raw[p].toInt() and 0xFF
        crypt = cs ushr 4
        skip = cs and 0x0F
    }
    p += 1
    val isProtected = raw[p].toInt() and 0xFF
    p += 1
    val ivSize = raw[p].toInt() and 0xFF
    p += 1
    if (p + 16 > raw.size) return null
    val kid = slice(raw, p, p + 16)
    p += 16
    var constantIv: ByteArray? = null
    if (version > 0 && p < raw.size) {
        val csize = raw[p].toInt() and 0xFF
        p += 1
        if (csize > 0 && p + csize <= raw.size) {
            constantIv = slice(raw, p, p + csize)
        }
    }
    return TencInfo(version, isProtected, ivSize, crypt, skip, kid, constantIv)
}

private fun parseSchiRaw(raw: ByteArray): TencInfo? {
    val h = try {
        boxHeader(raw, 0, raw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    var pos = h.headerSize
    while (pos + 8 <= raw.size) {
        val ch = try {
            boxHeader(raw, pos, raw.size)
        } catch (_: Mp4ParseException) {
            break
        }
        if (ch.size > Int.MAX_VALUE) break
        val csz = ch.size.toInt()
        if (pos.toLong() + ch.size > raw.size.toLong()) break
        if (ch.type == "tenc") return parseTencRaw(slice(raw, pos, pos + csz))
        pos += csz
    }
    return null
}

private data class SinfParse(
    val frma: ByteArray?,
    val schemeType: ByteArray?,
    val tenc: TencInfo?,
)

private fun parseSinfRaw(raw: ByteArray): SinfParse {
    var frma: ByteArray? = null
    var schemeType: ByteArray? = null
    var tenc: TencInfo? = null
    val h = try {
        boxHeader(raw, 0, raw.size)
    } catch (_: Mp4ParseException) {
        return SinfParse(null, null, null)
    }
    var pos = h.headerSize
    while (pos + 8 <= raw.size) {
        val ch = try {
            boxHeader(raw, pos, raw.size)
        } catch (_: Mp4ParseException) {
            break
        }
        if (ch.size > Int.MAX_VALUE) break
        val csz = ch.size.toInt()
        if (pos.toLong() + ch.size > raw.size.toLong()) break
        val hdr = ch.headerSize
        when (ch.type) {
            "frma" -> if (hdr + 4 <= csz) frma = slice(raw, pos + hdr, pos + hdr + 4)
            "schm" -> if (hdr + 8 <= csz) schemeType = slice(raw, pos + hdr + 4, pos + hdr + 8)
            "schi" -> tenc = parseSchiRaw(slice(raw, pos, pos + csz))
        }
        pos += csz
    }
    return SinfParse(frma, schemeType, tenc)
}

private fun parseSampleEntryRaw(raw: ByteArray): SampleEntryParse? {
    val h = try {
        boxHeader(raw, 0, raw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    if (h.size > raw.size) return null
    val btype = h.type
    val isVideo = btype in VIDEO_ENTRY_TYPES
    val headerLen = if (isVideo) 78 else 28
    val children = mutableListOf<Pair<String, ByteArray>>()
    var pos = h.headerSize + headerLen
    while (pos + 8 <= raw.size) {
        val ch = try {
            boxHeader(raw, pos, raw.size)
        } catch (_: Mp4ParseException) {
            break
        }
        if (ch.size > Int.MAX_VALUE) break
        val csz = ch.size.toInt()
        if (pos.toLong() + ch.size > raw.size.toLong()) break
        children.add(ch.type to slice(raw, pos, pos + csz))
        pos += csz
    }

    var frma: ByteArray? = null
    var schemeType: ByteArray? = null
    var tenc: TencInfo? = null
    var hasSinf = false
    var codecChild: String? = null
    var configRaw: ByteArray? = null
    var nested: Pair<String, ByteArray>? = null

    for ((cb, cr) in children) {
        when {
            cb == "sinf" -> {
                hasSinf = true
                val s = parseSinfRaw(cr)
                frma = s.frma
                schemeType = s.schemeType
                tenc = s.tenc
            }
            cb == "alac" -> {
                codecChild = "alac"
                configRaw = cr
            }
            cb == "esds" -> {
                codecChild = "aac"
                configRaw = cr
            }
            cb == "dac3" -> {
                codecChild = "dac3"
                configRaw = cr
            }
            cb in VIDEO_CONFIG_TYPES -> {
                codecChild = VIDEO_CONFIG_TYPES[cb]
                configRaw = cr
            }
            cb == "mp4a" || cb == "ec-3" || cb == "ac-3" || cb in VIDEO_ENTRY_TYPES -> {
                nested = cb to cr
            }
        }
    }

    var finalCodec = "unknown"
    var config = configRaw
    var usedNested: ByteArray? = null

    if (codecChild == "alac") {
        finalCodec = "alac"
    } else if (codecChild == "aac") {
        finalCodec = "aac"
    } else if (codecChild == "dac3") {
        finalCodec = if (btype == "ac-3" || (frma != null && ascii(frma, 0) == "ac-3")) "ac3" else "ec3"
    } else if (codecChild == "avc1" || codecChild == "hvc1" || codecChild == "vp09") {
        finalCodec = codecChild!!
    } else if (nested != null) {
        val (nt, nr) = nested!!
        when {
            nt == "mp4a" -> {
                finalCodec = "aac"
                val inner = findChildBox(nr, "esds")
                if (inner != null) config = inner
                usedNested = nr
            }
            nt == "ec-3" || nt == "ac-3" -> {
                finalCodec = if (nt == "ec-3") "ec3" else "ac3"
                val inner = findChildBox(nr, "dac3")
                if (inner != null) config = inner
                usedNested = nr
            }
            nt in VIDEO_ENTRY_TYPES -> {
                finalCodec = CODEC_ENTRY_TYPES[nt] ?: "unknown"
                for (want in listOf("avcC", "hvcC", "vpcC")) {
                    val inner = findChildBox(nr, want)
                    if (inner != null) {
                        config = inner
                        break
                    }
                }
                usedNested = nr
            }
        }
    } else if (btype in CODEC_ENTRY_TYPES) {
        finalCodec = CODEC_ENTRY_TYPES[btype] ?: "unknown"
    } else if (frma != null) {
        finalCodec = CODEC_ENTRY_TYPES[ascii(frma, 0)] ?: "unknown"
    }

    val newType = CODE_TO_ENTRY[finalCodec]
    val kept = mutableListOf<ByteArray>()
    for ((cb, cr) in children) {
        if (cb == "sinf") continue
        if (usedNested != null && cr.contentEquals(usedNested)) continue
        kept.add(cr)
    }
    if (config != null && kept.none { it.contentEquals(config) }) kept.add(config)

    return SampleEntryParse(
        codec = finalCodec,
        decoderParams = config,
        frma = frma,
        schemeType = schemeType,
        tencIvSize = tenc?.ivSize ?: 0,
        tencCryptByteBlock = tenc?.cryptByteBlock ?: 0,
        tencSkipByteBlock = tenc?.skipByteBlock ?: 0,
        tencDefaultKid = tenc?.defaultKid,
        tencConstantIv = tenc?.constantIv,
        protected = hasSinf,
        newType = newType,
        keptChildren = kept,
        entryHeaderSize = h.headerSize,
        entryHeaderLen = headerLen,
    )
}

private fun parseMvhdTimes(data: ByteArray, box: BoxInfo): Pair<Long, Long> {
    val payload = box.payloadStart
    if (payload + 4 > box.payloadEnd) throw Mp4ParseException("mvhd at offset ${box.start} too small")
    val version = data[payload].toInt() and 0xFF
    if (version == 1) {
        if (payload + 20 > box.payloadEnd) throw Mp4ParseException("mvhd v1 at offset ${box.start} too small")
        return u64(data, payload + 4) to u64(data, payload + 12)
    }
    if (payload + 12 > box.payloadEnd) throw Mp4ParseException("mvhd at offset ${box.start} too small")
    return u32(data, payload + 4) to u32(data, payload + 8)
}

private fun parseTkhd(data: ByteArray, box: BoxInfo): Long? {
    val payload = box.payloadStart
    if (payload + 4 > box.payloadEnd) return null
    val version = data[payload].toInt() and 0xFF
    if (version == 1) {
        if (payload + 24 > box.payloadEnd) return null
        return u64(data, payload + 20)
    }
    if (payload + 16 > box.payloadEnd) return null
    return u32(data, payload + 12)
}

private fun descendFirst(data: ByteArray, box: BoxInfo, path: List<String>): BoxInfo? {
    var cur = box
    for (want in path) {
        val found = iterChildren(data, cur.payloadStart, cur.payloadEnd).firstOrNull { it.type == want }
            ?: return null
        cur = found
    }
    return cur
}

private fun parseTrakInto(data: ByteArray, trakBox: BoxInfo, tracks: MutableMap<Long, TrackInfo>) {
    var trackId: Long? = null
    var stsdBox: BoxInfo? = null
    for (child in iterChildren(data, trakBox.payloadStart, trakBox.payloadEnd)) {
        if (child.type == "tkhd") {
            trackId = parseTkhd(data, child)
        } else if (child.type == "mdia") {
            stsdBox = descendFirst(data, child, listOf("minf", "stbl", "stsd"))
        }
    }
    val tid = trackId ?: return
    val stsd = stsdBox ?: return
    if (stsd.payloadStart + 8 > stsd.payloadEnd) return
    for (entry in iterChildren(data, stsd.payloadStart + 8, stsd.payloadEnd)) {
        val entryRaw = slice(data, entry.start, entry.end)
        val p = parseSampleEntryRaw(entryRaw) ?: continue
        tracks[tid] = TrackInfo(
            trackId = tid,
            codec = p.codec,
            decoderParams = p.decoderParams,
            ivSize = p.tencIvSize,
            cryptByteBlock = p.tencCryptByteBlock,
            skipByteBlock = p.tencSkipByteBlock,
            defaultKid = p.tencDefaultKid,
            constantIv = p.tencConstantIv,
            schemeType = p.schemeType?.let { ascii(it, 0) },
            protected = p.protected,
        )
        break
    }
}

private fun parseMoov(
    data: ByteArray,
    moovBox: BoxInfo,
): Triple<Map<Long, TrackInfo>, Long?, Long?> {
    val tracks = mutableMapOf<Long, TrackInfo>()
    var creation: Long? = null
    var modification: Long? = null
    for (child in iterChildren(data, moovBox.payloadStart, moovBox.payloadEnd)) {
        when (child.type) {
            "mvhd" -> {
                val (c, m) = parseMvhdTimes(data, child)
                creation = c
                modification = m
            }
            "trak" -> parseTrakInto(data, child, tracks)
        }
    }
    return Triple(tracks, creation, modification)
}

private fun buildTransformTree(data: ByteArray, box: BoxInfo, parent: Node? = null): Node {
    val node = Node(box.type, raw = slice(data, box.start, box.end), usertype = box.usertype, parent = parent)
    if (box.type in TRANSFORM_CONTAINERS) {
        try {
            val childStart = box.payloadStart + if (box.type == "stsd") 8 else 0
            val kids = mutableListOf<Node>()
            for (c in iterChildren(data, childStart, box.payloadEnd)) {
                kids.add(buildTransformTree(data, c, node))
            }
            node.children = kids
            if (box.type == "stsd") {
                node.prefix = slice(data, box.payloadStart, box.payloadStart + 8)
            }
        } catch (_: Mp4ParseException) {
            node.children = null
        }
    }
    return node
}

private fun transformStsd(stsd: Node) {
    val children = stsd.children ?: return
    val newEntries = mutableListOf<Node>()
    var changed = false
    for (entry in children) {
        val raw = entry.raw
        val p = if (raw != null) parseSampleEntryRaw(raw) else null
        if (p != null && p.codec != "unknown" && p.newType != null &&
            (entry.type == "enca" || entry.type == "encv") && raw != null
        ) {
            val body = slice(raw, p.entryHeaderSize, p.entryHeaderSize + p.entryHeaderLen)
            val kept = p.keptChildren.map { rawNode(it) }.toMutableList()
            newEntries.add(Node(p.newType, raw = null, children = kept, prefix = body, parent = stsd))
            changed = true
        } else {
            newEntries.add(entry)
        }
    }
    if (newEntries.size == 2) {
        if (encodeNode(newEntries[0]).contentEquals(encodeNode(newEntries[1]))) {
            newEntries.removeAt(1)
            changed = true
        }
    }
    if (changed) {
        stsd.children = newEntries
        val prefix = ByteArray(8)
        System.arraycopy(stsd.prefix, 0, prefix, 0, 4)
        putU32(prefix, 4, newEntries.size.toLong())
        stsd.prefix = prefix
        stsd.markDirty()
    }
}

private fun transformStbl(stbl: Node) {
    val children = stbl.children ?: return
    var changed = false
    val newChildren = mutableListOf<Node>()
    for (c in children) {
        val raw = c.raw
        if ((c.type == "sbgp" || c.type == "sgpd") && raw != null && groupingIsEncryption(raw)) {
            changed = true
        } else {
            newChildren.add(c)
        }
    }
    if (changed) {
        stbl.children = newChildren
        stbl.markDirty()
    }
    for (c in stbl.children ?: return) {
        if (c.type == "stsd" && c.children != null) transformStsd(c)
    }
}

private fun transformMoovTree(node: Node) {
    val children = node.children ?: return
    for (c in children) {
        if (c.type == "stbl" && c.children != null) {
            transformStbl(c)
        } else if (c.children != null) {
            transformMoovTree(c)
        }
    }
}

private fun transformMoov(moovRaw: ByteArray): ByteArray {
    val h = boxHeader(moovRaw, 0, moovRaw.size)
    if (h.size > Int.MAX_VALUE) throw Mp4ParseException("moov too large")
    val box = BoxInfo(h.type, 0, h.size.toInt(), h.headerSize, h.usertype)
    val root = buildTransformTree(moovRaw, box)
    transformMoovTree(root)
    return encodeNode(root)
}

private fun buildInit(ftyp: ByteArray, moovRaw: ByteArray, nextOffset: Long): InitInfo {
    val h = boxHeader(moovRaw, 0, moovRaw.size)
    if (h.size > Int.MAX_VALUE) throw Mp4ParseException("moov too large")
    val moovBox = BoxInfo(h.type, 0, h.size.toInt(), h.headerSize, h.usertype)
    val (tracks, creation, modification) = parseMoov(moovRaw, moovBox)
    val outputMoov = transformMoov(moovRaw)
    val outputInit = ByteArray(ftyp.size + outputMoov.size)
    System.arraycopy(ftyp, 0, outputInit, 0, ftyp.size)
    System.arraycopy(outputMoov, 0, outputInit, ftyp.size, outputMoov.size)
    return InitInfo(ftyp, moovRaw, tracks, outputInit, creation, modification, nextOffset)
}

private data class TfhdInfo(
    val flags: Int,
    val trackId: Long,
    val baseDataOffset: Long? = null,
    val sampleDescriptionIndex: Long? = null,
    val defaultSampleDuration: Long? = null,
    val defaultSampleSize: Long? = null,
    val defaultSampleFlags: Long? = null,
)

private fun parseTfhd(data: ByteArray, box: BoxInfo): TfhdInfo {
    val payload = box.payloadStart
    val vaf = u32(data, payload)
    val flags = (vaf and 0xFFFFFFL).toInt()
    val trackId = u32(data, payload + 4)
    var p = payload + 8
    var baseDataOffset: Long? = null
    var sampleDescriptionIndex: Long? = null
    var defaultSampleDuration: Long? = null
    var defaultSampleSize: Long? = null
    var defaultSampleFlags: Long? = null
    if ((flags and 0x1) != 0) {
        baseDataOffset = u64(data, p)
        p += 8
    }
    if ((flags and 0x2) != 0) {
        sampleDescriptionIndex = u32(data, p)
        p += 4
    }
    if ((flags and 0x8) != 0) {
        defaultSampleDuration = u32(data, p)
        p += 4
    }
    if ((flags and 0x10) != 0) {
        defaultSampleSize = u32(data, p)
        p += 4
    }
    if ((flags and 0x20) != 0) {
        defaultSampleFlags = u32(data, p)
    }
    return TfhdInfo(
        flags, trackId, baseDataOffset, sampleDescriptionIndex,
        defaultSampleDuration, defaultSampleSize, defaultSampleFlags,
    )
}

private fun parseTfdt(data: ByteArray, box: BoxInfo): Long {
    val payload = box.payloadStart
    val vaf = u32(data, payload)
    return if ((vaf ushr 24).toInt() == 0) u32(data, payload + 4) else u64(data, payload + 4)
}

private data class TrunSample(
    val dur: Long?,
    val size: Long?,
    val flags: Long?,
    val cto: Int?,
)

private data class TrunInfo(
    val flags: Int,
    val version: Int,
    val sampleCount: Int,
    val dataOffset: Int?,
    val firstSampleFlags: Long?,
    val samples: List<TrunSample>,
)

private fun parseTrun(data: ByteArray, box: BoxInfo): TrunInfo {
    val payload = box.payloadStart
    val vaf = u32(data, payload)
    val flags = (vaf and 0xFFFFFFL).toInt()
    val sampleCount = u32(data, payload + 4).toInt()
    var p = payload + 8
    var dataOffset: Int? = null
    var firstSampleFlags: Long? = null
    if ((flags and 0x1) != 0) {
        dataOffset = s32(data, p)
        p += 4
    }
    if ((flags and 0x4) != 0) {
        firstSampleFlags = u32(data, p)
        p += 4
    }
    val samples = ArrayList<TrunSample>(sampleCount)
    for (i in 0 until sampleCount) {
        var dur: Long? = null
        var size: Long? = null
        var sflags: Long? = null
        var cto: Int? = null
        if ((flags and 0x100) != 0) {
            dur = u32(data, p)
            p += 4
        }
        if ((flags and 0x200) != 0) {
            size = u32(data, p)
            p += 4
        }
        if ((flags and 0x400) != 0) {
            sflags = u32(data, p)
            p += 4
        }
        if ((flags and 0x800) != 0) {
            cto = s32(data, p)
            p += 4
        }
        samples.add(TrunSample(dur, size, sflags, cto))
    }
    return TrunInfo(flags, (vaf ushr 24).toInt(), sampleCount, dataOffset, firstSampleFlags, samples)
}

private data class SaizInfo(
    val flags: Int,
    val defaultSampleInfoSize: Int,
    val sampleCount: Int,
    val sampleInfo: ByteArray?,
)

private fun parseSaiz(data: ByteArray, box: BoxInfo): SaizInfo {
    val payload = box.payloadStart
    val vaf = u32(data, payload)
    val flags = (vaf and 0xFFFFFFL).toInt()
    var p = payload + 4
    if ((flags and 0x1) != 0) p += 8
    if (p + 5 > box.payloadEnd) throw Mp4ParseException("saiz at offset ${box.start} too small")
    val defaultSize = data[p].toInt() and 0xFF
    p += 1
    val sampleCount = u32(data, p).toInt()
    p += 4
    var infos: ByteArray? = null
    if (defaultSize == 0) {
        val avail = (box.payloadEnd - p).coerceAtLeast(0).coerceAtMost(sampleCount)
        infos = slice(data, p, p + avail)
    }
    return SaizInfo(flags, defaultSize, sampleCount, infos)
}

private fun saizMatches(saiz: SaizInfo, sampleCount: Int, ivSize: Int): Boolean {
    val default = saiz.defaultSampleInfoSize
    val infos = saiz.sampleInfo
    for (i in 0 until sampleCount) {
        val sz = when {
            default != 0 -> default
            infos != null && i < infos.size -> infos[i].toInt() and 0xFF
            else -> 0
        }
        if (sz == 0) continue
        val rem = sz - ivSize - 2
        if (rem < 0 || rem % 6 != 0) return false
    }
    return true
}

private fun inferSencIvSize(payloadLen: Int, sampleCount: Int, flags: Int, saiz: SaizInfo?): Int {
    if (sampleCount == 0) return 0
    if ((flags and 0x2) != 0) {
        var candidates: List<Int> = listOf(8, 16, 0)
        if (saiz != null) {
            val matched = listOf(8, 16, 0).filter { saizMatches(saiz, sampleCount, it) }
            if (matched.isNotEmpty()) candidates = matched
        }
        for (iv in candidates) {
            val rem = payloadLen - sampleCount * (iv + 2)
            if (rem >= 0 && rem % 6 == 0) return iv
        }
        throw Mp4ParseException(
            "cannot determine senc IV size: $payloadLen payload bytes, $sampleCount samples, " +
                "subsample-encryption flag set",
        )
    }
    if (payloadLen % sampleCount != 0) {
        throw Mp4ParseException(
            "cannot determine senc IV size: $payloadLen payload bytes not divisible by $sampleCount samples",
        )
    }
    return payloadLen / sampleCount
}

private data class SencInfo(
    val version: Int,
    val flags: Int,
    val sampleCount: Int,
    val ivSize: Int,
    val ivs: List<ByteArray?>,
    val subsamples: List<List<SubSamplePattern>>,
)

private fun parseSenc(
    data: ByteArray,
    box: BoxInfo,
    ivSize: Int?,
    saiz: SaizInfo?,
): SencInfo {
    val payload = box.payloadStart
    val end = box.payloadEnd
    if (payload + 8 > end) throw Mp4ParseException("senc at offset ${box.start} too small")
    val vaf = u32(data, payload)
    val version = (vaf ushr 24).toInt()
    if (version != 0) throw Mp4ParseException("senc at offset ${box.start}: version $version not supported")
    val flags = (vaf and 0xFFFFFFL).toInt()
    val sampleCount = u32(data, payload + 4).toInt()
    var p = payload + 8
    val resolvedIvSize = ivSize ?: inferSencIvSize(end - p, sampleCount, flags, saiz)
    val ivs = ArrayList<ByteArray?>(sampleCount)
    val subsamples = ArrayList<List<SubSamplePattern>>(sampleCount)
    for (i in 0 until sampleCount) {
        if (resolvedIvSize > 0) {
            if (p + resolvedIvSize > end) {
                throw Mp4ParseException("senc at offset ${box.start}: truncated IV for sample $i")
            }
            ivs.add(slice(data, p, p + resolvedIvSize))
            p += resolvedIvSize
        } else {
            ivs.add(null)
        }
        if ((flags and 0x2) != 0) {
            if (p + 2 > end) {
                throw Mp4ParseException("senc at offset ${box.start}: truncated subsample count for sample $i")
            }
            val n = u16(data, p)
            p += 2
            val ss = ArrayList<SubSamplePattern>(n)
            for (j in 0 until n) {
                if (p + 6 > end) {
                    throw Mp4ParseException("senc at offset ${box.start}: truncated subsample entry")
                }
                ss.add(SubSamplePattern(u16(data, p), u32(data, p + 2)))
                p += 6
            }
            subsamples.add(ss)
        } else {
            subsamples.add(emptyList())
        }
    }
    return SencInfo(version, flags, sampleCount, resolvedIvSize, ivs, subsamples)
}

private data class TrafInfo(
    val trackId: Long,
    val tfhd: TfhdInfo,
    val tfdt: Long?,
    val truns: List<TrunInfo>,
    val senc: SencInfo?,
    val saiz: SaizInfo?,
)

private fun parseTraf(
    data: ByteArray,
    trafBox: BoxInfo,
    ivSizeByTrack: Map<Long, Int>?,
): TrafInfo {
    var tfhd: TfhdInfo? = null
    var tfdt: Long? = null
    val truns = mutableListOf<TrunInfo>()
    var sencBox: BoxInfo? = null
    var saiz: SaizInfo? = null
    for (child in iterChildren(data, trafBox.payloadStart, trafBox.payloadEnd)) {
        when (child.type) {
            "tfhd" -> tfhd = parseTfhd(data, child)
            "tfdt" -> tfdt = parseTfdt(data, child)
            "trun" -> truns.add(parseTrun(data, child))
            "senc" -> sencBox = child
            "saiz" -> saiz = parseSaiz(data, child)
            "uuid" -> if (child.usertype != null && hex(child.usertype!!) == PIFF_SENC_UUID_HEX) {
                sencBox = BoxInfo("senc", child.payloadStart, child.payloadEnd - child.payloadStart, 0)
            }
        }
    }
    val resolvedTfhd = tfhd ?: throw Mp4ParseException("traf at offset ${trafBox.start} has no tfhd")
    val sencInfo = sencBox?.let { box ->
        val ivSize = ivSizeByTrack?.get(resolvedTfhd.trackId)
        parseSenc(data, box, ivSize, saiz)
    }
    return TrafInfo(resolvedTfhd.trackId, resolvedTfhd, tfdt, truns, sencInfo, saiz)
}

private fun parseMoof(
    data: ByteArray,
    moofBox: BoxInfo,
    ivSizeByTrack: Map<Long, Int>?,
): Pair<Int?, List<TrafInfo>> {
    var seq: Int? = null
    val trafs = mutableListOf<TrafInfo>()
    for (child in iterChildren(data, moofBox.payloadStart, moofBox.payloadEnd)) {
        when (child.type) {
            "mfhd" -> seq = u32(data, child.payloadStart + 4).toInt()
            "traf" -> trafs.add(parseTraf(data, child, ivSizeByTrack))
        }
    }
    return seq to trafs
}

private fun buildSpecsAbs(moofStart: Long, trafs: List<TrafInfo>): MutableList<SampleSpec> {
    val specs = mutableListOf<SampleSpec>()
    for (traf in trafs) {
        val tfhd = traf.tfhd
        val base = tfhd.baseDataOffset ?: moofStart
        val senc = traf.senc
        val ivs = senc?.ivs ?: emptyList()
        val subs = senc?.subsamples ?: emptyList()
        val defaultDur = tfhd.defaultSampleDuration
        val defaultSize = tfhd.defaultSampleSize
        val descIndex = (tfhd.sampleDescriptionIndex ?: 1L).toInt()
        var baseDecode = traf.tfdt ?: 0L
        var idx = 0
        for (trun in traf.truns) {
            val trunBase = if (trun.dataOffset != null) base + trun.dataOffset.toLong() else base
            var off = trunBase
            var accDur = 0L
            for (s in trun.samples) {
                val size = s.size ?: defaultSize
                    ?: throw Mp4ParseException(
                        "track ${tfhd.trackId}: trun sample $idx has no size (no per-sample size and no default)",
                    )
                val dur = s.dur ?: defaultDur
                val iv = if (idx < ivs.size) ivs[idx] else null
                val ss = if (idx < subs.size) subs[idx] else emptyList()
                val cto = s.cto
                val dtime = baseDecode + accDur
                val cts = if (cto != null) dtime + cto.toLong() else null
                specs.add(
                    SampleSpec(
                        descIndex = descIndex,
                        offset = off,
                        length = size,
                        iv = iv,
                        subSamplePatterns = ss,
                        duration = dur,
                        cts = cts,
                        trackId = tfhd.trackId,
                    ),
                )
                off += size
                if (dur != null) accDur += dur
                idx += 1
            }
            baseDecode += accDur
        }
    }
    specs.sortBy { it.offset }
    return specs
}

private fun isEncryptionChild(node: Node): Boolean {
    return when (node.type) {
        "senc", "saiz", "saio", "pssh" -> true
        "sbgp", "sgpd" -> {
            val raw = node.raw
            raw != null && groupingIsEncryption(raw)
        }
        "uuid" -> node.usertype != null && hex(node.usertype!!) == PIFF_SENC_UUID_HEX
        else -> false
    }
}

private fun patchTrunDataOffset(trunRaw: ByteArray, delta: Int): ByteArray? {
    if (delta == 0) return null
    val h = try {
        boxHeader(trunRaw, 0, trunRaw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    if (h.type != "trun" || h.headerSize + 12 > trunRaw.size) return null
    val vaf = u32(trunRaw, h.headerSize)
    if ((vaf and 0x1L) == 0L) return null
    val fieldOff = h.headerSize + 8
    if (fieldOff + 4 > trunRaw.size) return null
    val out = trunRaw.copyOf()
    val newVal = s32(out, fieldOff) - delta
    putI32(out, fieldOff, newVal)
    return out
}

private fun patchTfhdSampleDescIndex(tfhdRaw: ByteArray, index: Long = 1L): ByteArray? {
    val h = try {
        boxHeader(tfhdRaw, 0, tfhdRaw.size)
    } catch (_: Mp4ParseException) {
        return null
    }
    if (h.type != "tfhd" || h.headerSize + 8 > tfhdRaw.size) return null
    val flags = (u32(tfhdRaw, h.headerSize) and 0xFFFFFFL).toInt()
    if ((flags and 0x2) == 0) return null
    var fieldOff = h.headerSize + 8
    if ((flags and 0x1) != 0) fieldOff += 8
    if (fieldOff + 4 > tfhdRaw.size) return null
    if (u32(tfhdRaw, fieldOff) == index) return null
    val out = tfhdRaw.copyOf()
    putU32(out, fieldOff, index)
    return out
}

private fun buildFragmentTree(data: ByteArray, box: BoxInfo, parent: Node? = null): Node {
    val node = Node(box.type, raw = slice(data, box.start, box.end), usertype = box.usertype, parent = parent)
    if (box.type in FRAGMENT_CONTAINERS) {
        try {
            val kids = mutableListOf<Node>()
            for (c in iterChildren(data, box.payloadStart, box.payloadEnd)) {
                kids.add(buildFragmentTree(data, c, node))
            }
            node.children = kids
        } catch (_: Mp4ParseException) {
            node.children = null
        }
    }
    return node
}

private fun rebuildMoofBytes(data: ByteArray, moofBox: BoxInfo): ByteArray {
    val root = buildFragmentTree(data, moofBox)
    val rootChildren = root.children ?: return root.raw ?: ByteArray(0)
    var totalRemoved = 0

    var changed = false
    val newChildren = mutableListOf<Node>()
    for (c in rootChildren) {
        if (c.type == "pssh") {
            totalRemoved += c.raw?.size ?: 0
            changed = true
        } else {
            newChildren.add(c)
        }
    }
    if (changed) {
        root.children = newChildren
        root.markDirty()
    }

    val trafs = (root.children ?: emptyList()).filter { it.type == "traf" && it.children != null }
    for (traf in trafs) {
        val kids = traf.children ?: continue
        var tChanged = false
        val kept = mutableListOf<Node>()
        for (c in kids) {
            if (isEncryptionChild(c)) {
                totalRemoved += c.raw?.size ?: 0
                tChanged = true
            } else {
                kept.add(c)
            }
        }
        if (tChanged) {
            traf.children = kept
            traf.markDirty()
        }
    }

    if (totalRemoved != 0) {
        for (traf in trafs) {
            for (c in traf.children ?: continue) {
                if (c.type == "trun" && c.raw != null) {
                    val patched = patchTrunDataOffset(c.raw!!, totalRemoved)
                    if (patched != null) {
                        c.raw = patched
                        traf.markDirty()
                    }
                }
            }
        }
    }

    for (traf in trafs) {
        for (c in traf.children ?: continue) {
            if (c.type == "tfhd" && c.raw != null) {
                val patched = patchTfhdSampleDescIndex(c.raw!!, 1L)
                if (patched != null) {
                    c.raw = patched
                    traf.markDirty()
                }
            }
        }
    }
    return encodeNode(root)
}

/**
 * Streaming fMP4 parser: init once, moof rebuilt per fragment, samples emitted
 * as soon as their bytes are buffered inside `mdat`.
 */
internal class StreamingMp4Parser(
    private val onInit: (InitInfo) -> Unit,
    private val onFragmentMoof: (Int, ByteArray) -> Unit,
    private val onSample: (Int, SampleSpec, ByteArray) -> Unit,
) {
    private var buf = ByteArray(64 * 1024)
    private var bufLen = 0
    private var abs = 0L
    private var cur: CurBox? = null
    private var ftyp: ByteArray? = null
    private var initSent = false
    private var tencIvSizes: Map<Long, Int> = emptyMap()
    private var fragCounter = 0
    private var fragment: PendingFragment? = null
    private var finished = false
    private var complete = false

    private data class CurBox(
        val type: String,
        val size: Long?,
        val headerSize: Int,
        val usertype: ByteArray?,
        val startAbs: Long,
    )

    private class PendingSample(
        val absOffset: Long,
        val length: Long,
        val descIndex: Int,
        val iv: ByteArray?,
        val subs: List<SubSamplePattern>,
        val duration: Long?,
        val cts: Long?,
    )

    private class PendingFragment(
        val seq: Int,
        val rebuiltMoof: ByteArray,
        val pending: ArrayDeque<PendingSample>,
    ) {
        var mdatPayloadStartAbs: Long? = null
    }

    private data class StreamHeader(
        val type: String,
        val size: Long?,
        val headerSize: Int,
        val usertype: ByteArray?,
    )

    val nextBoxOffset: Long
        get() = cur?.startAbs ?: abs

    val isComplete: Boolean
        get() = complete

    private fun append(chunk: ByteArray) {
        ensureCapacity(bufLen + chunk.size)
        System.arraycopy(chunk, 0, buf, bufLen, chunk.size)
        bufLen += chunk.size
    }

    private fun ensureCapacity(needed: Int) {
        if (needed <= buf.size) return
        var cap = buf.size
        while (cap < needed) cap = (cap * 2).coerceAtMost(Int.MAX_VALUE)
        if (cap < needed) throw Mp4ParseException("streaming buffer too large")
        buf = buf.copyOf(cap)
    }

    private fun consume(n: Int) {
        if (n >= bufLen) {
            bufLen = 0
            return
        }
        System.arraycopy(buf, n, buf, 0, bufLen - n)
        bufLen -= n
    }

    private fun tryHeader(): StreamHeader? {
        if (bufLen < 8) return null
        val size32 = u32(buf, 0)
        val type = ascii(buf, 4)
        var headerSize = 8
        var usertype: ByteArray? = null
        val size: Long?
        when (size32) {
            1L -> {
                if (bufLen < 16) return null
                size = u64(buf, 8)
                headerSize = 16
            }
            0L -> size = null
            else -> size = size32
        }
        if (type == "uuid") {
            if (bufLen < headerSize + 16) return null
            usertype = slice(buf, headerSize, headerSize + 16)
            headerSize += 16
        }
        if (size != null && size < headerSize) {
            throw Mp4ParseException("box '$type' has size $size < header $headerSize")
        }
        return StreamHeader(type, size, headerSize, usertype)
    }

    fun feed(chunk: ByteArray) {
        if (finished) throw Mp4ParseException("StreamingMp4Parser.feed() called after finish()")
        append(chunk)
        process()
    }

    fun finish() {
        if (finished) return
        finished = true
        val c = cur
        if (c != null && c.size == null) {
            val size = bufLen
            handleCompleteBox(c.type, size, c.headerSize, c.usertype)
            consume(size)
            abs += size.toLong()
            cur = null
        }
        complete = bufLen == 0 && cur == null && fragment == null
    }

    private fun process() {
        while (true) {
            if (cur == null) {
                val hdr = tryHeader() ?: return
                cur = CurBox(hdr.type, hdr.size, hdr.headerSize, hdr.usertype, abs)
                if (hdr.type == "mdat") {
                    val frag = fragment
                        ?: throw Mp4ParseException("mdat at offset $abs without preceding moof")
                    frag.mdatPayloadStartAbs = abs + hdr.headerSize
                    emitReadySamples()
                }
            }
            val c = cur ?: return
            val size = c.size
            if (size == null) return
            if (size > Int.MAX_VALUE) throw Mp4ParseException("box '${c.type}' too large")
            if (bufLen.toLong() < size) {
                if (c.type == "mdat" && fragment != null) emitReadySamples()
                return
            }
            val sz = size.toInt()
            handleCompleteBox(c.type, sz, c.headerSize, c.usertype)
            consume(sz)
            abs += size
            cur = null
        }
    }

    private fun emitReadySamples() {
        val frag = fragment ?: return
        val mps = frag.mdatPayloadStartAbs ?: return
        val c = cur ?: return
        val header = c.headerSize
        val availPayload = (bufLen - header).toLong()
        while (true) {
            val p = frag.pending.peekFirst() ?: break
            val rel = p.absOffset - mps
            if (rel < 0) throw Mp4ParseException("sample absolute offset ${p.absOffset} before mdat payload start $mps")
            if (rel + p.length > availPayload) break
            val from = header + rel.toInt()
            val data = slice(buf, from, from + p.length.toInt())
            val spec = SampleSpec(
                descIndex = p.descIndex,
                offset = rel,
                length = p.length,
                iv = p.iv,
                subSamplePatterns = p.subs,
                duration = p.duration,
                cts = p.cts,
            )
            onSample(frag.seq, spec, data)
            frag.pending.removeFirst()
        }
    }

    private fun handleCompleteBox(type: String, size: Int, headerSize: Int, usertype: ByteArray?) {
        when (type) {
            "ftyp" -> {
                ftyp = slice(buf, 0, size)
            }
            "moov" -> {
                if (!initSent) {
                    val moovRaw = slice(buf, 0, size)
                    val ftypBytes = ftyp ?: ByteArray(0)
                    val init = buildInit(ftypBytes, moovRaw, abs + size.toLong())
                    tencIvSizes = init.tracks.mapValues { it.value.ivSize }
                    initSent = true
                    onInit(init)
                }
            }
            "moof" -> {
                val moofBox = BoxInfo("moof", 0, size, headerSize, usertype)
                val (_, trafs) = parseMoof(buf, moofBox, tencIvSizes.ifEmpty { null })
                val rebuilt = rebuildMoofBytes(buf, moofBox)
                val specsAbs = buildSpecsAbs(abs, trafs)
                val seq = fragCounter
                fragCounter += 1
                val pending = ArrayDeque<PendingSample>()
                for (s in specsAbs) {
                    pending.addLast(
                        PendingSample(s.offset, s.length, s.descIndex, s.iv, s.subSamplePatterns, s.duration, s.cts),
                    )
                }
                fragment = PendingFragment(seq, rebuilt, pending)
                onFragmentMoof(seq, rebuilt)
            }
            "mdat" -> {
                val frag = fragment ?: throw Mp4ParseException("mdat at offset $abs without preceding moof")
                emitReadySamples()
                if (frag.pending.isNotEmpty()) {
                    throw Mp4ParseException("internal error: fragment samples not fully emitted")
                }
                fragment = null
            }
            else -> Unit
        }
    }
}

/**
 * Patch `mvhd` creation/modification times to the supplied Mac-epoch seconds.
 * Null leaves the corresponding field untouched.
 */
internal fun patchMvhdTimes(data: ByteArray, creation: Long?, modification: Long?): ByteArray {
    if (creation == null && modification == null) return data
    val out = data.copyOf()
    var pos = 0
    while (pos + 8 <= out.size) {
        val h = try {
            boxHeader(out, pos, out.size)
        } catch (_: Mp4ParseException) {
            break
        }
        if (h.type == "moov") {
            val moovEnd = (pos + h.size).coerceAtMost(out.size.toLong()).toInt()
            var cpos = pos + h.headerSize
            while (cpos + 8 <= moovEnd) {
                val ch = try {
                    boxHeader(out, cpos, moovEnd)
                } catch (_: Mp4ParseException) {
                    break
                }
                if (ch.type == "mvhd") {
                    val payload = cpos + ch.headerSize
                    val version = out[payload].toInt() and 0xFF
                    if (creation != null) {
                        if (version == 1) putU64(out, payload + 4, creation) else putU32(out, payload + 4, creation)
                    }
                    if (modification != null) {
                        val off = payload + if (version == 1) 12 else 8
                        if (version == 1) putU64(out, off, modification) else putU32(out, off, modification)
                    }
                    return out
                }
                cpos += ch.size.toInt()
            }
        }
        pos += h.size.toInt()
    }
    return out
}
