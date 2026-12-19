package com.ozyern.exhale.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialCopiesTest {
    @Test
    fun `only a known different length is another file`() {
        assertTrue(isForeignPart(storedLength = 3_000, nextLength = 4_000))
        assertFalse(isForeignPart(storedLength = 3_000, nextLength = 3_000))
        assertFalse(isForeignPart(storedLength = -1, nextLength = 4_000))
        assertFalse(isForeignPart(storedLength = 3_000, nextLength = null))
    }
}
