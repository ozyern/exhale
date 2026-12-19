package com.ozyern.exhale.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogScrubberTest {
    @Test
    fun `a signed address keeps only its host and path`() {
        assertEquals(
            "refused https://r4---sn.googlevideo.com/videoplayback?[removed] (403)",
            LogScrubber.scrub("refused https://r4---sn.googlevideo.com/videoplayback?expire=1&ip=2a02::1&sig=AOq0 (403)"),
        )
    }

    @Test
    fun `credentials and addresses go, the rest stays`() {
        val log = LogScrubber.scrub("Cookie: SAPISID=abc; HSID=def\naccess_token=\"ya29.secret\" for someone@example.com itag 774")
        listOf("abc", "def", "ya29", "someone").forEach { assertFalse(it, log.contains(it)) }
        assertTrue(log.contains("itag 774"))
    }

    @Test
    fun `an address signed over IPv6 is told apart`() {
        assertTrue(IpFamilyMemory.isSignedForIpv6("https://x/videoplayback?a=1&ip=2a02%3A1%3A%3A2&b=2"))
        assertFalse(IpFamilyMemory.isSignedForIpv6("https://x/videoplayback?ip=82.1.2.3"))
    }
}
