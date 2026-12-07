/*
 * Exhale (2026, ozyern, GPL-3.0).
 */

package com.ozyern.exhale.extensions

import com.ozyern.exhale.constants.CanvasSource
import com.ozyern.exhale.constants.LyricsAnimationStyle
import com.ozyern.exhale.constants.PlayerBackgroundStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings saved under a constant's old name still load after the rename. */
class LegacyEnumNamesTest {

    @Test
    fun `the studio styles load from their earlier names`() {
        assertEquals(PlayerBackgroundStyle.STUDIO, "APPLE_MUSIC".toEnum(PlayerBackgroundStyle.DEFAULT))
        assertEquals(LyricsAnimationStyle.STUDIO, "APPLE".toEnum(LyricsAnimationStyle.STANDARD))
        assertEquals(LyricsAnimationStyle.STUDIO_V2, "APPLE_V2".toEnum(LyricsAnimationStyle.STANDARD))
    }

    @Test
    fun `a constant that still exists is never aliased`() {
        // The canvas source is the real service and kept its name.
        assertEquals(CanvasSource.APPLE_MUSIC, "APPLE_MUSIC".toEnum(CanvasSource.AUTO))
    }

    @Test
    fun `unknown and missing names fall back to the default`() {
        assertEquals(PlayerBackgroundStyle.DEFAULT, "NOPE".toEnum(PlayerBackgroundStyle.DEFAULT))
        assertEquals(PlayerBackgroundStyle.DEFAULT, null.toEnum(PlayerBackgroundStyle.DEFAULT))
    }
}
