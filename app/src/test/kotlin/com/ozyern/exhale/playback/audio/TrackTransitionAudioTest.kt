/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import com.ozyern.exhale.eq.audio.CustomEqualizerAudioProcessor
import com.ozyern.exhale.eq.data.ParametricEQ
import com.ozyern.exhale.eq.data.ParametricEQBand
import com.ozyern.exhale.playback.EightDAudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** The player's whole effects chain, run through the pipeline the audio sink uses, from one track into the next. */
class TrackTransitionAudioTest {

    private val eq = CustomEqualizerAudioProcessor()
    private val filter = DjFilterAudioProcessor()
    private val tail = DjTailAudioProcessor()
    private val delay = DelayAudioProcessor()
    private val ambience = DjAmbienceAudioProcessor()
    private val vocal = VocalSuppressionAudioProcessor()
    private val spatial = SpatialAudioProcessor()

    private val pipeline = AudioProcessingPipeline(
        ImmutableList.of(
            SilenceDetectorAudioProcessor(onLongSilence = {}),
            LosslessStallWatchdogAudioProcessor(onStallDetected = {}),
            TrackAnalyzerAudioProcessor(onAnalysisReady = {}, analysisEnabled = { false }),
            spatial,
            vocal,
            EightDAudioProcessor(),
            filter,
            tail,
            delay,
            ambience,
            eq,
        ),
    )

    @After
    fun restoreShared() {
        EightDAudioProcessor.enabled = false
        CustomEqualizerAudioProcessor.overlap = 1.0
        DolbyHandoff.active = false
    }

    @Test
    fun `draining for a format change finishes`() {
        start(44_100)
        assertAudible(play(44_100))
        pipeline.configure(format(48_000))
        drain()
        pipeline.flush()
        assertAudible(play(48_000))
    }

    @Test
    fun `every sample rate change comes out audible`() {
        eq.applyProfile(ParametricEQ(-3.0, listOf(ParametricEQBand(80.0, 6.0), ParametricEQBand(9_000.0, 4.0))))
        spatial.enabled = true
        EightDAudioProcessor.enabled = true
        start(44_100)
        for (rate in listOf(44_100, 48_000, 96_000, 44_100, 192_000, 44_100)) {
            pipeline.configure(format(rate))
            drain()
            pipeline.flush()
            assertAudible(play(rate))
        }
    }

    @Test
    fun `a new format waiting its turn leaves the old track alone`() {
        spatial.enabled = true
        EightDAudioProcessor.enabled = true
        start(44_100)
        play(44_100)
        val before = rms(play(44_100))
        pipeline.configure(format(96_000, channels = 1))
        assertEquals(before, rms(play(44_100)), before * 0.35)
        drain()
        pipeline.flush()
        assertAudible(play(96_000, channels = 1))
    }

    @Test
    fun `empty and repeated flushes stay audible`() {
        start(48_000)
        repeat(20) { pipeline.flush() }
        assertAudible(play(48_000))
        repeat(5) {
            pipeline.queueInput(tone(48_000, 2, 16))
            pipeline.flush()
        }
        assertAudible(play(48_000))
    }

    @Test
    fun `a transition cut short does not follow the next track`() {
        start(44_100)
        tail.startTapeStop(50)
        delay.wetMix = 0.4f
        delay.frozen = true
        delay.dryLevel = 0f
        ambience.wetMix = 0.5f
        play(44_100)
        pipeline.configure(format(48_000))
        drain()
        pipeline.flush()
        assertAudible(play(48_000))
    }

    @Test
    fun `reset and reuse stays audible`() {
        start(44_100)
        play(44_100)
        pipeline.reset()
        start(96_000)
        assertAudible(play(96_000))
    }

    @Test
    fun `bad samples and a bad gain never outlive the buffer they came in`() {
        eq.applyProfile(ParametricEQ(0.0, listOf(ParametricEQBand(80.0, 6.0), ParametricEQBand(1_000.0, -4.0))))
        eq.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        eq.flush()
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 3e38f)) {
            eq.queueInput(floats(4_800) { if (it == 1_000) bad else wave(it, 48_000) })
            assertTrue(floatsOf(eq.output).all { it.isFinite() })
            val after = ArrayList<Float>()
            repeat(10) {
                eq.queueInput(floats(4_800) { wave(it, 48_000) })
                after += floatsOf(eq.output)
            }
            assertTrue(after.all { it.isFinite() })
            assertTrue(rms(after.takeLast(9_600)) > 0.02)
        }
        eq.normalizationDb = Double.NaN
        eq.queueInput(floats(4_800) { wave(it, 48_000) })
        eq.output
        eq.normalizationDb = 0.0
        eq.queueInput(floats(4_800) { wave(it, 48_000) })
        assertTrue(rms(floatsOf(eq.output)) > 0.02)
    }

    private fun format(rate: Int, channels: Int = 2) = AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT)

    private fun start(rate: Int) {
        pipeline.configure(format(rate))
        pipeline.flush()
    }

    /** The last three tenths of half a second of tone, past every fade-in. */
    private fun play(rate: Int, channels: Int = 2): List<Float> {
        val out = ArrayList<Float>()
        repeat(10) {
            val input = tone(rate, channels, rate / 20)
            while (input.hasRemaining()) {
                pipeline.queueInput(input)
                read(out)
            }
        }
        return out.takeLast(rate * channels * 3 / 10)
    }

    /** What the sink does before it takes on a new format. It must end within the effects' longest tail. */
    private fun drain() {
        pipeline.queueEndOfStream()
        val out = ArrayList<Float>()
        var turns = 0
        while (!pipeline.isEnded) {
            read(out)
            assertTrue("the old track never finishes draining", ++turns < 2_000)
        }
        assertTrue(out.all { it.isFinite() })
    }

    private fun read(into: MutableList<Float>) {
        val buffer = pipeline.output.order(ByteOrder.nativeOrder())
        while (buffer.remaining() >= 2) into += buffer.short / 32768f
    }

    private fun assertAudible(samples: List<Float>) {
        assertTrue(samples.all { it.isFinite() })
        assertTrue("silent: ${rms(samples)}", rms(samples) > 0.02)
    }

    private fun rms(samples: List<Float>) = sqrt(samples.sumOf { it.toDouble() * it } / samples.size.coerceAtLeast(1))

    private fun wave(frame: Int, rate: Int) = (sin(2 * PI * 440 * frame / rate) * 0.3).toFloat()

    private fun tone(rate: Int, channels: Int, frames: Int): ByteBuffer =
        ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.nativeOrder()).apply {
            repeat(frames) { frame ->
                repeat(channels) { channel -> putShort((wave(frame, rate) * (1f - channel * 0.3f) * 32767).toInt().toShort()) }
            }
            flip()
        }

    private fun floats(frames: Int, sample: (Int) -> Float): ByteBuffer =
        ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder()).apply {
            repeat(frames) { val value = sample(it); putFloat(value); putFloat(value) }
            flip()
        }

    private fun floatsOf(buffer: ByteBuffer): List<Float> =
        buffer.order(ByteOrder.nativeOrder()).asFloatBuffer().let { view -> List(view.remaining()) { view.get() } }
}
