package com.ozyern.exhale.utils

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StreamRaceTest {
    @Test
    fun `a quick first client is the only one asked`() = runTest {
        val asked = mutableListOf<Int>()
        val won = raceInOrder(listOf(1, 2, 3), { 900 }) { asked += it; delay(200); "client $it" }
        assertEquals("client 1", won)
        assertEquals(listOf(1), asked)
    }

    @Test
    fun `a slow client is joined by the next and cancelled when beaten`() = runTest {
        var cancelled = false
        val won = raceInOrder(listOf(1, 2), { 900 }) {
            if (it == 1) try { awaitCancellation() } finally { cancelled = true } else { delay(100); "client $it" }
        }
        assertEquals("client 2", won)
        assertTrue(cancelled)
        assertEquals(1000L, currentTime)
    }

    @Test
    fun `a refusal makes room at once`() = runTest {
        val won = raceInOrder(listOf(1, 2), { 900 }) { delay(50); if (it == 1) null else "client $it" }
        assertEquals("client 2", won)
        assertEquals(100L, currentTime)
    }

    @Test
    fun `no answer from anyone is no answer`() = runTest {
        assertNull(raceInOrder(listOf(1, 2, 3, 4, 5), { 900 }) { null as String? })
    }
}
