package com.ozyern.exhale.eq

import com.ozyern.exhale.playback.EqualizerProfileParser
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.ozyern.exhale.eq.audio.CustomEqualizerAudioProcessor
import com.ozyern.exhale.eq.data.ParametricEQ
import com.ozyern.exhale.eq.data.ParametricEQBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CustomEqualizerAudioProcessorTest {
    @Test
    fun `preamp applies even without any filters below nyquist`() {
        val processor = CustomEqualizerAudioProcessor()
        processor.applyProfile(ParametricEQ(-6.020599913, listOf(ParametricEQBand(16000.0, 6.0))))
        processor.configure(AudioProcessor.AudioFormat(22050, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        // Well past the 25 ms a new tuning takes to fade in; dither moves it by up to one either way.
        assertEquals(5000.0, played(processor, *IntArray(2205) { 10000 })[1500].toDouble(), 2.0)
    }

    @Test
    fun `flat tuning leaves samples under the ceiling unchanged`() {
        val quiet = intArrayOf(12000, -12000, 9000, -9000)
        assertEquals(quiet.toList(), played(flat(), *quiet).take(4))
    }

    @Test
    fun `full scale is held under the ceiling, and left alone without peak protection`() {
        val loud = intArrayOf(32767, -32768, 30000, -30000)
        assertTrue(played(flat(), *loud).all { it in -29205..29205 })
        CustomEqualizerAudioProcessor.peakProtection = false
        try {
            assertEquals(loud.toList(), played(flat(), *loud).take(4))
        } finally {
            CustomEqualizerAudioProcessor.peakProtection = true
        }
    }

    @Test
    fun `profile is rebuilt for sample rate changes`() {
        val profile = ParametricEQ(-6.0, listOf(ParametricEQBand(1000.0, 6.0, 2.0)))
        val reused = CustomEqualizerAudioProcessor().apply {
            applyProfile(profile)
            configure(AudioProcessor.AudioFormat(44100, 1, C.ENCODING_PCM_16BIT))
            flush()
            queueInput(samples(10000, 0, 0, 0))
            output
            flush()
            configure(AudioProcessor.AudioFormat(96000, 1, C.ENCODING_PCM_16BIT))
            flush()
        }
        val fresh = CustomEqualizerAudioProcessor().apply {
            applyProfile(profile)
            configure(AudioProcessor.AudioFormat(96000, 1, C.ENCODING_PCM_16BIT))
            flush()
        }
        reused.queueInput(samples(10000, 0, 0, 0))
        fresh.queueInput(samples(10000, 0, 0, 0))
        assertEquals(fresh.output, reused.output)
    }

    @Test
    fun `bit perfect bypass is exact and restores tuning`() {
        val processor = CustomEqualizerAudioProcessor().apply {
            configure(AudioProcessor.AudioFormat(48000, 1, C.ENCODING_PCM_16BIT))
            flush()
            applyProfile(ParametricEQ(-6.0, listOf(ParametricEQBand(1000.0, 0.0))))
            forceBypass = true
        }
        processor.queueInput(samples(30000, -30000))
        assertEquals(samples(30000, -30000), processor.output)
        processor.forceBypass = false
        processor.queueInput(samples(10000))
        assertTrue(processor.output.order(ByteOrder.nativeOrder()).short.toInt() < 6000)
    }

    @Test
    fun `non finite frequency gain and bandwidth are rejected`() {
        assertTrue(EqualizerProfileParser.validate(ParametricEQ(0.0, listOf(ParametricEQBand(Double.NaN, 0.0)))).isNotEmpty())
        assertTrue(EqualizerProfileParser.validate(ParametricEQ(0.0, listOf(ParametricEQBand(1000.0, Double.POSITIVE_INFINITY)))).isNotEmpty())
        assertTrue(EqualizerProfileParser.validate(ParametricEQ(0.0, listOf(ParametricEQBand(1000.0, 0.0, Double.NaN)))).isNotEmpty())
    }

    private fun flat() = CustomEqualizerAudioProcessor().apply {
        configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        flush()
        applyProfile(ParametricEQ(0.0, listOf(ParametricEQBand(1000.0, 0.0))))
    }

    /** Everything [processor] plays for [values], from the first sound on: the limiter runs a moment behind. */
    private fun played(processor: CustomEqualizerAudioProcessor, vararg values: Int): List<Int> {
        val heard = mutableListOf<Int>()
        fun drain() {
            val shorts = processor.output.order(ByteOrder.nativeOrder()).asShortBuffer()
            while (shorts.hasRemaining()) heard += shorts.get().toInt()
        }
        processor.queueInput(samples(*values))
        drain()
        processor.queueEndOfStream()
        processor.queueInput(samples())
        drain()
        return heard.dropWhile { it == 0 }
    }

    private fun samples(vararg values: Int) = ByteBuffer.allocateDirect(values.size * 2).order(ByteOrder.nativeOrder()).apply {
        values.forEach { putShort(it.toShort()) }
        flip()
    }
}
