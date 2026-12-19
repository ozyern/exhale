package com.ozyern.exhale.desktop.player

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamHardeningTest {
    @Test
    fun `a slow client is overtaken and called off`() = runBlocking {
        val calledOff = AtomicBoolean()
        val won = StreamResolver.firstToAnswer(listOf("slow", "quick"), slowStartMs = 30) { client ->
            if (client == "slow") {
                try {
                    awaitCancellation()
                } catch (e: CancellationException) {
                    calledOff.set(true)
                    throw e
                }
            }
            "stream"
        }
        assertEquals("quick" to "stream", won)
        assertTrue(calledOff.get())
    }

    @Test
    fun `a client that answers in time is the only one asked`() = runBlocking {
        val asked = mutableListOf<String>()
        val won = StreamResolver.firstToAnswer(listOf("a", "b"), slowStartMs = 500) { asked += it; delay(10); it }
        assertEquals("a" to "a", won)
        assertEquals(listOf("a"), asked)
    }

    @Test
    fun `everyone is asked before giving up`() = runBlocking {
        val asked = mutableListOf<Int>()
        assertNull(StreamResolver.firstToAnswer(listOf(1, 2, 3, 4), slowStartMs = 500) { asked += it; null })
        assertEquals(listOf(1, 2, 3, 4), asked)
    }

    @Test
    fun `an address says when it runs out`() {
        assertEquals(1_900_000_000_000, StreamResolver.expiryOf("https://r1.googlevideo.com/videoplayback?expire=1900000000&ip=1.2.3.4"))
        assertEquals(1_900_000_000_000, StreamResolver.expiryOf("https://r1.googlevideo.com/videoplayback/expire/1900000000/itag/251"))
        assertNull(StreamResolver.expiryOf("C:/Music/song.flac"))
    }

    @Test
    fun `only addresses signed for IPv6 count as refused for it`() {
        assertTrue(IpFamily.isSignedForIpv6("https://x/videoplayback?ip=2401%3A4900%3A1&id=1"))
        assertFalse(IpFamily.isSignedForIpv6("https://x/videoplayback?id=1&ip=49.36.1.2"))
    }

    @Test
    fun `nothing private reaches the log`() {
        val line = StreamLog.scrub(
            "GET https://r1---sn.googlevideo.com/videoplayback?ip=49.36.1.2&sig=abc failed; cookie: SAPISID=s3cret; someone@example.com " +
                "at C:\\Users\\someone\\Music from 2401:4900:1c5a:1:2:3:4:5 or 192.168.1.7",
        )
        listOf("sig=abc", "49.36", "s3cret", "someone", "2401", "192.168").forEach { assertFalse("$it in $line", it in line) }
        assertTrue("googlevideo.com" in line)
    }
}
