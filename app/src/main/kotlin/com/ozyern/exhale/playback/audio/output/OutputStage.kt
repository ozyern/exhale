package com.ozyern.exhale.playback.audio.output

import com.ozyern.exhale.playback.EqualizerProfile
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Everything that changes the level of the music, in one floating-point pass:
 * EQ (with automatic pre-amp headroom), loudness normalization, then the true-peak limiter.
 * Nothing is rounded to integers until the very end, and then with TPDF dither.
 */
class OutputStage(sampleRate: Int, private val channels: Int) {

    val equalizer = SmoothEqualizer(sampleRate, channels)
    val limiter = PeakLimiter(sampleRate, channels)

    private val rampLength = (sampleRate * GAIN_RAMP_MS / 1000).coerceAtLeast(1)
    private var gain = 1.0
    private var gainTarget = 1.0
    private var gainStep = 0.0
    private var rampLeft = 0

    private var ditherState = 0x9E3779B9L.toInt()

    /** Headroom and peak protection: EQ pre-amp cut plus the limiter. Off leaves only what the user set. */
    var protection: Boolean = true
        set(value) {
            field = value
            equalizer.autoHeadroom = value
            limiter.enabled = value
        }

    fun setProfile(profile: EqualizerProfile?) = equalizer.setProfile(profile)

    /** Normalization gain, ramped over a few milliseconds so a change never steps. */
    fun setGainDb(db: Double) {
        val target = if (db == 0.0 || !db.isFinite()) 1.0 else 10.0.pow(db / 20.0)
        if (target == gainTarget) return
        gainTarget = target
        gainStep = (target - gain) / rampLength
        rampLeft = rampLength
    }

    fun setOverlap(overlap: Double) = limiter.setOverlap(overlap)

    /** Processes [frames] interleaved float frames in place. */
    fun process(buffer: FloatArray, frames: Int) {
        equalizer.process(buffer, frames)
        applyGain(buffer, frames)
        limiter.process(buffer, frames)
        // A filter that ran away keeps its bad state, and every sample after it, until it is cleared.
        for (index in 0 until frames * channels) {
            if (!buffer[index].isFinite()) {
                buffer.fill(0f, 0, frames * channels)
                reset()
                break
            }
        }
    }

    private fun applyGain(buffer: FloatArray, frames: Int) {
        if (gain == 1.0 && rampLeft == 0) return
        var offset = 0
        repeat(frames) {
            if (rampLeft > 0) {
                gain = if (--rampLeft == 0) gainTarget else gain + gainStep
            }
            for (channel in 0 until channels) buffer[offset + channel] = (buffer[offset + channel] * gain).toFloat()
            offset += channels
        }
    }

    /**
     * Rounds one sample to 16 bits. A sample nothing touched maps back to the exact integer it came from;
     * anything else gets triangular dither of one LSB either way, so quiet fades decay into noise rather
     * than distortion.
     */
    fun toPcm16(sample: Float): Short {
        if (!sample.isFinite()) return 0
        val scaled = sample * 32768.0
        val whole = scaled.toInt()
        if (scaled == whole.toDouble()) return whole.coerceIn(-32768, 32767).toShort()
        val dithered = scaled + nextUniform() - nextUniform()
        return dithered.roundToInt().coerceIn(-32768, 32767).toShort()
    }

    private fun nextUniform(): Double {
        var x = ditherState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherState = x
        return (x.toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    fun reset() {
        equalizer.reset()
        limiter.reset()
        if (rampLeft > 0) {
            gain = gainTarget
            rampLeft = 0
        }
    }

    private companion object {
        const val GAIN_RAMP_MS = 25
    }
}
