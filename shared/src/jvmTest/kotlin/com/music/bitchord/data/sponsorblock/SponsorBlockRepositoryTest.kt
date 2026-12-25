package com.music.bitchord.data.sponsorblock

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SponsorBlockRepositoryTest {
    @Before
    fun resetCache() {
        SponsorBlockRepository.clearCacheForTest()
    }

    @Test
    fun skipModeFromStorageDefaultsToAutoSkip() {
        assertEquals(SponsorBlockSkipMode.AUTO_SKIP, SponsorBlockSkipMode.fromStorage(null))
        assertEquals(SponsorBlockSkipMode.AUTO_SKIP, SponsorBlockSkipMode.fromStorage(""))
        assertEquals(SponsorBlockSkipMode.AUTO_SKIP, SponsorBlockSkipMode.fromStorage("unknown"))
        assertEquals(SponsorBlockSkipMode.AUTO_SKIP, SponsorBlockSkipMode.fromStorage("AUTO_SKIP"))
        assertEquals(SponsorBlockSkipMode.MANUAL_SKIP, SponsorBlockSkipMode.fromStorage("MANUAL_SKIP"))
        assertEquals(SponsorBlockSkipMode.MANUAL_SKIP, SponsorBlockSkipMode.fromStorage("manual_skip"))
    }

    @Test
    fun storageRoundTripPreservesCategoriesDeterministically() {
        val input = setOf(SponsorBlockCategory.OUTRO, SponsorBlockCategory.SPONSOR, SponsorBlockCategory.MUSIC_OFFTOPIC)
        val encoded = SponsorBlockCategory.toStorageString(input)
        val decoded = SponsorBlockCategory.parseStorageSet(encoded)
        assertEquals(input, decoded)
        assertEquals(emptySet<SponsorBlockCategory>(), SponsorBlockCategory.parseStorageSet(""))
        assertEquals(
            setOf(SponsorBlockCategory.MUSIC_OFFTOPIC, SponsorBlockCategory.INTRO),
            SponsorBlockCategory.parseStorageSet("music_offtopic,INTRO,unknown_value"),
        )
    }

    @Test
    fun validYouTubeIdsOnlyAcceptElevenUrlSafeChars() {
        assertTrue(SponsorBlockRepository.isValidYouTubeVideoId("dQw4w9WgXcQ"))
        assertTrue(SponsorBlockRepository.isValidYouTubeVideoId("AqM2ov_Q64U"))
        assertFalse(SponsorBlockRepository.isValidYouTubeVideoId("local:123"))
        assertFalse(SponsorBlockRepository.isValidYouTubeVideoId("content://media/external/audio/1"))
        assertFalse(SponsorBlockRepository.isValidYouTubeVideoId("short"))
    }

    @Test
    fun sha256PrefixUsesFourLowercaseHexChars() {
        val prefix = SponsorBlockRepository.sha256Hex("dQw4w9WgXcQ").take(4)
        assertEquals(4, prefix.length)
        assertTrue(prefix.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun parsesPrefixPayloadAndFiltersShortOrUnsupportedSegments() {
        val json = """
            [
              {
                "videoID": "dQw4w9WgXcQ",
                "segments": [
                  {"segment": [0.0, 12.5], "UUID": "uuid-1", "category": "music_offtopic", "actionType": "skip"},
                  {"segment": [20.0, 20.1], "UUID": "uuid-short", "category": "sponsor", "actionType": "skip"},
                  {"segment": [30.0, 45.0], "UUID": "uuid-mute", "category": "sponsor", "actionType": "mute"},
                  {"segment": [50.0, 75.25], "UUID": "uuid-2", "category": "outro", "actionType": "skip"}
                ]
              }
            ]
        """.trimIndent()
        val parsed = SponsorBlockRepository.parsePrefixResponse(json)
        val segments = parsed["dQw4w9WgXcQ"].orEmpty()
        assertEquals(2, segments.size)
        assertEquals("uuid-1", segments[0].uuid)
        assertEquals(SponsorBlockCategory.MUSIC_OFFTOPIC, segments[0].category)
        assertEquals(0L, segments[0].startMs)
        assertEquals(12_500L, segments[0].endMs)
        assertEquals("uuid-2", segments[1].uuid)
        assertEquals(SponsorBlockCategory.OUTRO, segments[1].category)
        assertEquals(50_000L, segments[1].startMs)
        assertEquals(75_250L, segments[1].endMs)
    }

    @Test
    fun segmentsForCachesNotFoundAndRetriesAfterTransientFailure() = runBlocking {
        var calls = 0
        val first = SponsorBlockRepository.segmentsFor("dQw4w9WgXcQ") {
            calls++
            SponsorBlockRepository.FetchOutcome.Failure
        }
        assertEquals(emptyList<SponsorSegment>(), first)
        assertNull(SponsorBlockRepository.cachedSegments("dQw4w9WgXcQ"))

        val second = SponsorBlockRepository.segmentsFor("dQw4w9WgXcQ") {
            calls++
            SponsorBlockRepository.FetchOutcome.NotFound
        }
        assertEquals(emptyList<SponsorSegment>(), second)
        assertNotNull(SponsorBlockRepository.cachedSegments("dQw4w9WgXcQ"))

        val third = SponsorBlockRepository.segmentsFor("dQw4w9WgXcQ") {
            calls++
            SponsorBlockRepository.FetchOutcome.Failure
        }
        assertEquals(emptyList<SponsorSegment>(), third)
        assertEquals(2, calls)
    }

    @Test
    fun findSkipMatchCoalescesAdjacentEnabledSegmentsAndRespectsSuppressedAndEndMargin() {
        val segments = listOf(
            SponsorSegment("s1", SponsorBlockCategory.INTRO, 0L, 10_000L),
            SponsorSegment("s2", SponsorBlockCategory.SPONSOR, 10_100L, 25_000L),
            SponsorSegment("s3", SponsorBlockCategory.OUTRO, 180_000L, 200_000L),
        )
        val enabled = setOf(SponsorBlockCategory.INTRO, SponsorBlockCategory.SPONSOR, SponsorBlockCategory.OUTRO)

        val introSkip = SponsorBlockRepository.findSkipMatch(
            segments = segments,
            enabledCategories = enabled,
            positionMs = 500L,
            suppressedUuids = emptySet(),
            durationMs = 200_000L,
        )
        assertNotNull(introSkip)
        assertEquals("s1", introSkip!!.segment.uuid)
        assertEquals(listOf("s1", "s2"), introSkip.skippedUuids)
        assertEquals(25_000L, introSkip.targetMs)
        assertFalse(introSkip.reachesEnd)

        val suppressed = SponsorBlockRepository.findSkipMatch(
            segments = segments,
            enabledCategories = enabled,
            positionMs = 500L,
            suppressedUuids = setOf("s1"),
            durationMs = 200_000L,
        )
        assertNull(suppressed)

        val outroSkip = SponsorBlockRepository.findSkipMatch(
            segments = segments,
            enabledCategories = enabled,
            positionMs = 180_200L,
            suppressedUuids = emptySet(),
            durationMs = 200_000L,
        )
        assertNotNull(outroSkip)
        assertTrue(outroSkip!!.reachesEnd)
        assertEquals(199_900L, outroSkip.targetMs)
    }
}
