package com.music.bitchord.data.sources.lossless

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppleMusicLosslessTest {

    private fun fakeJwt(headerJson: String, expEpochSeconds: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val h = enc.encodeToString(headerJson.toByteArray(Charsets.UTF_8))
        val p = enc.encodeToString("""{"exp":$expEpochSeconds}""".toByteArray(Charsets.UTF_8))
        return "$h.$p.sig_part_123"
    }

    @Test
    fun extractsDevTokenFromIframeAndBothJwtHeaderOrders() {
        val jwt1 = fakeJwt("""{"alg":"ES256","typ":"JWT","kid":"WebPlayKid"}""", 1_800_000_000L)
        assertEquals(jwt1, LosslessProvider.AppleMusic.extractDevToken("""<iframe src="https://x/?devToken=$jwt1&a=1">"""))
        assertEquals(jwt1, LosslessProvider.AppleMusic.extractJwt("""var t="$jwt1";"""))

        val jwt2 = fakeJwt("""{"typ":"JWT","alg":"ES256","kid":"WebPlayKid"}""", 1_800_000_000L)
        assertEquals(jwt2, LosslessProvider.AppleMusic.extractJwt("""const tok='$jwt2'"""))

        assertNull(LosslessProvider.AppleMusic.extractDevToken("<html>no token here</html>"))
    }

    @Test
    fun computesTokenExpiryWithFiveMinuteMargin() {
        val expSec = 1_800_000_000L
        val jwt = fakeJwt("""{"alg":"ES256","typ":"JWT","kid":"WebPlayKid"}""", expSec)
        assertEquals(expSec * 1000L - 300_000L, LosslessProvider.AppleMusic.tokenExpiryMs(jwt, nowMs = 1_000L))

        val now = 5_000_000L
        assertEquals(now + 12L * 60L * 60L * 1000L, LosslessProvider.AppleMusic.tokenExpiryMs("invalid", nowMs = now))
    }

    @Test
    fun validatesAppleMediaUrlsStrictly() {
        assertTrue(
            LosslessProvider.AppleMusic.isValidAppleMediaUrl(
                "https://api.zarz.moe/v2/media/app/AbCdEf0123456789_-ab?token=abc.def-123",
            ),
        )
        assertTrue(
            LosslessProvider.AppleMusic.isValidAppleMediaUrl(
                "https://media.zarz.moe/m/${"a1b2c3".repeat(8)}?token=tok_1.2",
            ),
        )
        assertFalse(LosslessProvider.AppleMusic.isValidAppleMediaUrl("http://api.zarz.moe/v2/media/app/AbCdEf0123456789?token=x"))
        assertFalse(LosslessProvider.AppleMusic.isValidAppleMediaUrl("https://evil.example/v2/media/app/AbCdEf0123456789?token=x"))
        assertFalse(LosslessProvider.AppleMusic.isValidAppleMediaUrl("https://media.zarz.moe/m/${"a1b2c3".repeat(8)}"))
    }

    @Test
    fun buildsAppleTrackUrlWithDirectPreference() {
        assertEquals(
            "https://music.apple.com/in/album/test/1?i=123",
            LosslessProvider.AppleMusic.appleTrackUrl("123", "https://music.apple.com/in/album/test/1?i=123"),
        )
        assertEquals(
            "https://music.apple.com/us/song/123",
            LosslessProvider.AppleMusic.appleTrackUrl("123", null),
        )
    }

    @Test
    fun registersAppleMusicProviderInAllList() {
        assertEquals(LosslessProvider.AppleMusic, LosslessProvider.byId("apple"))
        assertTrue(LosslessProvider.AppleMusic in LosslessProvider.all)
    }
}
