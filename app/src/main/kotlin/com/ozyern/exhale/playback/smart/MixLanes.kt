/*
 * A planned mix as it is played: what every fader, filter and echo does at each point of the blend, and where the beats fall.
 *
 * Copyright (C) 2026 Kushagra Singh
 * Copyright (C) 2026 ozyern and contributors (Exhale's version)
 * Licensed under the GNU GPL v3 or later. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.playback.smart

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** [plan]'s style, read at a point in the blend: 0 where it starts, 1 where it ends. */
class MixLanes(val plan: MixPlan) {
    val style: MixStyle = plan.style

    val echoSeconds: Float = plan.echoSeconds.toFloat()

    /** Whether the outgoing song leaves through its echo. */
    val echoes: Boolean = style.echoes && echoSeconds > 0f

    /** Where the incoming song starts playing. */
    val inStartsAt: Float = style.inStartsAt.toFloat().coerceIn(0f, 0.9f)

    /** Where the echo is first fed; before it the echo is left alone. */
    val echoFrom: Float = style.out[MixLane.ECHO]?.let { keys ->
        val rise = keys.indexOfFirst { it.value > 0.0 }
        if (rise > 0) keys[rise - 1].at else 0.0
    }?.toFloat() ?: 1f

    /** Where the echo stops being fed; its repeats ring on from there. */
    private val echoEndsAt: Float = (style.echoEndsAt ?: 1.0).toFloat()

    private val echoTailMs: Float = ECHO_REPEATS * echoSeconds * 1000f

    fun value(outgoing: Boolean, lane: MixLane, at: Float): Float =
        MixStyles.value(style, outgoing, lane, at.toDouble().coerceIn(0.0, 1.0)).toFloat()

    fun gain(outgoing: Boolean, at: Float): Float = value(outgoing, MixLane.GAIN, at).coerceIn(0f, 1f)

    /** Whether everything, the last audible repeat included, is over by [at]; a blend is [spanMs] long. */
    fun finishedBy(at: Float, spanMs: Float): Boolean =
        at >= 1f && (!echoes || at >= echoEndsAt + echoTailMs / spanMs)

    /** How loud the outgoing song is at [at], its repeats included; [at] runs past 1 while they ring. */
    fun outgoingLevel(at: Float, spanMs: Float): Float {
        val dry = gain(true, at)
        if (!echoes) return dry
        val sinceFedMs = (at - echoEndsAt) * spanMs
        val tail = if (sinceFedMs > 0f) ECHO_LEVEL * ECHO_DECAY.pow(sinceFedMs / (echoSeconds * 1000f)) else 0f
        return maxOf(dry, ECHO_LEVEL * value(true, MixLane.ECHO, at), tail)
    }

    private companion object {
        /** The first repeat against the song it echoes, and each one against the one before. */
        const val ECHO_LEVEL = 0.5f
        const val ECHO_DECAY = 0.4f
    }
}

/** Where a song's beats fall, counted bar by bar so a drifting tempo is followed. */
class BeatMap private constructor(private val downbeats: List<Double>, private val origin: Double, private val nominal: Double) {

    /** The length of the beat [position] is in, and how far into it that is, in seconds. */
    fun beatAt(position: Double): Beat {
        val next = downbeats.binarySearch(position).let { if (it >= 0) it + 1 else -it - 1 }
        val from = if (next >= 1) downbeats[next - 1] else origin
        var beat = nominal
        if (next in 1 until downbeats.size) {
            // Longer than eight beats is a stretch without a downbeat, not a bar.
            val bar = downbeats[next] - from
            val beats = (bar / nominal).roundToInt()
            if (beats in 1..8) beat = bar / beats
        }
        return Beat(since = ((position - from) % beat + beat) % beat, length = beat)
    }

    data class Beat(val since: Double, val length: Double)

    companion object {
        /** The beats a song is mixed out on (its end) or in on (its opening); null without a tempo. */
        fun of(analysis: TrackAnalysis, outgoing: Boolean): BeatMap? {
            val side = if (outgoing) analysis.tailBeats else analysis.headBeats
            val bpm = side?.bpm?.takeIf { it > 0 } ?: analysis.bpm
            if (!bpm.isFinite() || bpm <= 0) return null
            val downbeats = side?.downbeats?.takeIf { it.isNotEmpty() } ?: analysis.downbeats
            val origin = downbeats.firstOrNull() ?: side?.beats?.firstOrNull() ?: analysis.firstBeat
            return BeatMap(downbeats, origin, 60 / bpm)
        }

        /** Past this share of a beat apart, the two grids disagree and nothing is corrected. */
        private const val MAX_SHARE = 0.3

        /**
         * How far the incoming beat is ahead of the outgoing one (behind, when negative), in the incoming
         * song's seconds while it plays at [rate]; null when they are too far apart to be the same beat.
         */
        fun phaseError(out: BeatMap, outPosition: Double, into: BeatMap, inPosition: Double, rate: Double): Double? {
            val from = out.beatAt(outPosition)
            val to = into.beatAt(inPosition)
            val period = minOf(from.length, to.length / rate)
            var apart = (to.since / rate - from.since) % period
            if (apart > period / 2) apart -= period else if (apart < -period / 2) apart += period
            return if (abs(apart) > period * MAX_SHARE) null else apart * rate
        }
    }
}
