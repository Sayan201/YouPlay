package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.autoplayQueueNeedsRefresh
import com.music.bitchord.playback.splitAutoplayBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoplayFallbackTest {
    @Test
    fun `enabled autoplay refreshes when current track has no queue after it`() {
        assertTrue(
            autoplayQueueNeedsRefresh(
                enabled = true,
                repeatAll = false,
                currentIndex = 2,
                itemCount = 3,
                loadInProgress = false,
            ),
        )
    }

    @Test
    fun `an existing queue or active load does not start a duplicate refresh`() {
        assertFalse(autoplayQueueNeedsRefresh(true, false, 1, 3, false))
        assertFalse(autoplayQueueNeedsRefresh(true, false, 2, 3, true))
    }

    @Test
    fun `disabled autoplay repeat all and a missing current track do not refresh`() {
        assertFalse(autoplayQueueNeedsRefresh(false, false, 0, 1, false))
        assertFalse(autoplayQueueNeedsRefresh(true, true, 0, 1, false))
        assertFalse(autoplayQueueNeedsRefresh(true, false, -1, 0, false))
    }

    @Test
    fun `splitAutoplayBatch in ytm mode buffers remainder for sequential drain`() {
        val seed = Song(videoId = "seed", title = "Seed", artist = "Artist", thumbnailUrl = null)
        val candidates = (1..15).map { idx ->
            Song(
                videoId = "v$idx",
                title = "Track $idx",
                artist = "Same Artist",
                thumbnailUrl = null,
                isVideo = idx % 2 == 0,
            )
        }
        val (head, remainder) = splitAutoplayBatch(
            existing = listOf(seed),
            candidates = candidates,
            limit = 10,
            useYtmAlgorithm = true,
        )
        assertEquals((1..10).map { "v$it" }, head.map { it.videoId })
        assertEquals((11..15).map { "v$it" }, remainder.map { it.videoId })

        val (nextOne, nextRemainder) = splitAutoplayBatch(
            existing = listOf(seed) + head,
            candidates = remainder,
            limit = 1,
            useYtmAlgorithm = true,
        )
        assertEquals(listOf("v11"), nextOne.map { it.videoId })
        assertEquals((12..15).map { "v$it" }, nextRemainder.map { it.videoId })
    }
}
