package com.ozyern.exhale.playback.audio.bitperfect

import org.junit.Assert.assertEquals
import org.junit.Test

class BitPerfectSettingsTest {
    @Test
    fun `the old switch becomes Android's own mixer where there is one`() {
        assertEquals(BitPerfectMode.USB_ANDROID, BitPerfectSettings.modeOf(null, legacySwitch = true, sdk = 34))
        assertEquals(BitPerfectMode.OFF, BitPerfectSettings.modeOf(null, legacySwitch = true, sdk = 33))
        assertEquals(BitPerfectMode.OFF, BitPerfectSettings.modeOf("", legacySwitch = false, sdk = 35))
    }

    @Test
    fun `a chosen mode wins over the old switch`() {
        assertEquals(BitPerfectMode.OFF, BitPerfectSettings.modeOf("OFF", legacySwitch = true, sdk = 35))
        assertEquals(BitPerfectMode.USB_DIRECT, BitPerfectSettings.modeOf("USB_DIRECT", legacySwitch = false, sdk = 30))
    }
}
