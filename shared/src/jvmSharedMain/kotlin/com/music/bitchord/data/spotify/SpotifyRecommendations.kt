/*
 * Copyright (C) 2026-2027 YouPlay contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.data.spotify

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.mixes.MixesDialEngine
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.TrackMatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Spotify-powered Home shelves and Autoplay recommendation engine used when
 * the user switches off the YouTube Music algorithm toggle.
 *
 * Reuses the proven [SpotifyLibrary] GraphQL queries (`playlists` / `tracks` / `LIKED_ID`)
 * and matches selected tracks back to playable YouTube Music [Song] entries via [TrackMatcher].
 * Respects [SpotifyRateLimit] and returns empty results on error/sign-out so callers
 * seamlessly fall back to YouTube Music without breaking home loading or playback.
 */
object SpotifyRecommendations {

    private const val HOME_CACHE_TTL_MS = 3 * 60_000L
    private const val TOP_PICKS_MATCH_LIMIT = 6
    private const val AUTOPLAY_PLAYLIST_SCAN_LIMIT = 4
    private const val MATCH_CONCURRENCY = 2
    private const val HOME_TIMEOUT_MS = 8_000L
    private const val TOP_PICKS_TIMEOUT_MS = 8_000L
    private const val AUTOPLAY_TIMEOUT_MS = 10_000L

    @Volatile
    private var cachedHome: Pair<List<HomeShelf>, Long>? = null

    fun clearCache() {
        cachedHome = null
    }

    /**
     * Pure organizer turning Spotify library playlists and optional resolved song tiles
     * into a Spotify-style Home feed (`Made For You`, `Top Picks from Spotify`,
     * `Jump Back In`, `Your Spotify Playlists`).
     */
    fun buildHomeShelves(
        playlists: List<SpotifyPlaylist>,
        topPickSongs: List<ShelfItem> = emptyList(),
    ): List<HomeShelf> {
        val personalMixes = playlists.filter(MixesDialEngine::isSpotifyPersonalMix)
        val personalIds = personalMixes.mapTo(HashSet()) { it.id }
        val nonMixPlaylists = playlists.filter { it.id !in personalIds }

        val liked = nonMixPlaylists.firstOrNull { it.id == SpotifyLibrary.LIKED_ID }
        val userPlaylists = nonMixPlaylists.filter { it.id != SpotifyLibrary.LIKED_ID }

        val jumpBackIn = buildList {
            liked?.let { add(MixesDialEngine.spotifyPlaylistToTile(it)) }
            userPlaylists.take(11).forEach { add(MixesDialEngine.spotifyPlaylistToTile(it)) }
        }
        val remainingPlaylists = userPlaylists.drop(11).map(MixesDialEngine::spotifyPlaylistToTile)

        return buildList {
            if (personalMixes.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Made For You",
                        subtitle = "Spotify",
                        items = personalMixes.map(MixesDialEngine::spotifyPlaylistToTile),
                    ),
                )
            }
            if (topPickSongs.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Top Picks from Spotify",
                        subtitle = "Based on your Liked Songs",
                        items = topPickSongs,
                    ),
                )
            }
            if (jumpBackIn.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Jump Back In",
                        subtitle = "From your Spotify library",
                        items = jumpBackIn,
                    ),
                )
            }
            if (remainingPlaylists.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Your Spotify Playlists",
                        subtitle = "",
                        items = remainingPlaylists,
                    ),
                )
            }
        }
    }

    /**
     * Fetches Spotify Home shelves (cached briefly to avoid rate limits).
     * Returns an empty list if Spotify isn't connected, is cooling down after a 429,
     * or returns no playlists, allowing callers to fall back cleanly to YouTube.
     */
    suspend fun homeShelves(resolveSongs: Boolean = true): List<HomeShelf> {
        if (!SpotifyLibrary.isConnected()) return emptyList()
        val now = System.currentTimeMillis()
        cachedHome?.takeIf { now < it.second }?.let { return it.first }
        if (SpotifyRateLimit.remainingCooldownMs(now) > 0L) return emptyList()

        val playlists = withTimeoutOrNull(HOME_TIMEOUT_MS) {
            runCatching { SpotifyLibrary.playlists() }.getOrDefault(emptyList())
        }.orEmpty()
        if (playlists.isEmpty()) return emptyList()

        // Keep top-picks matching inside its own timeout so slow/rate-limited
        // YouTube searches never discard the user's already-fetched playlists.
        val topPicks = if (resolveSongs && SpotifyRateLimit.remainingCooldownMs() == 0L) {
            withTimeoutOrNull(TOP_PICKS_TIMEOUT_MS) {
                val likedTracks = runCatching {
                    SpotifyLibrary.tracks(SpotifyLibrary.LIKED_ID)
                }.getOrDefault(emptyList())
                val picks = likedTracks
                    .asSequence()
                    .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
                    .distinctBy { normalizedTrackKey(it.title, it.artist) }
                    .take(TOP_PICKS_MATCH_LIMIT)
                    .toList()
                resolveTracksToSongs(picks).map { song ->
                    ShelfItem(
                        title = song.title,
                        subtitle = song.artist,
                        thumbnailUrl = song.thumbnailUrl,
                        videoId = song.videoId,
                        browseId = null,
                        isVideo = song.isVideo,
                        artistIds = song.artists.mapNotNull { it.browseId }.ifEmpty { listOfNotNull(song.artistId) },
                        durationText = song.durationText,
                    )
                }
            }.orEmpty()
        } else {
            emptyList()
        }
        val result = buildHomeShelves(playlists = playlists, topPickSongs = topPicks)

        if (result.isNotEmpty()) {
            cachedHome = result to (System.currentTimeMillis() + HOME_CACHE_TTL_MS)
        }
        return result
    }

    /**
     * Pure ranker for Spotify Autoplay candidates. Prioritizes tracks coming from playlists
     * that share the [seedSong]'s artist (or same-artist tracks), removes duplicates against
     * [existing] and [seedSong], and caps output at [limit].
     */
    fun rankAutoplayCandidates(
        playlistTracks: List<List<SpotifyTrack>>,
        existing: List<Song>,
        seedSong: Song,
        limit: Int,
    ): List<SpotifyTrack> {
        if (limit <= 0 || playlistTracks.isEmpty()) return emptyList()
        val seenKeys = HashSet<String>().apply {
            add(normalizedTrackKey(seedSong.title, seedSong.artist))
            existing.forEach { add(normalizedTrackKey(it.title, it.artist)) }
        }
        val seedArtists = seedSong.artist
            .split(',', '&', '•')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 2 }
            .toSet()

        fun matchesSeedArtist(track: SpotifyTrack): Boolean {
            if (seedArtists.isEmpty()) return false
            val hay = track.artist.lowercase(Locale.ROOT)
            return seedArtists.any { hay.contains(it) }
        }

        // Partition so playlists containing the seed artist are drained completely before
        // unrelated playlists (a skipped duplicate at index 0 shouldn't demote a matching playlist).
        val (matchingPlaylists, unrelatedPlaylists) = playlistTracks.partition { tracks ->
            tracks.any(::matchesSeedArtist)
        }

        val otherFromMatching = mutableListOf<SpotifyTrack>()
        val otherFromUnrelated = mutableListOf<SpotifyTrack>()
        val sameArtist = mutableListOf<SpotifyTrack>()

        fun drain(
            group: List<List<SpotifyTrack>>,
            otherBucket: MutableList<SpotifyTrack>,
        ) {
            val longest = group.maxOfOrNull { it.size } ?: 0
            for (idx in 0 until longest) {
                for (tracks in group) {
                    val track = tracks.getOrNull(idx) ?: continue
                    if (track.title.isBlank()) continue
                    val key = normalizedTrackKey(track.title, track.artist)
                    if (!seenKeys.add(key)) continue
                    if (matchesSeedArtist(track)) sameArtist += track else otherBucket += track
                }
            }
        }

        drain(matchingPlaylists, otherFromMatching)
        drain(unrelatedPlaylists, otherFromUnrelated)

        // Prioritize neighbor discoveries from matching-artist playlists, then other playlists,
        // and finally additional same-artist tracks so radio stays varied yet on-mood.
        return buildList {
            addAll(otherFromMatching)
            addAll(otherFromUnrelated)
            addAll(sameArtist)
        }.take(limit)
    }

    /**
     * Resolves Spotify-based Autoplay suggestions matched onto playable YouTube Music [Song]s.
     * Returns an empty list if Spotify is disconnected, rate-limited, or has no usable matches,
     * so [com.music.bitchord.playback.loadAutoplayTracksPage] falls back cleanly to YouTube.
     */
    suspend fun autoplayCandidates(
        existing: List<Song>,
        seedSong: Song,
        limit: Int,
    ): List<Song> {
        if (limit <= 0 || !SpotifyLibrary.isConnected()) return emptyList()
        if (SpotifyRateLimit.remainingCooldownMs() > 0L) return emptyList()

        return withTimeoutOrNull(AUTOPLAY_TIMEOUT_MS) {
            val playlists = runCatching { SpotifyLibrary.playlists() }.getOrElse { return@withTimeoutOrNull emptyList() }
            if (playlists.isEmpty()) return@withTimeoutOrNull emptyList()

            val personal = playlists.filter(MixesDialEngine::isSpotifyPersonalMix)
            val liked = playlists.firstOrNull { it.id == SpotifyLibrary.LIKED_ID }
            val pool = (personal + listOfNotNull(liked) + playlists.filter {
                it.id != SpotifyLibrary.LIKED_ID && it !in personal
            }).take(AUTOPLAY_PLAYLIST_SCAN_LIMIT)

            val trackLists = pool.map { playlist ->
                runCatching { SpotifyLibrary.tracks(playlist.id) }.getOrDefault(emptyList())
            }.filter { it.isNotEmpty() }

            if (trackLists.isEmpty()) return@withTimeoutOrNull emptyList()
            val ranked = rankAutoplayCandidates(
                playlistTracks = trackLists,
                existing = existing,
                seedSong = seedSong,
                limit = (limit + 2).coerceAtMost(12),
            )
            resolveTracksToSongs(ranked).take(limit)
        }.orEmpty()
    }

    private suspend fun resolveTracksToSongs(tracks: List<SpotifyTrack>): List<Song> = coroutineScope {
        if (tracks.isEmpty()) return@coroutineScope emptyList()
        val gate = Semaphore(MATCH_CONCURRENCY)
        tracks.map { track ->
            async {
                gate.withPermit {
                    val target = TrackMatcher.Target(
                        title = track.title,
                        artist = track.artist,
                        durationSec = (track.durationMs / 1000).takeIf { it > 0 },
                        album = track.album,
                    )
                    val query = TrackMatcher.queries(target).firstOrNull() ?: return@withPermit null
                    val candidates = YtMusicRepository.search(query, SearchFilter.SONGS)
                        .getOrNull()
                        ?.filterIsInstance<SearchResult.Track>()
                        ?.map { it.song }
                        .orEmpty()
                    TrackMatcher.best(candidates, target)
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.videoId }
    }

    private fun normalizedTrackKey(title: String, artist: String): String {
        val t = title.trim().lowercase(Locale.ROOT)
        val a = artist.substringBefore(',').trim().lowercase(Locale.ROOT)
        return "$t|$a"
    }
}
