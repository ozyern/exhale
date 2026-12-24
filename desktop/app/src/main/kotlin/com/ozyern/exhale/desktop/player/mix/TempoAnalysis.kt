/*
 * Ported from Orchard (https://github.com/SFG5453/Orchard).
 *
 * Copyright (C) 2026 SFG545 (original Orchard implementation)
 * Copyright (C) 2026 Convx contributors (adapted from an open-source base)
 *
 * Orchard's original source is licensed under the GNU Affero General Public
 * License, version 3 or later. Per AGPLv3 section 13, this file is combined
 * here into the reference app -- a work licensed under the GNU General Public
 * License, version 3 or later -- and remains itself governed by the AGPLv3
 * as part of that combination.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero
 * General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.ozyern.exhale.desktop.player.mix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A track's tempo and beats, in seconds. A zero [bpm] means none could be defended. */
internal class Tempo(
    val bpm: Double = 0.0,
    val beatInterval: Double = 0.0,
    val firstBeat: Double = 0.0,
    val confidence: Double = 0.0,
    val downbeats: List<Double> = emptyList(),
)

/**
 * Tempo and beat grid from onset strength: autocorrelation finds the tempo, a phase-locked loop then
 * follows the beats to the end of the track, and the bass decides which beat starts the bar.
 * [samples] are mono at [rate].
 */
internal object TempoAnalysis {
    private const val FrameSize = 512
    private const val HopSize = 128
    private const val MaxEnvelopeSeconds = 1200.0
    private const val MaxTempoSearchSeconds = 180.0
    private const val LowBandHz = 150.0
    private const val PhaseSearchSeconds = 30.0

    private class Onsets(val full: DoubleArray, val low: DoubleArray)

    private fun normalize(envelope: DoubleArray, framesPerSecond: Double) {
        if (envelope.isEmpty()) return
        val radius = max(2, (framesPerSecond * 0.35).toInt())
        val prefix = DoubleArray(envelope.size + 1)
        for (i in envelope.indices) prefix[i + 1] = prefix[i] + envelope[i]
        for (i in envelope.indices) {
            val left = max(0, i - radius)
            val right = min(envelope.size, i + radius + 1)
            val mean = (prefix[right] - prefix[left]) / max(1, right - left)
            envelope[i] = max(0.0, envelope[i] - mean * 1.08)
        }
        val peak = envelope.max()
        if (peak > 0) for (i in envelope.indices) envelope[i] = sqrt(envelope[i] / peak)
    }

    private fun onsets(samples: FloatArray, rate: Double): Onsets {
        val count = min(samples.size, (rate * MaxEnvelopeSeconds).toInt())
        if (count < FrameSize) return Onsets(DoubleArray(0), DoubleArray(0))
        val frames = 1 + (count - FrameSize) / HopSize
        val lowBins = min(FrameSize / 2, max(2, (LowBandHz * FrameSize / rate).toInt()))
        val full = DoubleArray(frames)
        val low = DoubleArray(frames)
        val previous = DoubleArray(FrameSize / 2)
        val window = DoubleArray(FrameSize) { 0.5 - 0.5 * cos(2.0 * PI * it / (FrameSize - 1)) }
        val re = DoubleArray(FrameSize)
        val im = DoubleArray(FrameSize)
        val fft = Fft(FrameSize)
        for (frame in 0 until frames) {
            val start = frame * HopSize
            for (i in 0 until FrameSize) {
                re[i] = samples[start + i] * window[i]
                im[i] = 0.0
            }
            fft.run(re, im)
            var flux = 0.0
            var lowFlux = 0.0
            for (bin in 1 until FrameSize / 2) {
                val magnitude = ln1p(sqrt(re[bin] * re[bin] + im[bin] * im[bin]))
                val rise = max(0.0, magnitude - previous[bin])
                flux += rise
                if (bin < lowBins) lowFlux += rise
                previous[bin] = magnitude
            }
            full[frame] = flux
            low[frame] = lowFlux
        }
        normalize(full, rate / HopSize)
        normalize(low, rate / HopSize)
        return Onsets(full, low)
    }

    private fun correlation(values: DoubleArray, lag: Int, limit: Int): Double {
        val length = min(limit, values.size)
        if (lag <= 0 || lag >= length) return 0.0
        var cross = 0.0
        var left = 0.0
        var right = 0.0
        for (i in lag until length) {
            val a = values[i]
            val b = values[i - lag]
            cross += a * b
            left += a * a
            right += b * b
        }
        return cross / sqrt(max(1e-12, left * right))
    }

    private fun sample(values: DoubleArray, position: Double): Double {
        if (position < 0 || position >= values.size - 1) return 0.0
        val left = position.toInt()
        val fraction = position - left
        return values[left] * (1.0 - fraction) + values[left + 1] * fraction
    }

    /** A preference for tempi near 120, used only to choose between half, full and double time. */
    private fun metricalPrior(bpm: Double): Double {
        if (bpm <= 0) return 0.0
        val octaves = log2(bpm / 120.0) / 0.7
        return exp(-0.5 * octaves * octaves)
    }

    private fun parabola(left: Double, center: Double, right: Double): Double {
        val denominator = left - 2.0 * center + right
        return if (abs(denominator) > 1e-9) (0.5 * (left - right) / denominator).coerceIn(-0.5, 0.5) else 0.0
    }

    fun analyze(samples: FloatArray, rate: Double, duration: Double, audibleStart: Double): Tempo {
        val onsets = onsets(samples, rate)
        val envelope = onsets.full
        if (envelope.size < 64) return Tempo()
        val fps = rate / HopSize
        val searchLimit = min(envelope.size, (fps * MaxTempoSearchSeconds).toInt())
        val minLag = max(2, floor(fps * 60.0 / 200.0).toInt())
        val maxLag = ceil(fps * 60.0 / 70.0).toInt()
        val scores = DoubleArray(maxLag + 1)
        var bestLag = minLag
        for (lag in minLag..maxLag) {
            val prior = exp(-((fps * 60.0 / lag - 118.0) / 75.0).pow(2.0))
            scores[lag] = correlation(envelope, lag, searchLimit) + 0.42 * correlation(envelope, lag * 2, searchLimit) + 0.08 * prior
            if (scores[lag] > scores[bestLag]) bestLag = lag
        }
        var bestMetrical = -1.0
        var metricalLag = bestLag
        for (ratio in doubleArrayOf(0.5, 1.0, 2.0)) {
            val candidate = (bestLag * ratio).roundToInt()
            if (candidate < minLag || candidate > maxLag) continue
            val score = correlation(envelope, candidate, searchLimit) * metricalPrior(fps * 60.0 / candidate)
            if (score > bestMetrical) {
                bestMetrical = score
                metricalLag = candidate
            }
        }
        bestLag = metricalLag

        var lag = bestLag.toDouble()
        if (bestLag in (minLag + 1) until maxLag) {
            lag += parabola(
                correlation(envelope, bestLag - 1, searchLimit),
                correlation(envelope, bestLag, searchLimit),
                correlation(envelope, bestLag + 1, searchLimit),
            )
        }

        fun phase(step: Double, limit: Int): Pair<Int, Double> {
            val end = min(limit, envelope.size).toDouble()
            var bestScore = -1.0
            var best = 0
            for (candidate in 0 until max(1, step.roundToInt())) {
                var score = 0.0
                var count = 0
                var position = candidate.toDouble()
                while (position < end) {
                    score += sample(envelope, position)
                    count++
                    position += step
                }
                score /= max(1, count)
                if (score > bestScore) {
                    bestScore = score
                    best = candidate
                }
            }
            return best to bestScore
        }

        fun anchor(phase: Int, step: Double): Double {
            val interval = step / fps
            var first = phase / fps
            while (first + interval < audibleStart - 0.15) first += interval
            while (first > audibleStart + interval) first -= interval
            return max(0.0, first)
        }

        var (bestPhase, bestPhaseScore) = phase(lag, (fps * PhaseSearchSeconds).toInt())
        var firstBeat = anchor(bestPhase, lag)
        val envelopeEnd = envelope.size - 1.0
        val lastFrame = duration * fps

        /** Follows the beats from [firstBeat], steered by the onsets it finds near each expected one. */
        fun track(startLag: Double, intervals: MutableList<Double>): List<Double> {
            val beats = ArrayList<Double>()
            val radius = startLag * 0.25
            val drift = startLag * 0.03
            var position = firstBeat * fps
            var interval = startLag
            while (position <= lastFrame + 1e-6) {
                beats += max(0.0, position)
                val predicted = position + interval
                if (predicted > lastFrame + 1e-6) break
                if (predicted + radius < envelopeEnd) {
                    var bestValue = -1.0
                    var bestFrame = 0
                    for (frame in max(0, floor(predicted - radius).toInt())..min(envelope.size - 1, ceil(predicted + radius).toInt())) {
                        if (envelope[frame] > bestValue) {
                            bestValue = envelope[frame]
                            bestFrame = frame
                        }
                    }
                    if (bestValue > 0.15) {
                        var offset = bestFrame.toDouble()
                        if (bestFrame > 0 && bestFrame + 1 < envelope.size) {
                            offset += parabola(envelope[bestFrame - 1], envelope[bestFrame], envelope[bestFrame + 1])
                        }
                        val error = offset - predicted
                        position = predicted + 0.20 * error
                        interval = (interval + 0.01 * error).coerceIn(startLag - drift, startLag + drift)
                        intervals += interval
                        continue
                    }
                }
                position = predicted
            }
            return beats
        }

        val intervals = ArrayList<Double>()
        var frames = track(lag, intervals)
        if (intervals.size >= 8) {
            val locked = intervals.sorted()[intervals.size / 2]
            if (locked > 0) lag = locked
            val relocked = phase(lag, envelope.size)
            bestPhase = relocked.first
            bestPhaseScore = relocked.second
            firstBeat = anchor(bestPhase, lag)
            frames = track(lag, ArrayList())
        }
        val bpm = fps * 60.0 / lag
        if (!bpm.isFinite() || bpm < 60 || bpm > 220) return Tempo()

        var downbeatOffset = 0
        var downbeatScore = -1.0
        for (offset in 0 until 4) {
            var low = 0.0
            var full = 0.0
            var count = 0
            var beat = offset
            while (beat < frames.size && beat < 256) {
                low += sample(onsets.low, frames[beat])
                full += sample(envelope, frames[beat])
                count++
                beat += 4
            }
            val score = (low + 0.4 * full) / max(1, count)
            if (score > downbeatScore) {
                downbeatScore = score
                downbeatOffset = offset
            }
        }
        // A frame is stamped with its first sample; what it heard is at its middle.
        val centre = FrameSize / (2.0 * rate)
        val downbeats = (downbeatOffset until frames.size step 4).map { frames[it] / fps + centre }

        var runnerUp = 0.0
        for (candidate in minLag..maxLag) if (abs(candidate - bestLag) > 2) runnerUp = max(runnerUp, scores[candidate])
        val separation = (scores[bestLag] - runnerUp) / max(0.05, scores[bestLag])
        val confidence = (0.35 * scores[bestLag] + 0.35 * bestPhaseScore + 0.3 * max(0.0, separation)).coerceIn(0.0, 1.0)
        return Tempo(bpm, 60.0 / bpm, firstBeat + centre, confidence, downbeats)
    }
}
