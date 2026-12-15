package com.music.bitchord.data.innertube

import com.metrolist.innertubex.models.response.PlayerResponse.StreamingData.Format
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InnerTubeXResolverTest {

    @Test
    fun parseSignatureTimestampSupportsFiveAndEightDigitValues() {
        assertEquals(20796, parseSignatureTimestamp("""{"STS":20796,"INNERTUBE_CLIENT_VERSION":"1.0"}"""))
        assertEquals(
            20796001,
            parseSignatureTimestamp("""{"STS":20796001,"VISITOR_DATA":"Cgtt"}"""),
        )
        assertEquals(
            20796001,
            parseSignatureTimestamp(
                """vis:Math.trunc(c.VIS),signatureTimestamp:20796001,autonavState:Cca(a.player.S())""",
            ),
        )
        assertNull(parseSignatureTimestamp("""signatureTimestamp:1234"""))
        assertNull(parseSignatureTimestamp("""signatureTimestamp:1234567890"""))
    }

    @Test
    fun isApprovedYouTubePlayerUrlAcceptsOnlyValidYouTubePlayerScripts() {
        assertTrue(
            isApprovedYouTubePlayerUrl(
                "https://www.youtube.com/s/player/6a2b8527/player_es6_tcl.vflset/en_GB/base.js",
            ),
        )
        assertFalse(isApprovedYouTubePlayerUrl("https://evil.example.com/s/player/6a2b8527/base.js"))
        assertFalse(isApprovedYouTubePlayerUrl("http://www.youtube.com/s/player/6a2b8527/base.js"))
        assertFalse(isApprovedYouTubePlayerUrl("https://www.youtube.com/watch?v=AqM2ov_Q64U"))
    }

    @Test
    fun appendQueryParamIfMissingAddsWithoutDuplicating() {
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?itag=251&pot=abc%20123#frag",
            appendQueryParamIfMissing(
                "https://rr1.googlevideo.com/videoplayback?itag=251#frag",
                "pot",
                "abc 123",
            ),
        )
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?itag=251&pot=existing",
            appendQueryParamIfMissing(
                "https://rr1.googlevideo.com/videoplayback?itag=251&pot=existing",
                "pot",
                "ignored",
            ),
        )
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?itag=251",
            appendQueryParamIfMissing(
                "https://rr1.googlevideo.com/videoplayback?itag=251",
                "pot",
                null,
            ),
        )
    }

    @Test
    fun pickFallbackAudioFormatRespectsQualityAndContainerAndPremium() {
        val opusLow = Format(itag = 249, url = "https://rr1.googlevideo.com/videoplayback?a=1", mimeType = "audio/webm; codecs=\"opus\"", bitrate = 52_000)
        val opusHigh = Format(itag = 251, url = "https://rr1.googlevideo.com/videoplayback?a=2", mimeType = "audio/webm; codecs=\"opus\"", bitrate = 148_000)
        val opusPremium = Format(itag = 774, url = "https://rr1.googlevideo.com/videoplayback?a=3", mimeType = "audio/webm; codecs=\"opus\"", bitrate = 258_000)
        val m4a = Format(itag = 140, url = "https://rr1.googlevideo.com/videoplayback?a=4", mimeType = "audio/mp4; codecs=\"mp4a.40.2\"", bitrate = 129_000)
        val formats = listOf(opusLow, opusHigh, opusPremium, m4a)

        assertEquals(249, pickFallbackAudioFormat(formats, maxKbps = 64, requireM4a = false, premiumOpus = false)?.itag)
        assertEquals(251, pickFallbackAudioFormat(formats, maxKbps = Int.MAX_VALUE, requireM4a = false, premiumOpus = false)?.itag)
        assertEquals(774, pickFallbackAudioFormat(formats, maxKbps = Int.MAX_VALUE, requireM4a = false, premiumOpus = true)?.itag)
        assertEquals(140, pickFallbackAudioFormat(formats, maxKbps = Int.MAX_VALUE, requireM4a = true, premiumOpus = false)?.itag)
    }
}
