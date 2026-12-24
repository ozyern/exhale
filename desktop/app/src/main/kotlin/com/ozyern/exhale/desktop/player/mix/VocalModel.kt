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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How much of what is heard is a voice, moment by moment, with the model the Android app carries
 * (UVR-MDX-NET-9482, MIT): it draws the singing out of the mix, and what share of the sound that is
 * says whether two singers would meet in a blend.
 */
internal object VocalModel {
    const val Rate = 44_100
    const val Hop = 1024

    private const val FftSize = 6144
    private const val Third = FftSize / 3
    private const val Bins = 2048
    private const val Frames = 256
    private const val Trim = FftSize / 2
    private const val Step = Hop * (Frames - 1) - 2 * Trim
    private const val LowHz = 200.0
    private const val HighHz = 4000.0

    private var session: OrtSession? = null
    private var unavailable = false
    private val fft = Fft(Third)
    private val window = DoubleArray(FftSize) { 0.5 - 0.5 * cos(2.0 * PI * it / FftSize) }
    private val turnRe = Array(3) { s -> DoubleArray(Bins) { cos(-2.0 * PI * s * it / FftSize) } }
    private val turnIm = Array(3) { s -> DoubleArray(Bins) { sin(-2.0 * PI * s * it / FftSize) } }

    private fun open(): OrtSession? {
        session?.let { return it }
        if (unavailable) return null
        return runCatching {
            val model = checkNotNull(VocalModel::class.java.getResourceAsStream("/mix/uvr_mdxnet_9482.onnx")) { "model missing" }.use { it.readBytes() }
            OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(2)
                OrtEnvironment.getEnvironment().createSession(model, options)
            }
        }.onFailure {
            unavailable = true
            StreamLog.add("AutoMix: the vocal model won't open — ${it.message}")
        }.getOrNull()?.also { session = it }
    }

    /** Lets go of the model's memory until it is next needed. */
    @Synchronized
    fun rest() {
        runCatching { session?.close() }
        session = null
    }

    /** One value, 0 to 1, for every [Hop] samples of the two channels at [Rate]; null when it can't be worked out. */
    @Synchronized
    fun track(left: FloatArray, right: FloatArray): FloatArray? {
        val active = open() ?: return null
        return runCatching { curve(active, left, right) }
            .onFailure { StreamLog.add("AutoMix: vocal model failed — ${it.message}") }
            .getOrNull()
    }

    private fun curve(session: OrtSession, left: FloatArray, right: FloatArray): FloatArray {
        val samples = minOf(left.size, right.size)
        val count = (samples + Hop - 1) / Hop
        val length = Trim + samples + (Step - samples % Step) + Trim
        val channels = arrayOf(left, right).map { source -> FloatArray(length).also { source.copyInto(it, Trim, 0, samples) } }
        val low = floor(LowHz * FftSize / Rate).toInt()
        val high = ceil(HighHz * FftSize / Rate).toInt().coerceAtMost(Bins - 1)
        val out = FloatArray(count)
        val environment = OrtEnvironment.getEnvironment()
        val shape = longArrayOf(1, 4, Bins.toLong(), Frames.toLong())
        val input = ByteBuffer.allocateDirect(4 * Bins * Frames * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val plane = Bins * Frames
        var chunk = 0
        while (chunk * Step < Trim + samples) {
            for (channel in 0..1) transform(channels[channel], chunk * Step, input, channel * plane, (2 + channel) * plane)
            input.rewind()
            OnnxTensor.createTensor(environment, input, shape).use { tensor ->
                session.run(mapOf(session.inputNames.first() to tensor)).use { outputs ->
                    val voice = (outputs.get(0) as OnnxTensor).floatBuffer
                    for (frame in 0 until Frames) {
                        val at = chunk * (Step / Hop) + frame - Trim / Hop
                        if (at !in 0 until count) continue
                        var sum = 0.0
                        for (bin in low..high) {
                            val cell = bin * Frames + frame
                            val mixLeft = size(input, cell, plane)
                            val mixRight = size(input, plane + cell, plane)
                            if (mixLeft <= 1e-6f || mixRight <= 1e-6f) continue
                            sum += ((size(voice, cell, plane) / mixLeft + size(voice, plane + cell, plane) / mixRight) * 0.5f).coerceIn(0f, 1f)
                        }
                        out[at] = (sum / (high - low + 1)).toFloat()
                    }
                }
            }
            chunk++
        }
        return out
    }

    private fun size(of: FloatBuffer, cell: Int, plane: Int): Float {
        val re = of.get(cell)
        val im = of.get(cell + 2 * plane)
        return sqrt(re * re + im * im)
    }

    private val partRe = Array(3) { DoubleArray(Third) }
    private val partIm = Array(3) { DoubleArray(Third) }

    /** One chunk's spectrum, written bin by bin as the model reads it. */
    private fun transform(source: FloatArray, start: Int, into: FloatBuffer, re: Int, im: Int) {
        for (frame in 0 until Frames) {
            val base = start + frame * Hop - Trim
            for (part in 0..2) for (n in 0 until Third) {
                val at = 3 * n + part
                var index = base + at
                if (index < 0) index = -index else if (index >= source.size) index = 2 * (source.size - 1) - index
                partRe[part][n] = if (index in source.indices) source[index] * window[at] else 0.0
                partIm[part][n] = 0.0
            }
            for (part in 0..2) fft.run(partRe[part], partIm[part])
            for (bin in 0 until Bins) {
                var sumRe = 0.0
                var sumIm = 0.0
                for (part in 0..2) {
                    val a = partRe[part][bin % Third]
                    val b = partIm[part][bin % Third]
                    sumRe += turnRe[part][bin] * a - turnIm[part][bin] * b
                    sumIm += turnRe[part][bin] * b + turnIm[part][bin] * a
                }
                into.put(re + bin * Frames + frame, sumRe.toFloat())
                into.put(im + bin * Frames + frame, sumIm.toFloat())
            }
        }
    }
}
