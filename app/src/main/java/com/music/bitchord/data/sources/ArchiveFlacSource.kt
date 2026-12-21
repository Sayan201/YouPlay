/*
 * Inspired by ozyern/exhale's OpenFlac / ArchiveFlac (GPL-3.0)
 * <https://github.com/ozyern/exhale>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.data.sources

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Built-in lossless source querying the public Internet Archive FLAC catalogue
 * (`archive.org/advancedsearch.php` + `/metadata/{id}`).
 *
 * Serves only freely available public FLAC uploads (live concert tapes shared
 * with artist permission, netlabel releases, Creative Commons, and public-domain
 * recordings). Requires no account or API key. Mainstream commercial studio
 * releases are generally not hosted there and continue playing from YouTube
 * Music or any user-configured addon source ranked above this one.
 */
class ArchiveFlacSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = SourceKind.ARCHIVE_FLAC
    override val displayName: String get() = config.label.ifBlank { SourceKind.ARCHIVE_FLAC.label }

    override suspend fun health(): SourceHealth = SourceHealth.Ok("Internet Archive (public FLAC)")

    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
    ): List<Song> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return emptyList()
        // Respect metered data caps: don't search for large FLACs on Capped requests.
        if (request is StreamRequest.Capped) return emptyList()

        val cacheKey = cleaned.lowercase()
        val now = System.currentTimeMillis()
        searchCache[cacheKey]?.let { entry ->
            if (entry.tracks.isNotEmpty() || now - entry.timestampMs < MISS_TTL_MS) {
                return entry.tracks.take(limit).map { it.toSong(config.id) }
            }
        }

        val tracks = withContext(Dispatchers.IO) {
            runCatching { searchCatalog(cleaned, maxTracks = limit.coerceIn(1, MAX_RESULTS)) }
                .onFailure { TrackLog.w(TAG, "ArchiveFlac search failed for '$cleaned': ${it.message}") }
                .getOrDefault(emptyList())
        }
        if (searchCache.size >= MAX_CACHE_ENTRIES) searchCache.clear()
        searchCache[cacheKey] = CachedSearch(tracks, now)
        TrackLog.d(TAG, "ArchiveFlac '$cleaned' -> ${tracks.size} FLAC track(s)")
        return tracks.take(limit).map { it.toSong(config.id) }
    }

    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        if (request is StreamRequest.Capped) return null
        val (identifier, fileName) = parseTrackId(trackId) ?: return null
        val direct = resolvedTracks[trackId]
            ?: withContext(Dispatchers.IO) {
                runCatching { loadItemFlacTracks(identifier) }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.fileName == fileName }
            }
            ?: return null
        return SourceStream(
            url = direct.url,
            format = StreamFormat(
                codec = "flac",
                kbps = direct.kbps,
                sampleRateHz = direct.sampleRateHz,
                bitDepth = direct.bitDepth,
            ),
            headers = mapOf("User-Agent" to USER_AGENT),
            durationSec = direct.durationSec,
        )
    }

    private suspend fun searchCatalog(query: String, maxTracks: Int): List<ArchiveTrack> {
        val lucene = buildArchiveQuery(query)
        val url = "https://archive.org/advancedsearch.php?q=${encodeQuery(lucene)}" +
            "&fl[]=identifier&fl[]=title&fl[]=creator" +
            "&rows=$MAX_ITEMS&output=json"
        val body = getText(url) ?: return emptyList()
        val identifiers = parseIdentifiers(body).take(MAX_ITEMS)
        if (identifiers.isEmpty()) return emptyList()

        val found = coroutineScope {
            identifiers.map { id ->
                async {
                    runCatching { loadItemFlacTracks(id) }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
        val needle = query.lowercase().split(Regex("""\s+""")).filter { it.length >= 2 }
        return found
            .sortedByDescending { track ->
                val hay = "${track.title} ${track.artist}".lowercase()
                needle.count { it in hay }
            }
            .take(maxTracks)
    }

    private fun loadItemFlacTracks(identifier: String): List<ArchiveTrack> {
        itemCache[identifier]?.let { return it }
        val url = "https://archive.org/metadata/${encodePathSegment(identifier)}"
        val body = getText(url) ?: return emptyList()
        val tracks = parseItemMetadata(identifier, body)
        if (itemCache.size >= MAX_CACHE_ENTRIES) itemCache.clear()
        itemCache[identifier] = tracks
        tracks.forEach { t ->
            if (resolvedTracks.size >= MAX_CACHE_ENTRIES * 4) resolvedTracks.clear()
            resolvedTracks[t.trackId] = t
        }
        return tracks
    }

    private fun getText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }

    private data class CachedSearch(val tracks: List<ArchiveTrack>, val timestampMs: Long)

    internal data class ArchiveTrack(
        val identifier: String,
        val fileName: String,
        val title: String,
        val artist: String,
        val album: String?,
        val artworkUrl: String?,
        val durationSec: Int?,
        val kbps: Int?,
        val sampleRateHz: Int?,
        val bitDepth: Int?,
        val url: String,
    ) {
        val trackId: String get() = encodeTrackId(identifier, fileName)

        fun toSong(configId: String): Song = Song(
            videoId = SourceRegistry.trackKey(configId, trackId),
            title = title,
            artist = artist,
            albumName = album,
            thumbnailUrl = artworkUrl,
            durationText = durationSec?.let { s ->
                "%d:%02d".format(s / 60, s % 60)
            },
            sourceQuality = if ((bitDepth ?: 16) >= 24) "HI-RES" else "LOSSLESS",
        )
    }

    internal companion object {
        private const val TAG = "ArchiveFlac"
        private const val USER_AGENT = "YouPlay/1.0.0 (+https://github.com/Sayan201/YouPlay)"
        private const val REQUEST_TIMEOUT_SECONDS = 6L
        private const val MAX_ITEMS = 3
        private const val MAX_RESULTS = 10
        private const val MISS_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 128

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val httpClient by lazy {
            Http.transportClient.newBuilder()
                .callTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        }

        private val searchCache = ConcurrentHashMap<String, CachedSearch>()
        private val itemCache = ConcurrentHashMap<String, List<ArchiveTrack>>()
        private val resolvedTracks = ConcurrentHashMap<String, ArchiveTrack>()

        internal fun encodeTrackId(identifier: String, fileName: String): String =
            "${encodePathSegment(identifier)}/${encodePathSegment(fileName)}"

        internal fun parseTrackId(trackId: String): Pair<String, String>? {
            val idx = trackId.indexOf('/')
            if (idx <= 0 || idx >= trackId.lastIndex) return null
            val id = runCatching { java.net.URLDecoder.decode(trackId.substring(0, idx), "UTF-8") }.getOrNull() ?: return null
            val file = runCatching { java.net.URLDecoder.decode(trackId.substring(idx + 1), "UTF-8") }.getOrNull() ?: return null
            return if (id.isNotBlank() && file.isNotBlank()) id to file else null
        }

        internal fun buildArchiveQuery(rawQuery: String): String {
            val sanitized = rawQuery.replace(Regex("""["()\\]"""), " ").trim()
            return "mediatype:(audio) AND format:(Flac) AND ($sanitized)"
        }

        internal fun parseIdentifiers(responseJson: String): List<String> = runCatching {
            val docs = json.parseToJsonElement(responseJson)
                .jsonObject["response"]?.jsonObject?.get("docs")?.jsonArray
                ?: return emptyList()
            docs.mapNotNull { it.jsonObject["identifier"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())

        internal fun parseItemMetadata(identifier: String, metadataJson: String): List<ArchiveTrack> = runCatching {
            val root = json.parseToJsonElement(metadataJson).jsonObject
            val meta = root["metadata"]?.jsonObject
            val files = root["files"]?.jsonArray ?: return emptyList()
            val server = root["server"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            val dir = root["dir"]?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank)
            val baseDownload = if (server != null && dir != null) {
                "https://$server$dir"
            } else {
                "https://archive.org/download/${encodePathSegment(identifier)}"
            }
            val itemArtist = stringField(meta?.get("creator")) ?: stringField(meta?.get("artist")) ?: "Unknown Artist"
            val itemAlbum = stringField(meta?.get("title"))
            val artwork = "https://archive.org/services/img/${encodePathSegment(identifier)}"

            files.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (!name.endsWith(".flac", ignoreCase = true)) return@mapNotNull null
                val format = obj["format"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val title = stringField(obj["title"])
                    ?: name.substringAfterLast('/').removeSuffix(".flac").removeSuffix(".FLAC")
                        .replace(Regex("""^\d+[\s._-]+"""), "")
                        .replace('_', ' ')
                        .trim()
                val artist = stringField(obj["artist"]) ?: stringField(obj["creator"]) ?: itemArtist
                val durationSec = parseDurationSeconds(obj["length"]?.jsonPrimitive?.contentOrNull)
                val sizeBytes = obj["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                val kbps = if (sizeBytes != null && durationSec != null && durationSec > 0) {
                    ((sizeBytes * 8L) / durationSec / 1000L).toInt().takeIf { it in 100..10_000 }
                } else {
                    null
                }
                val bitDepth = when {
                    format.contains("24bit", ignoreCase = true) || format.contains("24-bit", ignoreCase = true) -> 24
                    else -> 16
                }
                val sampleRateHz = obj["sample_rate"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
                    ?: obj["samplerate"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()
                val encodedFile = name.split('/').joinToString("/") { encodePathSegment(it) }
                ArchiveTrack(
                    identifier = identifier,
                    fileName = name,
                    title = title,
                    artist = artist,
                    album = itemAlbum,
                    artworkUrl = artwork,
                    durationSec = durationSec,
                    kbps = kbps,
                    sampleRateHz = sampleRateHz,
                    bitDepth = bitDepth,
                    url = "$baseDownload/$encodedFile",
                )
            }
        }.getOrDefault(emptyList())

        internal fun parseDurationSeconds(raw: String?): Int? {
            val s = raw?.trim().orEmpty()
            if (s.isEmpty()) return null
            s.toDoubleOrNull()?.let { return it.toInt().takeIf { sec -> sec > 0 } }
            val parts = s.split(':').mapNotNull { it.trim().toDoubleOrNull() }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]).toInt().takeIf { it > 0 }
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toInt().takeIf { it > 0 }
                else -> null
            }
        }

        private fun stringField(el: JsonElement?): String? = when (el) {
            is JsonPrimitive -> el.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
            is JsonArray -> el.firstOrNull()?.let(::stringField)
            else -> null
        }

        private fun encodeQuery(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        private fun encodePathSegment(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
