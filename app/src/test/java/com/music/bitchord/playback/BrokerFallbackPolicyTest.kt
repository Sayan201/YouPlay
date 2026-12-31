package com.music.bitchord.playback

import com.music.bitchord.data.sources.SourceResolver
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokerFallbackPolicyTest {

    @Test
    fun fatalBrokerHttpStatus_failsFastForNonYouTubeErrors() {
        val host = "lossless-extension.example.workers.dev"

        assertTrue(PlaybackService.isFatalBrokerHttpStatus(host, 404, errorCount = 1))
        assertTrue(PlaybackService.isFatalBrokerHttpStatus(host, 410, errorCount = 1))

        assertFalse(PlaybackService.isFatalBrokerHttpStatus(host, 502, errorCount = 1))
        assertTrue(PlaybackService.isFatalBrokerHttpStatus(host, 502, errorCount = 2))

        assertFalse(PlaybackService.isFatalBrokerHttpStatus(host, 503, errorCount = 1))
        assertTrue(PlaybackService.isFatalBrokerHttpStatus(host, 503, errorCount = 2))

        assertFalse(PlaybackService.isFatalBrokerHttpStatus(host, 504, errorCount = 1))
        assertTrue(PlaybackService.isFatalBrokerHttpStatus(host, 504, errorCount = 2))

        assertFalse(PlaybackService.isFatalBrokerHttpStatus(host, 500, errorCount = 3))
        assertFalse(PlaybackService.isFatalBrokerHttpStatus(host, 429, errorCount = 3))
    }

    @Test
    fun fatalBrokerHttpStatus_ignoresYouTubeHosts() {
        assertFalse(PlaybackService.isFatalBrokerHttpStatus("rr1---sn-abc.googlevideo.com", 404, errorCount = 1))
        assertFalse(PlaybackService.isFatalBrokerHttpStatus("googlevideo.com", 502, errorCount = 5))
        assertFalse(PlaybackService.isFatalBrokerHttpStatus("rr2.googlevideo.com", 503, errorCount = 5))
    }

    @Test
    fun readAheadAbort_matchesNonYouTubeFatalCodesOnly() {
        val host = "lossless-extension.example.workers.dev"

        assertTrue(AudioCache.shouldAbortReadAheadHttp(host, 404))
        assertTrue(AudioCache.shouldAbortReadAheadHttp(host, 410))
        assertTrue(AudioCache.shouldAbortReadAheadHttp(host, 502))
        assertTrue(AudioCache.shouldAbortReadAheadHttp(host, 503))
        assertTrue(AudioCache.shouldAbortReadAheadHttp(host, 504))

        assertFalse(AudioCache.shouldAbortReadAheadHttp(host, 500))
        assertFalse(AudioCache.shouldAbortReadAheadHttp("rr1.googlevideo.com", 502))
    }

    @Test
    fun gatewayCooldown_triggersAfterRepeatedFailuresAndExpiresOrResets() {
        var now = 1_000L
        val cooldown = SourceResolver.GatewayCooldown(
            clockMs = { now },
            failureThreshold = 2,
            failureWindowMs = 60_000L,
            cooldownMs = 120_000L,
        )

        assertFalse(cooldown.recordFailure("addon-1"))
        assertFalse(cooldown.isCoolingDown("addon-1"))

        // Second failure within window triggers cooldown.
        now += 500L
        assertTrue(cooldown.recordFailure("addon-1"))
        assertTrue(cooldown.isCoolingDown("addon-1"))

        // Still cooling down before expiry.
        now += 119_999L
        assertTrue(cooldown.isCoolingDown("addon-1"))

        // Expires once cooldown passes.
        now += 1L
        assertFalse(cooldown.isCoolingDown("addon-1"))

        // Success clears strikes before threshold.
        assertFalse(cooldown.recordFailure("addon-2"))
        cooldown.recordSuccess("addon-2")
        assertFalse(cooldown.recordFailure("addon-2"))
        assertFalse(cooldown.isCoolingDown("addon-2"))
    }
}
