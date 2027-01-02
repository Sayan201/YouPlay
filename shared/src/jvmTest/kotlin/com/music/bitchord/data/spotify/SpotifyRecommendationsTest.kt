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

import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpotifyRecommendationsTest {

    @Test
    fun `buildHomeShelves groups mixes, top picks, jump back in, and remaining playlists`() {
        val playlists = listOf(
            SpotifyPlaylist(SpotifyLibrary.LIKED_ID, "Liked Songs", null, "https://example.com/liked.png"),
            SpotifyPlaylist("mix1", "Daily Mix 1", "Spotify", "https://example.com/mix1.png"),
            SpotifyPlaylist("mix2", "Discover Weekly", "Spotify", "https://example.com/mix2.png"),
        ) + (1..13).map { i ->
            SpotifyPlaylist("pl$i", "Playlist $i", "User", "https://example.com/pl$i.png")
        }
        val topPick = ShelfItem(
            title = "Song A",
            subtitle = "Artist A",
            thumbnailUrl = null,
            videoId = "yt1",
            browseId = null,
        )

        val shelves = SpotifyRecommendations.buildHomeShelves(
            playlists = playlists,
            topPickSongs = listOf(topPick),
        )

        assertEquals(
            listOf("Made For You", "Top Picks from Spotify", "Jump Back In", "Your Spotify Playlists"),
            shelves.map { it.title },
        )
        assertEquals(2, shelves[0].items.size)
        assertTrue(shelves[0].items.all { it.browseId?.startsWith(SPOTIFY_PAGE_PREFIX) == true })
        assertEquals(listOf("yt1"), shelves[1].items.map { it.videoId })
        // Liked Songs + first 11 user playlists
        assertEquals(12, shelves[2].items.size)
        assertEquals(2, shelves[3].items.size)
    }

    @Test
    fun `rankAutoplayCandidates prioritizes matching artist playlist and deduplicates existing tracks`() {
        val seed = Song(videoId = "seed", title = "Song Seed", artist = "Karan Aujla", thumbnailUrl = null)
        val existing = listOf(
            Song(videoId = "ex1", title = "Already Played", artist = "Artist X", thumbnailUrl = null),
        )
        val unrelated = listOf(
            SpotifyTrack("t1", "Ambient Track", "Other Guy", null, 180_000, null),
        )
        val matchingPlaylist = listOf(
            SpotifyTrack("t2", "Song Seed", "Karan Aujla", null, 180_000, null), // duplicate of seed
            SpotifyTrack("t3", "Already Played", "Artist X", null, 180_000, null), // duplicate of existing
            SpotifyTrack("t4", "Neighbor Discovery", "Diljit Dosanjh", null, 190_000, null),
            SpotifyTrack("t5", "Same Artist Hit", "Karan Aujla, Ikky", null, 200_000, null),
        )

        val ranked = SpotifyRecommendations.rankAutoplayCandidates(
            playlistTracks = listOf(unrelated, matchingPlaylist),
            existing = existing,
            seedSong = seed,
            limit = 3,
        )

        assertEquals(listOf("t4", "t1", "t5"), ranked.map { it.id })
    }
}
