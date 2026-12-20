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

import com.ozyern.exhale.playback.smart.EnergySample
import com.ozyern.exhale.playback.smart.MixCandidate
import com.ozyern.exhale.playback.smart.TrackAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What a whole track is made of, measured from its sound: where it starts and stops being music, its
 * tempo and bars, its key, its energy, where a voice is likely, and where a mix may enter or leave it.
 * The Android app's analysis, worked out here in the same steps.
 */
internal object TrackDsp {
    /** The rate the analysis is tuned for. */
    const val Rate = 11_025

    private const val WindowSeconds = 0.25

    private class Envelope(
        val levels: DoubleArray,
        val reference: Double,
        val threshold: Double,
        val audibleStart: Double,
        val contentEnd: Double,
    )

    private class Timbre(
        val key: String,
        val keyConfidence: Double,
        val vocalProbability: Double,
        val lowFrames: List<EnergySample>,
        val vocalFrames: List<EnergySample>,
    )

    private fun percentile(values: DoubleArray, ratio: Double): Double =
        if (values.isEmpty()) 0.0 else values.sortedArray()[(ratio.coerceIn(0.0, 1.0) * (values.size - 1)).toInt()]

    private fun average(values: DoubleArray, from: Int, to: Int): Double {
        val start = from.coerceIn(0, values.size)
        val end = to.coerceIn(start, values.size)
        if (start == end) return 0.0
        var sum = 0.0
        for (i in start until end) sum += values[i]
        return sum / (end - start)
    }

    private fun levels(samples: FloatArray, window: Int): DoubleArray = DoubleArray((samples.size + window - 1) / window) { w ->
        val start = w * window
        val end = min(samples.size, start + window)
        var sum = 0.0
        for (i in start until end) sum += samples[i].toDouble() * samples[i]
        sqrt(sum / max(1, end - start))
    }

    private fun envelope(samples: FloatArray, rate: Double, duration: Double): Envelope {
        val levels = levels(samples, max(1, (rate * WindowSeconds).toInt()))
        val noise = percentile(levels, 0.05)
        val reference = percentile(levels, 0.85)
        val threshold = maxOf(0.0025, min(noise * 2.6, reference * 0.28), reference * 0.1)
        val sustain = max(4, (1.5 / WindowSeconds).roundToInt())
        var audibleStart = 0.0
        for (index in 0..levels.size - sustain) {
            var active = 0
            var peak = 0.0
            for (cursor in index until index + sustain) {
                if (levels[cursor] >= threshold) active++
                peak = max(peak, levels[cursor])
            }
            if (active < sustain * 2 / 3 || peak < threshold * 1.45) continue
            audibleStart = max(0.0, index * WindowSeconds - 0.1)
            break
        }
        var contentEnd = duration
        val silence = silenceBelow(threshold, reference)
        var quiet = levels.size
        while (quiet > 0 && levels[quiet - 1] < silence) quiet--
        if (duration - quiet * WindowSeconds >= 0.35) {
            contentEnd = max(0.0, quiet * WindowSeconds)
        } else {
            var end = levels.size
            while (end > sustain) {
                val start = end - sustain
                val active = (start until end).count { levels[it] >= threshold }
                if (active >= sustain / 2 && average(levels, start, end) >= threshold * 0.85) {
                    contentEnd = min(duration, end * WindowSeconds)
                    break
                }
                end--
            }
        }
        return Envelope(levels, reference, threshold, audibleStart, contentEnd)
    }

    private fun silenceBelow(threshold: Double, reference: Double) = max(0.0015, min(threshold * 0.25, reference * 0.04))

    private fun recovers(levels: DoubleArray, from: Int, sustain: Int, reference: Double, quietLevel: Double): Boolean {
        if (reference <= 0 || quietLevel >= reference * 0.38) return false
        val threshold = max(reference * 0.72, quietLevel * 1.8)
        return (from..levels.size - sustain).any { average(levels, it, it + sustain) >= threshold }
    }

    private fun quietThenRecovers(levels: DoubleArray, from: Int, sustain: Int, reference: Double): Boolean {
        if (reference <= 0) return false
        var quiet = false
        for (index in from..levels.size - sustain) {
            val average = average(levels, index, index + sustain)
            if (average < reference * 0.38) quiet = true else if (quiet && average >= reference * 0.72) return true
        }
        return false
    }

    /** A late silence inside the track with sound either side, walked back to where the energy fell away. */
    private fun mixOutTime(samples: FloatArray, rate: Double, duration: Double, envelope: Envelope): Double {
        val window = 0.05
        val levels = levels(samples, max(1, (rate * window).toInt()))
        if (levels.isEmpty()) return envelope.contentEnd
        val silence = silenceBelow(envelope.threshold, envelope.reference)
        val searchStart = min(levels.size, (duration * 0.55 / window).toInt())
        val context = (2.0 / window).toInt()
        val recovery = max(1, (3.0 / window).roundToInt())
        var best = 0
        var bestLength = 0.0
        var index = searchStart
        while (index < levels.size) {
            if (levels[index] >= silence) {
                index++
                continue
            }
            var end = index + 1
            while (end < levels.size && levels[end] < silence) end++
            val length = (end - index) * window
            if (length >= 0.3 && end * window <= duration - 4.0) {
                val before = (max(0, index - context) until index).maxOfOrNull { levels[it] } ?: 0.0
                val after = (end until min(levels.size, end + context)).maxOfOrNull { levels[it] } ?: 0.0
                val early = index * window < envelope.contentEnd * 0.8
                if (before >= silence * 2 && after >= silence * 2 && length > bestLength &&
                    (!early || !recovers(levels, end, recovery, envelope.reference, average(levels, index, end)))
                ) {
                    best = index
                    bestLength = length
                }
            }
            index = end
        }
        if (best == 0) return envelope.contentEnd
        val cliff = max(silence * 2, envelope.reference * 0.65)
        val farthest = (4.0 / window).toInt()
        var start = best
        while (start > searchStart && best - start < farthest && levels[start - 1] < cliff) start--
        return start * window
    }

    private fun vocalProbability(low: Double, vocal: Double, high: Double, flatness: Double): Double {
        val total = max(1e-12, low + vocal + high)
        val score = -2.4 + 5.2 * (vocal / total) - 0.8 * (low / total) + 0.6 * flatness
        return (1.0 / (1.0 + exp(-score))).coerceIn(0.0, 1.0)
    }

    private val Major = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
    private val Minor = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)
    private val Names = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    private fun timbre(samples: FloatArray, rate: Double, from: Double, to: Double): Timbre {
        val size = 4096
        val hop = max(size, (rate * 0.65).toInt())
        val first = min(samples.size, (from * rate).toInt())
        val last = min(samples.size, (to * rate).toInt())
        val window = DoubleArray(size) { 0.5 - 0.5 * cos(2.0 * PI * it / (size - 1)) }
        val fft = Fft(size)
        val re = DoubleArray(size)
        val im = DoubleArray(size)
        val top = min(5000.0, rate * 0.48)
        val pitchOf = IntArray(size / 2) { bin ->
            if (bin == 0) 0 else ((69.0 + 12.0 * log2(bin * rate / size / 440.0)).roundToInt() % 12 + 12) % 12
        }
        val chroma = DoubleArray(12)
        val lowFrames = ArrayList<EnergySample>()
        val vocalFrames = ArrayList<EnergySample>()
        var low = 0.0
        var vocal = 0.0
        var high = 0.0
        var flatness = 0.0
        var start = first
        while (start + size <= last) {
            var squares = 0.0
            for (i in 0 until size) {
                val value = samples[start + i].toDouble()
                squares += value * value
                re[i] = value * window[i]
                im[i] = 0.0
            }
            val rms = sqrt(squares / size)
            if (rms >= 0.0025) {
                fft.run(re, im)
                var logs = 0.0
                var powers = 0.0
                var bins = 0
                var frameLow = 0.0
                var frameVocal = 0.0
                var frameHigh = 0.0
                for (bin in 1 until size / 2) {
                    val frequency = bin * rate / size
                    if (frequency < 45 || frequency > top) continue
                    val power = re[bin] * re[bin] + im[bin] * im[bin]
                    val weight = ln1p(power)
                    when {
                        frequency < 250 -> frameLow += weight
                        frequency <= 4000 -> {
                            frameVocal += weight
                            logs += ln(max(1e-12, power))
                            powers += power
                            bins++
                        }
                        else -> frameHigh += weight
                    }
                    chroma[pitchOf[bin]] += weight * rms
                }
                val frameFlatness = if (bins > 0 && powers > 0) exp(logs / bins) / (powers / bins) else 0.0
                flatness += frameFlatness
                low += frameLow
                vocal += frameVocal
                high += frameHigh
                val at = (start + size / 2.0) / rate
                lowFrames += EnergySample(at, frameLow)
                vocalFrames += EnergySample(at, vocalProbability(frameLow, frameVocal, frameHigh, frameFlatness))
            }
            start += hop
        }
        val sum = chroma.sum()
        if (sum > 0) for (i in chroma.indices) chroma[i] /= sum
        val ranked = (0 until 12).flatMap { root ->
            var major = 0.0
            var minor = 0.0
            for (pitch in 0 until 12) {
                major += chroma[pitch] * Major[(pitch + 12 - root) % 12]
                minor += chroma[pitch] * Minor[(pitch + 12 - root) % 12]
            }
            listOf(major to "${Names[root]} major", minor to "${Names[root]} minor")
        }.sortedByDescending { it.first }
        return Timbre(
            key = if (sum > 0) ranked[0].second else "",
            keyConfidence = if (sum > 0) ((ranked[0].first - ranked[1].first) / max(0.01, ranked[0].first) * 4.0).coerceIn(0.0, 1.0) else 0.0,
            vocalProbability = vocalProbability(low, vocal, high, flatness / max(1, lowFrames.size)),
            lowFrames = lowFrames,
            vocalFrames = vocalFrames,
        )
    }

    private fun nearestOf(downbeats: List<Double>, target: Double): Double = downbeats.minByOrNull { abs(it - target) } ?: target

    private fun atOrBefore(downbeats: List<Double>, target: Double): Double =
        if (downbeats.isEmpty()) target else downbeats.lastOrNull { it <= target } ?: downbeats.first()

    /** The value of the frame nearest each time of [grid], both running forward. */
    private fun resample(frames: List<EnergySample>, grid: List<EnergySample>, value: (EnergySample, Double) -> Double): List<Double> {
        var cursor = 0
        return grid.map { point ->
            while (cursor + 1 < frames.size && abs(frames[cursor + 1].time - point.time) < abs(frames[cursor].time - point.time)) cursor++
            value(point, frames.getOrNull(cursor)?.energy ?: Double.NaN)
        }
    }

    private fun clamp(value: Double, low: Double, high: Double) = max(low, min(high, value))

    fun analyze(trackId: String, samples: FloatArray, rate: Double = Rate.toDouble()): TrackAnalysis {
        val duration = samples.size / rate
        if (duration < MinSeconds) return TrackAnalysis(trackId = trackId, duration = duration, status = "short")
        val envelope = envelope(samples, rate, duration)
        val levels = envelope.levels
        val reference = envelope.reference
        val contentEnd = envelope.contentEnd
        val audibleStart = envelope.audibleStart
        val mixOut = mixOutTime(samples, rate, duration, envelope)
        val tempo = TempoAnalysis.analyze(samples, rate, duration, audibleStart)
        val timbre = timbre(samples, rate, audibleStart, contentEnd)

        val stride = max(1, (levels.size + 239) / 240)
        val curve = (levels.indices step stride).map { EnergySample(it * WindowSeconds, clamp(levels[it] / max(1e-6, reference), 0.0, 1.5)) }
        val lowReference = percentile(timbre.lowFrames.map { it.energy }.toDoubleArray(), 0.85)
        val lowCurve = resample(timbre.lowFrames, curve) { point, energy ->
            if (energy.isNaN() || point.energy <= 0.1 || lowReference <= 1e-9) 0.0 else clamp(energy / lowReference, 0.0, 1.5)
        }.mapIndexed { i, energy -> EnergySample(curve[i].time, energy) }
        val mask = resample(timbre.vocalFrames, curve) { point, energy ->
            clamp((if (energy.isNaN()) timbre.vocalProbability else energy) * (if (point.energy > 0.25) 1.0 else 0.3), 0.0, 1.0)
        }

        // Structure: eight-bar phrases laid from the first bar, the energy refining where they begin and end.
        val beat = tempo.beatInterval
        val phrase = if (beat > 0) beat * 32.0 else 16.0
        val phraseStart = tempo.downbeats.firstOrNull() ?: audibleStart
        val fourSeconds = max(1, (4.0 / WindowSeconds).toInt())
        val threeSeconds = max(1, (3.0 / WindowSeconds).roundToInt())
        val firstWindow = (audibleStart / WindowSeconds).toInt()
        val strong = (firstWindow..levels.size - fourSeconds).firstOrNull { average(levels, it, it + fourSeconds) >= reference * 0.62 } ?: firstWindow
        val introEnd = clamp(nearestOf(tempo.downbeats, max(phraseStart + phrase, strong * WindowSeconds)), audibleStart, min(contentEnd, 48.0))

        var rawOutro = max(introEnd, contentEnd - phrase)
        for (index in (max(introEnd, contentEnd * 0.6) / WindowSeconds).toInt() until levels.size - fourSeconds) {
            if (average(levels, index, index + fourSeconds) >= reference * 0.68 || average(levels, index, levels.size) >= reference * 0.72) continue
            if (!quietThenRecovers(levels, index, threeSeconds, reference)) {
                rawOutro = index * WindowSeconds
                break
            }
        }
        val outro = clamp(nearestOf(tempo.downbeats, rawOutro), introEnd, contentEnd)

        val boundaries = buildList {
            var at = phraseStart
            while (at < contentEnd || isEmpty()) {
                add(at)
                at += phrase
            }
            add(introEnd)
            add(outro)
            add(contentEnd)
        }.sorted().fold(ArrayList<Double>()) { kept, at -> kept.apply { if (isEmpty() || at - last() >= 0.05) add(at) } }

        val latestCue = max(audibleStart, min(36.0, contentEnd * 0.28))
        val eightBars = if (beat > 0) phraseStart + beat * 32.0 else introEnd
        val mixIn = clamp(atOrBefore(tempo.downbeats, min(latestCue, eightBars)), audibleStart, latestCue)

        val mixIns = buildList {
            add(MixCandidate(audibleStart, 0.8, "pickup"))
            if (mixIn > audibleStart + 0.1) add(MixCandidate(mixIn, 0.9, "intro_drop"))
            if (eightBars > mixIn + 0.5 && eightBars < contentEnd * 0.4) add(MixCandidate(atOrBefore(tempo.downbeats, eightBars), 0.95, "main_drop"))
        }
        val mixOuts = buildList {
            if (mixOut > 0 && mixOut < contentEnd - 1.0) add(MixCandidate(mixOut, 0.95, "energy_cliff"))
            add(MixCandidate(outro, 0.9, "outro_start"))
            add(MixCandidate(contentEnd, 0.75, "content_end"))
        }
        return TrackAnalysis(
            status = TrackAnalysis.STATUS_READY,
            trackId = trackId,
            duration = duration,
            bpm = tempo.bpm,
            beatInterval = beat,
            beatConfidence = tempo.confidence,
            downbeats = tempo.downbeats,
            phraseBoundaries = boundaries,
            firstBeat = tempo.firstBeat,
            key = timbre.key,
            keyConfidence = timbre.keyConfidence,
            audibleStartTime = audibleStart,
            pickupTime = audibleStart,
            introEndTime = introEnd,
            contentEndTime = contentEnd,
            outroStartTime = outro,
            mixInTime = mixIn,
            mixOutTime = mixOut,
            mixInCandidates = mixIns,
            mixOutCandidates = mixOuts,
            energyCurve = curve,
            lowEnergyCurve = lowCurve,
            vocalActivityMask = mask,
            vocalProbability = timbre.vocalProbability,
        )
    }

    private const val MinSeconds = 20.0
}
