package com.music.bitchord.playback

import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.entryIdentityAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoMixVisualFeedTest {
    private val outgoing = QueueEntryIdentity("a", null, 0)
    private val incoming = QueueEntryIdentity("b", null, 0)
    private val visual = AutoMixVisualState(
        1L,
        AutoMixVisualTrack(outgoing, 0, null),
        AutoMixVisualTrack(incoming, 1, null),
    )

    @Test
    fun revealProgressMovesBetweenControllerSamplesButIsCappedAhead() {
        val sampled = visual.copy(
            phase = AutoMixVisualPhase.MIXING,
            audioSeconds = 1.0,
            artworkWindow = AutoMixArtworkWindow(0.0, 2.0),
            artworkProgress = 0.5f,
            sampledAtNanos = 1_000_000_000L,
        )
        assertEquals(0.5f, sampled.artworkProgressAt(1_000_000_000L))
        assertEquals(0.505f, sampled.artworkProgressAt(1_010_000_000L), 1e-4f)
        val capped = 0.5f + (AutoMixArtworkTuning.MAX_PROGRESS_EXTRAPOLATION_SECONDS / 2.0).toFloat()
        assertEquals(capped, sampled.artworkProgressAt(5_000_000_000L), 1e-4f)
        assertEquals(0.5f, sampled.artworkProgressAt(500_000_000L))
        assertEquals(0.5f, sampled.copy(phase = AutoMixVisualPhase.CANCELLED).artworkProgressAt(1_010_000_000L))
    }

    @Test
    fun skippingOntoTheMixShortensThePrepareLeadInsteadOfDroppingTheDissolve() {
        val t = AutoMixArtworkTuning
        val settled = requireNotNull(t.windowAfter(10.0, 20.0, preparedForSeconds = 5.0))
        assertEquals(10.0 + t.START_LAG_AFTER_SWAP, settled.startSeconds, 1e-9)
        assertEquals(t.WINDOW_SECONDS, settled.endSeconds - settled.startSeconds, 1e-9)
        val lead = requireNotNull(t.windowAfter(10.0, 20.0, preparedForSeconds = 0.0))
        assertEquals(10.0 + t.MIN_PREPARE_LEAD_SECONDS, lead.startSeconds, 1e-9)
        val skipped = requireNotNull(t.windowAfter(10.0, 11.5, preparedForSeconds = 0.0))
        assertEquals(11.5, skipped.endSeconds, 1e-9)
        assertEquals(t.MIN_WINDOW_SECONDS, skipped.endSeconds - skipped.startSeconds, 1e-9)
        assertTrue(skipped.startSeconds >= 10.0)
        assertNull(t.windowAfter(10.0, 10.0 + t.MIN_WINDOW_SECONDS - 0.01, preparedForSeconds = 0.0))
    }

    @Test
    fun feedRunsArmMixSwapAdvanceComplete() {
        val feed = AutoMixVisualFeed
        val id = feed.arm(visual.outgoing, visual.incoming)
        assertEquals(AutoMixVisualPhase.ARMED, feed.state.value?.phase)
        feed.start(id, 0.0)
        assertTrue(feed.state.value!!.mixActive)
        feed.swap(id, 4.0, 8.0)
        val window = assertNotNull(feed.state.value?.artworkWindow)
        assertTrue(window.startSeconds >= 4.0 && window.endSeconds <= 8.0)
        feed.advance(id, (window.startSeconds + window.endSeconds) / 2, 8.0)
        assertEquals(0.5f, feed.state.value!!.artworkProgress, 1e-3f)
        feed.advance(id, window.startSeconds, 8.0)
        assertEquals(0.5f, feed.state.value!!.artworkProgress, 1e-3f)
        feed.advance(id, 8.0, 8.0)
        feed.complete(id)
        assertEquals(AutoMixVisualPhase.COMPLETED, feed.state.value?.phase)
        feed.cancel(id)
        assertEquals(AutoMixVisualPhase.COMPLETED, feed.state.value?.phase)
    }

    @Test
    fun completingBeforeTheSwapCancelsAndStaleIdsAreIgnored() {
        val feed = AutoMixVisualFeed
        val first = feed.arm(visual.outgoing, visual.incoming)
        val second = feed.arm(visual.incoming, visual.outgoing)
        feed.start(first, 0.0)
        assertEquals(AutoMixVisualPhase.ARMED, feed.state.value?.phase)
        feed.start(second, 0.0)
        feed.complete(second)
        assertEquals(AutoMixVisualPhase.CANCELLED, feed.state.value?.phase)
        assertNull(feed.state.value?.artworkWindow)
    }

    @Test
    fun repeatedEntriesAreToldApartByOccurrence() {
        fun song(id: String) = Song(videoId = id, title = id, artist = "", thumbnailUrl = null)
        val queue = listOf(song("a"), song("b"), song("a"))
        val first = assertNotNull(queue.entryIdentityAt(0))
        val second = assertNotNull(queue.entryIdentityAt(2))
        assertNotEquals(first, second)
        assertEquals(0, first.occurrence)
        assertEquals(1, second.occurrence)
    }
}
