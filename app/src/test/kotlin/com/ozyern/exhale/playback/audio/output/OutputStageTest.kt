package com.ozyern.exhale.playback.audio.output

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.ozyern.exhale.eq.audio.CustomEqualizerAudioProcessor
import com.ozyern.exhale.playback.CrossfadeEnvelope
import com.ozyern.exhale.playback.EqualizerBand
import com.ozyern.exhale.playback.EqualizerFilterType
import com.ozyern.exhale.playback.EqualizerProfile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin

class OutputStageTest {

    private val rate = 48_000
    private val channels = 2

    private fun tone(seconds: Double, vararg partials: Pair<Double, Double>): FloatArray {
        val frames = (rate * seconds).toInt()
        val raw = DoubleArray(frames) { n -> partials.sumOf { (hz, amp) -> amp * sin(2 * PI * hz * n / rate) } }
        val peak = raw.maxOf { abs(it) }
        val wanted = partials.sumOf { it.second }.coerceAtMost(1.0)
        return FloatArray(frames * channels) { (raw[it / channels] / peak * wanted).toFloat() }
    }

    private fun run(stage: OutputStage, signal: FloatArray, block: Int = 512): FloatArray {
        val out = signal.copyOf()
        var frame = 0
        val frames = out.size / channels
        while (frame < frames) {
            val count = minOf(block, frames - frame)
            val chunk = out.copyOfRange(frame * channels, (frame + count) * channels)
            stage.process(chunk, count)
            chunk.copyInto(out, frame * channels)
            frame += count
        }
        return out
    }

    private fun bassBoost(db: Double) = EqualizerProfile(
        preamp = 0.0,
        bands = listOf(
            EqualizerBand(frequency = 80.0, gain = db, q = 0.7, filterType = EqualizerFilterType.LSC),
            EqualizerBand(frequency = 120.0, gain = db, q = 1.0, filterType = EqualizerFilterType.PK),
        ),
    )

    private fun samplePeakDb(buffer: FloatArray) = 20 * log10(buffer.maxOf { abs(it).toDouble() })

    @Test
    fun fullScaleMultitoneWithBassBoostStaysUnderCeiling() {
        val stage = OutputStage(rate, channels)
        stage.setProfile(bassBoost(8.0))
        val signal = tone(3.0, 60.0 to 0.4, 1000.0 to 0.3, 5000.0 to 0.2, 15000.0 to 0.1)
        val out = run(stage, signal)
        val truePeak = TruePeak.measureDb(out, channels)
        println("multitone +8 dB bass: true peak %.3f dBTP, sample peak %.3f dBFS, EQ headroom %.2f dB"
            .format(truePeak, samplePeakDb(out), stage.equalizer.headroomDb))
        assertTrue("true peak $truePeak", truePeak <= -1.0)
        assertTrue(stage.equalizer.headroomDb < -7.0)
    }

    @Test
    fun limiterAloneHoldsBoostedSineWithoutHeadroom() {
        // Even with the pre-amp cut taken away, nothing reaches the output above the ceiling.
        val stage = OutputStage(rate, channels)
        stage.equalizer.autoHeadroom = false
        stage.setProfile(bassBoost(8.0))
        val out = run(stage, tone(3.0, 60.0 to 1.0))
        val truePeak = TruePeak.measureDb(out, channels)
        println("0 dBFS 60 Hz sine, +8 dB bass, limiter only: true peak %.3f dBTP, gain reduction %.2f dB"
            .format(truePeak, stage.limiter.maxReductionDb))
        assertTrue("true peak $truePeak", truePeak <= -1.0)
    }

    @Test
    fun interSamplePeaksAreCaught() {
        // A quarter-rate sine at 45 degrees peaks 3 dB above its samples.
        // Followed by silence the length of the limiter's delay, as the end-of-stream drain plays it out:
        // cut off mid-signal instead, the output's own abrupt end would overshoot where the limiter never looked.
        val frames = rate
        val stage = OutputStage(rate, channels)
        val tail = stage.limiter.latencyFrames + TruePeak.TAPS
        val signal = FloatArray((frames + tail) * channels) {
            if (it / channels >= frames) 0f
            else (sin(PI / 2 * (it / channels) + PI / 4) / sin(PI / 4) * 0.99).coerceIn(-1.0, 1.0).toFloat()
        }
        val out = run(stage, signal)
        val truePeak = TruePeak.measureDb(out, channels)
        println("fs/4 sine, input true peak %.3f dBTP, output true peak %.3f dBTP"
            .format(TruePeak.measureDb(signal, channels), truePeak))
        assertTrue(truePeak <= -1.0)
    }

    @Test
    fun outputCarriesNoDc() {
        val stage = OutputStage(rate, channels)
        stage.setProfile(bassBoost(8.0))
        val out = run(stage, tone(4.0, 50.0 to 0.6, 3000.0 to 0.4))
        val settled = out.copyOfRange(rate * channels, out.size)
        val mean = settled.sumOf { it.toDouble() } / settled.size
        println("DC offset after limiting: %.2e".format(mean))
        assertTrue(abs(mean) < 1e-4)
    }

    @Test
    fun sliderSweepDoesNotClick() {
        val signal = tone(3.0, 90.0 to 0.5, 1000.0 to 0.4)
        val reference = OutputStage(rate, channels).also { it.setProfile(bassBoost(8.0)) }
        val steady = run(reference, signal).copyOfRange(rate * channels / 2, signal.size)

        val stage = OutputStage(rate, channels)
        val block = 240 // a new slider position every 5 ms
        val out = signal.copyOf()
        val frames = signal.size / channels
        var frame = 0
        var step = 0
        while (frame < frames) {
            val db = (step % 64).let { if (it < 32) it * 0.25 else (64 - it) * 0.25 }
            stage.setProfile(bassBoost(db))
            val chunk = out.copyOfRange(frame * channels, (frame + block) * channels)
            stage.process(chunk, block)
            chunk.copyInto(out, frame * channels)
            frame += block
            step++
        }
        // The sweep passes through every setting between flat and +8 dB; neither end may be beaten by much.
        val clean = max(secondDifference(signal), secondDifference(steady))
        val swept = secondDifference(out.copyOfRange(rate * channels / 10, out.size))
        println("largest second difference: steady %.5f, sweeping %.5f".format(clean, swept))
        assertTrue("sweep $swept vs steady $clean", swept <= clean * 1.5)
    }

    private fun secondDifference(buffer: FloatArray): Double {
        var worst = 0.0
        for (channel in 0 until channels) {
            for (i in 2 until buffer.size / channels) {
                val d = buffer[i * channels + channel] - 2.0 * buffer[(i - 1) * channels + channel] +
                    buffer[(i - 2) * channels + channel]
                worst = max(worst, abs(d))
            }
        }
        return worst
    }

    @Test
    fun crossfadeOfTwoFullScaleSongsStaysUnderCeiling() {
        // Worst case: both songs the same full-scale sine, in phase, so their peaks add exactly.
        val seconds = 4.0
        val song = tone(seconds, 220.0 to 1.0)
        val overlap = ((CrossfadeEnvelope.incomingGain(0.5f) + CrossfadeEnvelope.outgoingGain(0.5f)) *
            CrossfadeEnvelope.headroom(0.5f)).toDouble()
        val outgoing = OutputStage(rate, channels).also { it.setOverlap(overlap) }
        val incoming = OutputStage(rate, channels).also { it.setOverlap(overlap) }
        val a = run(outgoing, song)
        val b = run(incoming, song)
        val frames = song.size / channels
        val mix = FloatArray(song.size) { i ->
            val progress = (i / channels).toFloat() / frames
            val headroom = CrossfadeEnvelope.headroom(progress)
            (a[i] * CrossfadeEnvelope.outgoingGain(progress) * headroom +
                b[i] * CrossfadeEnvelope.incomingGain(progress) * headroom)
        }
        val truePeak = TruePeak.measureDb(mix, channels)
        println("two 0 dBFS songs crossfaded: overlap %.3f, mix true peak %.3f dBTP".format(overlap, truePeak))
        assertTrue("mix true peak $truePeak", truePeak <= -1.0)
    }

    @Test
    fun limiterIsTransparentBelowTheCeiling() {
        val limiter = PeakLimiter(rate, channels)
        val signal = tone(2.0, 997.0 to 0.5) // -6 dBFS
        val out = signal.copyOf()
        limiter.process(out, out.size / channels)
        println("-6 dBFS sine: gain reduction %.3f dB".format(limiter.maxReductionDb))
        assertEquals(0.0, limiter.maxReductionDb, 0.0)
        val shift = limiter.latencyFrames * channels
        for (i in shift until out.size) assertEquals(signal[i - shift], out[i], 0f)
    }

    @Test
    fun untouchedSamplesComeBackBitIdentical() {
        // No EQ, no gain, nothing near the ceiling: 16-bit samples leave exactly as they came, only delayed.
        val processor = configured()
        val input = pcm16(tone(0.5, 440.0 to 0.5))
        val output = drain(processor, input)
        val latency = PeakLimiter(rate, channels).latencyFrames * channels
        val inShorts = shorts(input)
        val outShorts = shorts(output)
        var differences = 0
        for (i in inShorts.indices) if (outShorts[i + latency] != inShorts[i]) differences++
        assertEquals(0, differences)
    }

    @Test
    fun bitPerfectBypassIsBitIdentical() {
        val processor = configured()
        processor.applyProfile(bassBoost(8.0))
        processor.normalizationDb = 3.0
        processor.forceBypass = true
        val input = pcm16(tone(0.5, 60.0 to 1.0, 9000.0 to 0.3))
        val output = drain(processor, input)
        val inBytes = ByteArray(input.remaining()).also { input.duplicate().get(it) }
        val outBytes = ByteArray(output.remaining()).also { output.get(it) }
        println("bypass: ${inBytes.size} bytes in, ${outBytes.size} out, " +
            "${inBytes.indices.count { it < outBytes.size && inBytes[it] != outBytes[it] }} differing")
        assertArrayEquals(inBytes, outBytes)
    }

    private fun configured() = CustomEqualizerAudioProcessor().apply {
        configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        @Suppress("DEPRECATION")
        flush()
    }

    private fun pcm16(signal: FloatArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(signal.size * 2).order(ByteOrder.nativeOrder())
        signal.forEach { buffer.putShort((it * 32767).toInt().toShort()) }
        buffer.flip()
        return buffer
    }

    private fun drain(processor: CustomEqualizerAudioProcessor, input: ByteBuffer): ByteBuffer {
        val collected = ByteBuffer.allocate(input.remaining() * 2).order(ByteOrder.nativeOrder())
        val source = input.duplicate().order(ByteOrder.nativeOrder())
        while (source.hasRemaining()) {
            val slice = source.slice().order(ByteOrder.nativeOrder())
            slice.limit(minOf(slice.remaining(), 4096))
            source.position(source.position() + slice.limit())
            processor.queueInput(slice)
            collected.put(processor.output)
        }
        processor.queueEndOfStream()
        processor.queueInput(ByteBuffer.allocateDirect(0))
        collected.put(processor.output)
        collected.flip()
        return collected
    }

    private fun shorts(buffer: ByteBuffer): ShortArray {
        val view = buffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        return ShortArray(view.remaining()).also { view.get(it) }
    }
}
