package com.ozyern.exhale.playback.audio.output

import com.ozyern.exhale.playback.EqualizerBand
import com.ozyern.exhale.playback.EqualizerFilterType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One RBJ biquad section in double precision, with its own state for every channel.
 * Direct form I, so swapping in new coefficients never leaves the state meaning something else.
 */
class Biquad private constructor(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
    channels: Int,
) {
    private val x1 = DoubleArray(channels)
    private val x2 = DoubleArray(channels)
    private val y1 = DoubleArray(channels)
    private val y2 = DoubleArray(channels)

    fun process(channel: Int, input: Double): Double {
        val output = b0 * input + b1 * x1[channel] + b2 * x2[channel] - a1 * y1[channel] - a2 * y2[channel]
        x2[channel] = x1[channel]
        x1[channel] = input
        y2[channel] = y1[channel]
        y1[channel] = output
        return output
    }

    /** Carries the signal history over from the section this one replaces, so a gain change starts settled. */
    fun takeStateFrom(previous: Biquad) {
        if (previous.x1.size != x1.size) return
        previous.x1.copyInto(x1)
        previous.x2.copyInto(x2)
        previous.y1.copyInto(y1)
        previous.y2.copyInto(y2)
    }

    fun reset() {
        x1.fill(0.0)
        x2.fill(0.0)
        y1.fill(0.0)
        y2.fill(0.0)
    }

    /** Magnitude of this section's response at [frequency], in dB. */
    fun responseDb(frequency: Double, sampleRate: Int): Double {
        val w = 2.0 * PI * frequency / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2 * w)
        val s2 = sin(2 * w)
        val numRe = b0 + b1 * c1 + b2 * c2
        val numIm = -(b1 * s1 + b2 * s2)
        val denRe = 1.0 + a1 * c1 + a2 * c2
        val denIm = -(a1 * s1 + a2 * s2)
        val num = numRe * numRe + numIm * numIm
        val den = denRe * denRe + denIm * denIm
        return 10.0 * log10(num / den)
    }

    companion object {
        /** Null for a band that would do nothing or cannot be built at this rate. */
        fun of(band: EqualizerBand, sampleRate: Int, channels: Int): Biquad? {
            if (!band.enabled || band.frequency <= 0.0 || band.frequency >= sampleRate / 2.0 || band.q <= 0.0) return null
            val shapesByGain = band.filterType == EqualizerFilterType.PK ||
                band.filterType == EqualizerFilterType.LSC || band.filterType == EqualizerFilterType.HSC
            if (shapesByGain && band.gain == 0.0) return null
            val w = 2.0 * PI * band.frequency / sampleRate
            val sinW = sin(w)
            val cosW = cos(w)
            val alpha = sinW / (2.0 * band.q)
            val a = 10.0.pow(band.gain / 40.0)
            return when (band.filterType) {
                EqualizerFilterType.PK -> build(
                    1 + alpha * a, -2 * cosW, 1 - alpha * a,
                    1 + alpha / a, -2 * cosW, 1 - alpha / a, channels,
                )
                EqualizerFilterType.LSC, EqualizerFilterType.HSC -> {
                    // Shelf slope of 1, matching the profiles this app imports.
                    val shelfAlpha = sinW / 2.0 * sqrt(2.0)
                    val rootTerm = 2.0 * sqrt(a) * shelfAlpha
                    if (band.filterType == EqualizerFilterType.LSC) build(
                        a * ((a + 1) - (a - 1) * cosW + rootTerm),
                        2 * a * ((a - 1) - (a + 1) * cosW),
                        a * ((a + 1) - (a - 1) * cosW - rootTerm),
                        (a + 1) + (a - 1) * cosW + rootTerm,
                        -2 * ((a - 1) + (a + 1) * cosW),
                        (a + 1) + (a - 1) * cosW - rootTerm,
                        channels,
                    ) else build(
                        a * ((a + 1) + (a - 1) * cosW + rootTerm),
                        -2 * a * ((a - 1) + (a + 1) * cosW),
                        a * ((a + 1) + (a - 1) * cosW - rootTerm),
                        (a + 1) - (a - 1) * cosW + rootTerm,
                        2 * ((a - 1) - (a + 1) * cosW),
                        (a + 1) - (a - 1) * cosW - rootTerm,
                        channels,
                    )
                }
                EqualizerFilterType.LPQ -> build(
                    (1 - cosW) / 2, 1 - cosW, (1 - cosW) / 2,
                    1 + alpha, -2 * cosW, 1 - alpha, channels,
                )
                EqualizerFilterType.HPQ -> build(
                    (1 + cosW) / 2, -(1 + cosW), (1 + cosW) / 2,
                    1 + alpha, -2 * cosW, 1 - alpha, channels,
                )
            }
        }

        private fun build(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, channels: Int) =
            Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, channels)
    }
}
