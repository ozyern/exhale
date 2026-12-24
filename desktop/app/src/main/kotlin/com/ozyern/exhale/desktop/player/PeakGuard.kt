/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.playback.CrossfadeEnvelope
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh

/**
 * Keeps the shared-mode stream clean at full volume: the equalizer's pre-amp cut, and a lookahead limiter
 * as the very last filter, so nothing reaches Windows' mixer above the ceiling. Exclusive output gets
 * neither (see [AudioEffects.filterChain]): there the samples go to the device as decoded.
 */
object PeakGuard {
    /** The ceiling, in dB true peak. */
    const val CeilingDb = -1.0

    /**
     * The limiter reads sample peaks; music's peaks between samples rarely sit more than a few tenths
     * of a dB above them once the limiter has rounded the loudest off, so it aims this far under.
     */
    const val InterSampleMarginDb = 0.5

    /** The most two decks' levels add up to in a mix: equal-power curves with their headroom, halfway. */
    val FadeOverlap: Double =
        ((CrossfadeEnvelope.incomingGain(0.5f) + CrossfadeEnvelope.outgoingGain(0.5f)) * CrossfadeEnvelope.headroom(0.5f)).toDouble()

    /** The limiter's level for a deck playing alongside others whose levels sum to [overlap]. */
    fun limit(overlap: Double = 1.0): Double =
        10.0.pow((CeilingDb - InterSampleMarginDb) / 20.0) / overlap.coerceAtLeast(1.0)

    /**
     * The limiter, labelled so a mix can lower it in place. A 2 ms lookahead, release that lengthens
     * on sustained reduction, and no make-up gain: below the limit it multiplies by exactly one.
     */
    fun limiter(overlap: Double = 1.0): String =
        "@guard:lavfi=[alimiter=limit=${format(limit(overlap))}:attack=2:release=80:asc=1:asc_level=0.5:level=0:latency=1]"

    fun format(value: Double): String = String.format(Locale.US, "%.5f", value)

    /**
     * The pre-amp cut that keeps the equalizer itself from clipping: the highest point of its response.
     * The linear-phase curve is drawn through the band gains, so it peaks at the highest of them. The
     * classic octave-wide band filters overlap, and two raised neighbours lift the frequencies between
     * them above either one, so their combined response is worked out.
     */
    fun equalizerHeadroomDb(frequencies: List<Int>, gains: List<Int>, linearPhase: Boolean, sampleRate: Int = 48_000): Double {
        val highestBand = gains.maxOrNull()?.toDouble() ?: 0.0
        val peak = if (linearPhase) highestBand else maxOf(highestBand, octaveBandsPeakDb(frequencies, gains, sampleRate))
        return if (peak > 0.0) -peak else 0.0
    }

    private fun octaveBandsPeakDb(frequencies: List<Int>, gains: List<Int>, sampleRate: Int): Double {
        val sections = frequencies.indices
            .filter { gains.getOrElse(it) { 0 } != 0 && frequencies[it] < sampleRate / 2 }
            .map { peaking(frequencies[it].toDouble(), gains[it].toDouble(), sampleRate) }
        if (sections.isEmpty()) return 0.0
        val low = ln(20.0)
        val high = ln(sampleRate / 2.0 * 0.99)
        val probes = (0..400).map { exp(low + (high - low) * it / 400) } + frequencies.map { it.toDouble() }
        return probes.maxOf { frequency -> sections.sumOf { it(frequency) } }
    }

    // ffmpeg's `equalizer` band, width in octaves: the RBJ peaking filter with bandwidth set in octaves.
    private fun peaking(centre: Double, gainDb: Double, sampleRate: Int): (Double) -> Double {
        val w0 = 2 * PI * centre / sampleRate
        val alpha = sin(w0) * sinh(ln(2.0) / 2 * 1.0 * w0 / sin(w0))
        val a = 10.0.pow(gainDb / 40)
        val b0 = 1 + alpha * a
        val b1 = -2 * cos(w0)
        val b2 = 1 - alpha * a
        val a0 = 1 + alpha / a
        val a2 = 1 - alpha / a
        return { frequency ->
            val w = 2 * PI * frequency / sampleRate
            fun magnitude(c0: Double, c1: Double, c2: Double): Double {
                val re = c0 + c1 * cos(w) + c2 * cos(2 * w)
                val im = -(c1 * sin(w) + c2 * sin(2 * w))
                return re * re + im * im
            }
            10 * log10(magnitude(b0, b1, b2) / magnitude(a0, b1, a2))
        }
    }
}
