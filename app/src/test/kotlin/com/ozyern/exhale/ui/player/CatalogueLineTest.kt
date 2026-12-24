package com.ozyern.exhale.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CatalogueLineTest {
    @Test
    fun onlyWhatIsKnownIsPrinted() {
        assertEquals("33⅓ RPM", catalogueLine(null, null, null))
        assertEquals("33⅓ RPM · STEREO · LOSSLESS · 16-BIT/44.1 KHZ FLAC", catalogueLine(2, "Lossless · 16-bit/44.1 kHz FLAC", null))
        assertEquals("33⅓ RPM · MONO · OPUS 128 KBPS", catalogueLine(1, "Opus 128 kbps", null))
        assertEquals("33⅓ RPM · 6 CHANNELS", catalogueLine(6, null, null))
    }

    @Test
    fun theSourceChipHasItsGlyph() {
        assertNotNull(com.ozyern.exhale.ui.component.sf("chevron.up.chevron.down"))
    }
}
