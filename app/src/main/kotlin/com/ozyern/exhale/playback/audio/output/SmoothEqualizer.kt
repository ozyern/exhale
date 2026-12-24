package com.ozyern.exhale.playback.audio.output

import com.ozyern.exhale.playback.EqualizerProfile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Parametric EQ that never clicks and never clips on its own.
 *
 * A new profile does not swap coefficients under the signal: the old and new filter chains run side by
 * side for [FADE_MS] and the output crossfades between them, so a slider dragged across its range sounds
 * like a smooth sweep. With [autoHeadroom] on, each chain carries a pre-amp cut equal to the highest
 * point of its combined response, so a full-scale track with +8 dB of bass still leaves the EQ at 0 dBFS.
 */
class SmoothEqualizer(private val sampleRate: Int, private val channels: Int) {

    private class Chain(val sections: Array<Biquad>, val gain: Double) {
        val isIdentity get() = sections.isEmpty() && gain == 1.0
    }

    private var current = Chain(emptyArray(), 1.0)
    private var incoming: Chain? = null
    private var queued: EqualizerProfile? = null
    private var queuedDisable = false
    private var fadePosition = 0
    private val fadeLength = (sampleRate * FADE_MS / 1000).coerceAtLeast(1)

    private var profile: EqualizerProfile? = null

    /** Turning this over refades the current profile with or without its pre-amp cut. */
    var autoHeadroom = true
        set(value) {
            if (field == value) return
            field = value
            setProfile(profile)
        }

    /** The pre-amp cut the last profile needed, in dB (zero or negative). */
    var headroomDb = 0.0
        private set

    /** True while every sample goes through untouched. */
    val isTransparent get() = current.isIdentity && incoming == null && queued == null && !queuedDisable

    fun setProfile(profile: EqualizerProfile?) {
        this.profile = profile
        if (profile == null) headroomDb = 0.0
        if (incoming != null) {
            queued = profile
            queuedDisable = profile == null
            return
        }
        startFade(profile)
    }

    private fun startFade(profile: EqualizerProfile?) {
        val next = profile?.let(::buildChain) ?: Chain(emptyArray(), 1.0)
        if (next.isIdentity && current.isIdentity) return
        if (next.sections.size == current.sections.size) {
            for (index in next.sections.indices) next.sections[index].takeStateFrom(current.sections[index])
        }
        incoming = next
        fadePosition = 0
    }

    private fun buildChain(profile: EqualizerProfile): Chain {
        val sections = profile.bands.mapNotNull { Biquad.of(it, sampleRate, channels) }.toTypedArray()
        val centres = profile.bands.filter { it.enabled }.map { it.frequency }
        val peakDb = peakResponseDb(sections, centres) + profile.preamp
        headroomDb = if (autoHeadroom && peakDb > 0.0) -peakDb else 0.0
        val gainDb = profile.preamp + headroomDb
        return Chain(sections, if (gainDb == 0.0) 1.0 else 10.0.pow(gainDb / 20.0))
    }

    // A log sweep plus every band's own centre, where a narrow peak would otherwise slip between probes.
    private fun peakResponseDb(sections: Array<Biquad>, centres: List<Double>): Double {
        if (sections.isEmpty()) return 0.0
        val nyquist = sampleRate / 2.0
        val low = ln(MIN_PROBE_HZ)
        val high = ln(nyquist * 0.995)
        val sweep = (0..RESPONSE_PROBES).map { exp(low + (high - low) * it / RESPONSE_PROBES) }
        var peak = Double.NEGATIVE_INFINITY
        for (frequency in sweep + centres.filter { it > 0.0 && it < nyquist }) {
            var total = 0.0
            for (section in sections) total += section.responseDb(frequency, sampleRate)
            if (total > peak) peak = total
        }
        return peak
    }

    /** Filters [frames] interleaved frames of [buffer] in place. */
    fun process(buffer: FloatArray, frames: Int) {
        if (isTransparent) return
        var offset = 0
        repeat(frames) {
            val next = incoming
            val weight = if (next != null) 0.5 - 0.5 * cos(PI * fadePosition / fadeLength) else 0.0
            for (channel in 0 until channels) {
                val input = buffer[offset + channel].toDouble()
                var output = run(current, channel, input)
                if (next != null) output += (run(next, channel, input) - output) * weight
                buffer[offset + channel] = output.toFloat()
            }
            offset += channels
            if (next != null && ++fadePosition >= fadeLength) finishFade(next)
        }
    }

    private fun finishFade(next: Chain) {
        current = next
        incoming = null
        if (queued != null || queuedDisable) {
            val profile = queued
            queued = null
            queuedDisable = false
            startFade(profile)
        }
    }

    private fun run(chain: Chain, channel: Int, input: Double): Double {
        var value = input
        for (section in chain.sections) value = section.process(channel, value)
        return value * chain.gain
    }

    /** After a seek or format change there is nothing to fade from: jump straight to the latest profile. */
    fun reset() {
        incoming?.let { current = it }
        incoming = null
        if (queued != null || queuedDisable) {
            current = queued?.let(::buildChain) ?: Chain(emptyArray(), 1.0)
            queued = null
            queuedDisable = false
        }
        current.sections.forEach { it.reset() }
    }

    private companion object {
        const val FADE_MS = 25
        const val RESPONSE_PROBES = 240
        const val MIN_PROBE_HZ = 10.0
    }
}
