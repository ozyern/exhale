/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.EqualizerPresets
import com.ozyern.exhale.desktop.data.Settings
import com.ozyern.exhale.playback.CrossfadeEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class PeakGuardTest {

    private val bassBoost = listOf(8, 8, 6, 2, 0, 0, 0, 0, 0, 0)

    @Test
    fun exclusiveOutputGetsNoFiltersAtAll() {
        val settings = Settings(
            exclusiveAudio = true,
            equalizerEnabled = true,
            equalizerBands = bassBoost,
            skipSilence = true,
            eightD = true,
        )
        assertEquals("", AudioEffects.filterChain(settings, outputChannels = 2))
        assertEquals("", AudioEffects.filterChain(settings, outputChannels = 2, linearPhase = false))
    }

    @Test
    fun overlappingBandsGetTheirCombinedHeadroom() {
        val frequencies = EqualizerPresets.frequencies
        val neighbours = listOf(0, 0, 0, 6, 6, 0, 0, 0, 0, 0)
        val classic = PeakGuard.equalizerHeadroomDb(frequencies, neighbours, linearPhase = false)
        val linear = PeakGuard.equalizerHeadroomDb(frequencies, neighbours, linearPhase = true)
        println("two +6 dB neighbours: classic bands need %.2f dB, linear-phase %.2f dB".format(classic, linear))
        assertTrue(classic < -6.0)
        assertEquals(-6.0, linear, 0.0)
        assertEquals(0.0, PeakGuard.equalizerHeadroomDb(frequencies, List(10) { -3 }, linearPhase = false), 0.0)
    }

    @Test
    fun equalizerChainCarriesItsPreampCut() {
        val chain = AudioEffects.filterChain(Settings(equalizerEnabled = true, equalizerBands = bassBoost), outputChannels = 2)
        val cut = Regex("volume=(-[0-9.]+)dB").find(chain)?.groupValues?.get(1)?.toDouble()
        println("bass boost chain: $chain")
        assertTrue("cut $cut", cut != null && cut <= -8.0)
    }

    @Test
    fun limiterSitsUnderTheCeilingWithNoMakeUpGain() {
        val limiter = PeakGuard.limiter()
        val limitDb = 20 * log10(PeakGuard.limit())
        println("limiter: $limiter (%.2f dBFS sample peak)".format(limitDb))
        assertTrue(limitDb <= PeakGuard.CeilingDb)
        assertTrue(":level=0" in limiter)
        assertTrue(limiter.startsWith("@guard:"))
    }

    @Test
    fun twoFullScaleDecksMixedStayUnderTheCeiling() {
        // Each deck's limiter at its lowered level, both songs the same full-scale sine in phase: the worst case.
        val rate = 48_000
        val seconds = 6
        val ceiling = PeakGuard.limit(PeakGuard.FadeOverlap)
        val frames = rate * seconds
        var peak = 0.0
        for (n in 0 until frames) {
            val limited = (sin(2 * PI * 220 * n / rate)).coerceIn(-ceiling, ceiling)
            val progress = n.toFloat() / frames
            val room = CrossfadeEnvelope.headroom(progress)
            val mix = limited * CrossfadeEnvelope.outgoingGain(progress) * room + limited * CrossfadeEnvelope.incomingGain(progress) * room
            peak = maxOf(peak, abs(mix))
        }
        val peakDb = 20 * log10(peak)
        println("two 0 dBFS decks mixed: overlap %.3f, mix peak %.3f dBFS".format(PeakGuard.FadeOverlap, peakDb))
        assertTrue(peakDb <= PeakGuard.CeilingDb)
    }
}
