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

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.ozyern.exhale.desktop.player.StreamLog
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Hears where the beats and the bars fall, with the same small model the Android app carries. */
internal object BeatModel {
    const val Rate = 22_050

    private const val Mels = 128
    private const val FftSize = 1024
    private const val Hop = 441
    private const val FramesPerSecond = Rate / Hop.toDouble()
    /** The model keeps its place for this many frames only; past them it hears nothing. */
    private const val HeardFrames = 300
    /** What it is given at a time: the frames it hears, and some of what follows for it to go by. */
    private const val ChunkFrames = 450
    /** Dropped from each end of the heard frames, where it has too little to go by. */
    private const val EdgeFrames = 20
    private const val MinBeats = 8

    /** How much of each end of a song is listened to. */
    const val WindowSeconds = 30.0

    class Grid(val beats: List<Double>, val downbeats: List<Double>, val bpm: Double, val confidence: Double)

    private var session: OrtSession? = null
    private var unavailable = false

    private fun open(): OrtSession? {
        session?.let { return it }
        if (unavailable) return null
        return runCatching {
            val model = checkNotNull(BeatModel::class.java.getResourceAsStream("/mix/beat_this_u8.onnx")) { "model missing" }.use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(2)
                OrtEnvironment.getEnvironment().createSession(model, options)
            }
        }.onFailure {
            unavailable = true
            StreamLog.add("AutoMix: the beat model won't open, going by the sound alone — ${it.message}")
        }.getOrNull()?.also { session = it }
    }

    /** Lets go of the model's memory until it is next needed. */
    @Synchronized
    fun rest() {
        runCatching { session?.close() }
        session = null
    }

    /** The beats of [pcm], mono at [Rate], each moved on by [offsetSeconds]; null when none can be made out. */
    @Synchronized
    fun track(pcm: FloatArray, offsetSeconds: Double): Grid? {
        if (pcm.size <= FftSize) return null
        val active = open() ?: return null
        val mel = spectrogram(pcm)
        val frames = mel.size / Mels
        val beatLogits = FloatArray(frames)
        val downbeatLogits = FloatArray(frames)
        runCatching { infer(active, mel, frames, beatLogits, downbeatLogits) }
            .onFailure { StreamLog.add("AutoMix: beat model failed — ${it.message}") }
            .getOrNull() ?: return null
        val beatFrames = peaks(beatLogits)
        if (beatFrames.size < MinBeats) return null
        val beats = beatFrames.map { it / FramesPerSecond + offsetSeconds }
        val bpm = tempo(beats)
        if (bpm <= 0) return null
        // Each bar line is put on the beat nearest it, so the bars are always some of the beats.
        val downbeats = peaks(downbeatLogits)
            .map { frame -> (frame / FramesPerSecond + offsetSeconds).let { at -> beats.minBy { abs(it - at) } } }
            .distinct()
            .sorted()
            .takeIf { it.size >= beats.size / 6 }
            ?: bars(beats, beatFrames.map { downbeatLogits.getOrElse(it.roundToInt()) { 0f } })
        return Grid(beats, downbeats, bpm, confidence(beats, beatFrames.map { beatLogits.getOrElse(it.roundToInt()) { 0f }.toDouble() }))
    }

    @Suppress("UNCHECKED_CAST")
    private fun infer(session: OrtSession, mel: FloatArray, frames: Int, beats: FloatArray, downbeats: FloatArray) {
        val environment = OrtEnvironment.getEnvironment()
        val name = session.inputNames.first()
        val shape = longArrayOf(1, ChunkFrames.toLong(), Mels.toLong())
        var start = 0
        while (start < frames) {
            val chunk = FloatArray(ChunkFrames * Mels)
            System.arraycopy(mel, start * Mels, chunk, 0, min(chunk.size, mel.size - start * Mels))
            OnnxTensor.createTensor(environment, FloatBuffer.wrap(chunk), shape).use { tensor ->
                session.run(mapOf(name to tensor)).use { outputs ->
                    val beat = (outputs.get(0).value as Array<FloatArray>)[0]
                    val downbeat = (outputs.get(1).value as Array<FloatArray>)[0]
                    for (i in (if (start == 0) 0 else EdgeFrames) until min(HeardFrames - EdgeFrames, frames - start)) {
                        beats[start + i] = beat[i]
                        downbeats[start + i] = downbeat[i]
                    }
                }
            }
            start += HeardFrames - 2 * EdgeFrames
        }
    }

    /** Every fourth beat, from whichever of the first four sounds most like the start of a bar throughout. */
    internal fun bars(beats: List<Double>, weight: List<Float>): List<Double> {
        val first = (0 until 4).maxBy { phase -> (phase until beats.size step 4).map { weight[it] }.average() }
        return (first until beats.size step 4).map { beats[it] }
    }

    private fun median(values: List<Double>): Double = if (values.isEmpty()) 0.0 else values.sorted()[values.size / 2]

    /** Positive peaks of a seven-frame window, ties merged, each placed between frames. */
    internal fun peaks(logits: FloatArray): List<Double> {
        val found = logits.indices.filter { i ->
            logits[i] > 0f && (max(0, i - 3)..min(logits.size - 1, i + 3)).none { logits[it] > logits[i] }
        }
        val merged = ArrayList<Int>()
        var index = 0
        while (index < found.size) {
            var mean = found[index].toDouble()
            var count = 1
            while (index + 1 < found.size && found[index + 1] - mean <= 1) {
                index++
                count++
                mean += (found[index] - mean) / count
            }
            merged += mean.roundToInt()
            index++
        }
        return merged.map { frame ->
            if (frame <= 0 || frame + 1 >= logits.size) return@map frame.toDouble()
            val left = logits[frame - 1].toDouble()
            val right = logits[frame + 1].toDouble()
            val bend = left - 2 * logits[frame] + right
            if (abs(bend) <= 1e-9) frame.toDouble() else frame + (0.5 * (left - right) / bend).coerceIn(-0.5, 0.5)
        }
    }

    internal fun tempo(beats: List<Double>): Double {
        val gaps = beats.zipWithNext { a, b -> b - a }
        val rough = median(gaps)
        if (rough <= 0) return 0.0
        val kept = gaps.filter { abs(it - rough) <= rough * 0.2 }
        // Averaged, not the middle one: beats land on 20 ms frames, and half a frame is a whole bpm at 120.
        val interval = if (kept.size >= 4) kept.average() else rough
        return (60 / interval).takeIf { it in 40.0..220.0 } ?: 0.0
    }

    private fun confidence(beats: List<Double>, strengths: List<Double>): Double {
        val gaps = beats.zipWithNext { a, b -> b - a }
        val interval = median(gaps)
        if (interval <= 0) return 0.0
        val regular = gaps.count { abs(it - interval) <= interval * 0.1 }.toDouble() / gaps.size
        val strength = 1 / (1 + exp(-(median(strengths) - 0.5)))
        return (0.35 + 0.4 * regular + 0.25 * strength).coerceIn(0.0, 0.95)
    }

    private fun hzToMel(hz: Double): Double = if (hz >= 1000.0) 15.0 + ln(hz / 1000.0) / (ln(6.4) / 27.0) else hz * 3.0 / 200.0

    private fun melToHz(mel: Double): Double = if (mel >= 15.0) 1000.0 * exp(ln(6.4) / 27.0 * (mel - 15.0)) else mel * 200.0 / 3.0

    private class Band(val first: Int, val weights: DoubleArray)

    private val bands: List<Band> by lazy {
        val low = hzToMel(30.0)
        val high = hzToMel(11_000.0)
        val edges = DoubleArray(Mels + 2) { melToHz(low + (high - low) * it / (Mels + 1)) }
        List(Mels) { mel ->
            val (left, centre, right) = Triple(edges[mel], edges[mel + 1], edges[mel + 2])
            val first = max(0.0, floor(left * FftSize / Rate)).toInt()
            val last = min(FftSize / 2, ceil(right * FftSize / Rate).toInt())
            Band(first, DoubleArray(max(0, last - first + 1)) { i ->
                val hz = (first + i) * Rate.toDouble() / FftSize
                max(0.0, min((hz - left) / (centre - left), (right - hz) / (right - centre)))
            })
        }
    }

    /** The log-mel picture the model was trained on: every constant is the model's, none a choice. */
    internal fun spectrogram(samples: FloatArray): FloatArray {
        val pad = FftSize / 2
        val padded = FloatArray(samples.size + 2 * pad) { i ->
            val at = i - pad
            samples[when {
                at < 0 -> -at
                at >= samples.size -> 2 * samples.size - 2 - at
                else -> at
            }]
        }
        val frames = (padded.size - FftSize) / Hop + 1
        val window = DoubleArray(FftSize) { 0.5 - 0.5 * cos(2.0 * PI * it / FftSize) }
        val scale = sqrt(FftSize.toDouble())
        val fft = Fft(FftSize)
        val re = DoubleArray(FftSize)
        val im = DoubleArray(FftSize)
        val magnitude = DoubleArray(FftSize / 2 + 1)
        val out = FloatArray(frames * Mels)
        for (frame in 0 until frames) {
            val start = frame * Hop
            for (i in 0 until FftSize) {
                re[i] = padded[start + i] * window[i]
                im[i] = 0.0
            }
            fft.run(re, im)
            for (bin in magnitude.indices) magnitude[bin] = sqrt(re[bin] * re[bin] + im[bin] * im[bin]) / scale
            for (mel in 0 until Mels) {
                val band = bands[mel]
                var energy = 0.0
                for (i in band.weights.indices) energy += magnitude[band.first + i] * band.weights[i]
                out[frame * Mels + mel] = ln1p(1000.0 * max(energy, 1e-10)).toFloat()
            }
        }
        return out
    }
}
