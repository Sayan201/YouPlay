package com.music.bitchord

import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.playback.MusicLink
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioIntentTest {

    @Test
    fun acceptsAudioContentAndFileIntents() {
        assertTrue(MusicLink.isLocalAudioIntent("content", "audio/mp4", "12345"))
        assertTrue(MusicLink.isLocalAudioIntent("content", "audio/alac; codecs=alac", "12345"))
        assertTrue(MusicLink.isLocalAudioIntent("file", "audio/x-m4a", "Straight Up.m4a"))
        assertTrue(MusicLink.isLocalAudioIntent("content", "application/x-flac", "track"))
        assertTrue(MusicLink.isLocalAudioIntent("content", "application/ogg", "track"))
        assertTrue(MusicLink.isLocalAudioIntent("content", "application/itunes", "track"))
    }

    @Test
    fun acceptsAmbiguousMimeWhenAudioExtensionMatches() {
        assertTrue(
            MusicLink.isLocalAudioIntent(
                "file",
                "application/octet-stream",
                "Straight Up - Karan Aujla, Mxrci.m4a",
            ),
        )
        assertTrue(MusicLink.isLocalAudioIntent("content", null, "song.flac"))
        assertTrue(MusicLink.isLocalAudioIntent("content", "*/*", "song.dsf"))
    }

    @Test
    fun rejectsNonLocalOrNonAudioIntents() {
        assertFalse(MusicLink.isLocalAudioIntent("https", "audio/mpeg", "song.mp3"))
        assertFalse(MusicLink.isLocalAudioIntent("content", "image/jpeg", "cover.jpg"))
        assertFalse(MusicLink.isLocalAudioIntent("file", "application/octet-stream", "archive.zip"))
        assertFalse(MusicLink.isLocalAudioIntent("content", "video/mp4", "clip.mp4"))
        assertFalse(MusicLink.isLocalAudioIntent("content", null, "12345"))
    }

    @Test
    fun fallbackAudioCandidateKeepsAlacAndRejectsVideos() {
        assertTrue(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "Straight Up - Karan Aujla, Mxrci.m4a",
                mimeType = "audio/mp4",
                isVideoMediaType = false,
            ),
        )
        assertTrue(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "Track.m4a",
                mimeType = null,
                isVideoMediaType = false,
            ),
        )
        assertTrue(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "Song.flac",
                mimeType = "application/octet-stream",
                isVideoMediaType = false,
            ),
        )
        assertFalse(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "clip.webm",
                mimeType = "video/webm",
                isVideoMediaType = true,
            ),
        )
        assertFalse(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "renamed.m4a",
                mimeType = "video/mp4",
                isVideoMediaType = false,
            ),
        )
        assertFalse(
            LocalMediaRepository.isFallbackAudioCandidate(
                displayName = "notes.txt",
                mimeType = "text/plain",
                isVideoMediaType = false,
            ),
        )
    }
}
