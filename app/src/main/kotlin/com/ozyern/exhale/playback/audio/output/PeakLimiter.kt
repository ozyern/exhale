package com.ozyern.exhale.playback.audio.output

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Lookahead true-peak limiter, the last stage before the output.
 *
 * Detection runs on the 4x-oversampled peak of every sample and its neighbours, linked across channels.
 * The gain needed to hold that peak under the ceiling goes through a sliding minimum as long as the
 * lookahead, then a box average of the same length, while the audio is delayed to match. Every sample
 * therefore meets the gain its own peak called for, with a linear fade-in of [lookaheadMs] instead of
 * a jump. Release is program dependent: a lone transient lets go after about [fastReleaseMs], gain
 * reduction held for a while relaxes towards [slowReleaseMs] so sustained loud passages don't pump.
 *
 * Below the soft knee the gain is exactly 1.0, so anything that never comes near the ceiling leaves
 * bit-identical, only delayed.
 */
class PeakLimiter(
    private val sampleRate: Int,
    private val channels: Int,
    ceilingDb: Double = -1.0,
    lookaheadMs: Double = 2.0,
    private val fastReleaseMs: Double = 60.0,
    private val slowReleaseMs: Double = 120.0,
    private val kneeDb: Double = 2.0,
) {
    private val window = max(1, (sampleRate * lookaheadMs / 1000).toInt())

    /** Frames between a sample going in and coming out. */
    val latencyFrames = TruePeak.DELAY + window - 1

    // The interpolator differs a hair from a DAC's; aim a tenth of a dB under the stated ceiling.
    private val baseCeiling = 10.0.pow((ceilingDb - DETECTOR_MARGIN_DB) / 20.0)
    private var ceiling = baseCeiling
    private var kneeStart = ceiling * 10.0.pow(-kneeDb / 40.0)

    /** Gain reduction is only computed while this is true; the delay is kept either way so toggling never jumps. */
    var enabled = true

    private val history = Array(channels) { TruePeak.History() }
    private val lastSegment = DoubleArray(channels)

    private val delay = Array(channels) { FloatArray(latencyFrames + 1) }
    private var delayHead = 0

    // Monotonic deque of (index, gain) for the sliding minimum.
    private val minIndex = LongArray(window + 1)
    private val minGain = DoubleArray(window + 1)
    private var minFirst = 0
    private var minCount = 0
    private var sampleIndex = 0L

    private var released = 1.0
    private var sustain = 0.0
    private val sustainCoef = 1.0 - exp(-1.0 / (SUSTAIN_MS * sampleRate / 1000))

    private val box = DoubleArray(window) { 1.0 }
    private var boxHead = 0
    private var boxSum = window.toDouble()
    private var boxReduced = 0

    /** Deepest gain reduction since the last [reset], in dB (zero or negative). */
    var maxReductionDb = 0.0
        private set

    /**
     * Lowers the ceiling by [overlap], the summed gain of two songs playing over each other, so that
     * however their peaks line up, the mix still stays under the ceiling.
     */
    fun setOverlap(overlap: Double) {
        ceiling = baseCeiling / (if (overlap.isFinite()) overlap.coerceAtLeast(1.0) else 1.0)
        kneeStart = ceiling * 10.0.pow(-kneeDb / 40.0)
    }

    fun process(buffer: FloatArray, frames: Int) {
        var offset = 0
        repeat(frames) {
            var peak = 0.0
            for (channel in 0 until channels) {
                val channelHistory = history[channel]
                channelHistory.push(buffer[offset + channel].toDouble())
                // The stretch on each side of the sample DELAY back, and the next sample itself.
                val segment = channelHistory.segmentPeak()
                val next = abs(channelHistory.at(TruePeak.DELAY - 1))
                val local = max(max(segment, lastSegment[channel]), next)
                lastSegment[channel] = segment
                if (local > peak) peak = local
            }
            val gain = smoothedGain(if (enabled) requiredGain(peak) else 1.0)

            delayHead = (delayHead + 1) % delay[0].size
            val outHead = (delayHead + 1) % delay[0].size
            for (channel in 0 until channels) {
                val line = delay[channel]
                line[delayHead] = buffer[offset + channel]
                buffer[offset + channel] = if (gain == 1.0) line[outHead] else (line[outHead] * gain).toFloat()
            }
            offset += channels
        }
    }

    private fun requiredGain(peak: Double): Double {
        if (peak <= kneeStart) return 1.0
        // Soft knee in dB; for an infinite ratio the output follows the ceiling past the knee's top.
        val peakDb = 20 * log10(peak)
        val ceilingDb = 20 * log10(ceiling)
        val over = peakDb - ceilingDb
        val outDb = if (over < kneeDb / 2) {
            val into = over + kneeDb / 2
            peakDb - into * into / (2 * kneeDb)
        } else {
            ceilingDb
        }
        return 10.0.pow((outDb - peakDb) / 20.0)
    }

    private fun smoothedGain(required: Double): Double {
        // Sliding minimum over the lookahead.
        while (minCount > 0 && minGain[(minFirst + minCount - 1) % minGain.size] >= required) minCount--
        minIndex[(minFirst + minCount) % minIndex.size] = sampleIndex
        minGain[(minFirst + minCount) % minGain.size] = required
        minCount++
        while (minIndex[minFirst] <= sampleIndex - window) {
            minFirst = (minFirst + 1) % minIndex.size
            minCount--
        }
        sampleIndex++
        val held = minGain[minFirst]

        // Instant attack, program-dependent release; never above what the window demands.
        sustain += ((if (held < SUSTAIN_THRESHOLD) 1.0 else 0.0) - sustain) * sustainCoef
        if (held < released) {
            released = held
        } else if (released < held) {
            val releaseMs = fastReleaseMs + (slowReleaseMs - fastReleaseMs) * sustain
            released += (held - released) * (1.0 - exp(-1000.0 / (releaseMs * sampleRate)))
            if (held - released < SNAP) released = held
        }

        // Box average over the window; tracked exactly at 1.0 when nothing in it is reduced.
        val leaving = box[boxHead]
        if (leaving != 1.0) boxReduced--
        box[boxHead] = released
        if (released != 1.0) boxReduced++
        boxHead = (boxHead + 1) % window
        boxSum += released - leaving
        if (boxReduced == 0) {
            boxSum = window.toDouble()
            return 1.0
        }
        val gain = boxSum / window
        val reductionDb = 20 * log10(gain)
        if (reductionDb < maxReductionDb) maxReductionDb = reductionDb
        return gain
    }

    fun reset() {
        history.forEach { it.clear() }
        lastSegment.fill(0.0)
        delay.forEach { it.fill(0f) }
        minFirst = 0
        minCount = 0
        sampleIndex = 0
        released = 1.0
        sustain = 0.0
        box.fill(1.0)
        boxSum = window.toDouble()
        boxReduced = 0
        maxReductionDb = 0.0
    }

    private companion object {
        const val DETECTOR_MARGIN_DB = 0.1
        const val SUSTAIN_MS = 250.0
        const val SUSTAIN_THRESHOLD = 0.944 // about -0.5 dB
        const val SNAP = 1e-6
    }
}
