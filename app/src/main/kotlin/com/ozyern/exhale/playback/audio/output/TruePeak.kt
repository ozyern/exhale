package com.ozyern.exhale.playback.audio.output

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * 4x oversampling estimate of the peaks a DAC's reconstruction filter will draw between samples.
 * A windowed-sinc interpolator with [TAPS] taps per phase; phase 0 is the sample itself, so the
 * estimate is never below the plain sample peak. Its output lags the input by [DELAY] samples.
 */
object TruePeak {
    const val TAPS = 12
    const val DELAY = TAPS / 2
    const val FACTOR = 4

    /** Kernel for the three in-between phases, normalised so each passes DC at unity. */
    internal val phases: Array<DoubleArray> = Array(FACTOR - 1) { index ->
        val phase = index + 1
        val kernel = DoubleArray(TAPS) { tap ->
            // Distance in input samples from the point being drawn, at DELAY + phase/4 back.
            val x = (DELAY - tap) - phase.toDouble() / FACTOR
            val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
            val window = 0.42 + 0.5 * cos(PI * x / (DELAY + 1)) + 0.08 * cos(2 * PI * x / (DELAY + 1))
            sinc * window
        }
        val sum = kernel.sum()
        DoubleArray(TAPS) { kernel[it] / sum }
    }

    /** A ring of the last [TAPS] samples of one channel, each stored twice so reads never wrap. */
    class History {
        private val samples = DoubleArray(TAPS * 2)
        private var newest = 0

        fun push(sample: Double) {
            newest = if (newest + 1 == TAPS) 0 else newest + 1
            samples[newest] = sample
            samples[newest + TAPS] = sample
        }

        /** The sample [age] steps back from the newest. */
        fun at(age: Int): Double = samples[newest + TAPS - age]

        /** Highest magnitude from the sample [DELAY] back up to (not including) the next one. */
        fun segmentPeak(): Double {
            val base = newest + TAPS
            var peak = abs(samples[base - DELAY])
            for (kernel in phases) {
                var acc = 0.0
                for (tap in 0 until TAPS) acc += kernel[tap] * samples[base - tap]
                val magnitude = abs(acc)
                if (magnitude > peak) peak = magnitude
            }
            return peak
        }

        fun clear() {
            samples.fill(0.0)
            newest = 0
        }
    }

    /** True-peak level of a whole interleaved buffer, in dBTP. Used to check the limiter. */
    fun measureDb(buffer: FloatArray, channels: Int): Double {
        var peak = 0.0
        val frames = buffer.size / channels
        val history = History()
        for (channel in 0 until channels) {
            history.clear()
            for (frame in 0 until frames + DELAY) {
                history.push(if (frame < frames) buffer[frame * channels + channel].toDouble() else 0.0)
                val p = history.segmentPeak()
                if (p > peak) peak = p
            }
        }
        return if (peak <= 0.0) Double.NEGATIVE_INFINITY else 20 * log10(peak)
    }
}
