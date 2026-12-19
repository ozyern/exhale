package com.ozyern.exhale.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BluetoothCodecsTest {
    @Test
    fun `AAC with LDAC on offer is worth a hint`() =
        assertEquals("LDAC", BluetoothCodecs("AAC", listOf("SBC", "AAC", "aptX HD", "LDAC")).better)

    @Test
    fun `a high-resolution codec in use is left alone`() {
        assertNull(BluetoothCodecs("LHDC V5", listOf("AAC", "LDAC", "LHDC V5")).better)
        assertNull(BluetoothCodecs("aptX Lossless", listOf("LDAC")).better)
    }

    @Test
    fun `nothing better means no hint`() = assertNull(BluetoothCodecs("AAC", listOf("SBC", "AAC")).better)
}
