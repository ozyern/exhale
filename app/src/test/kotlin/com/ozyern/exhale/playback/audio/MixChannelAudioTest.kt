package com.ozyern.exhale.playback.audio

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.ozyern.exhale.playback.TransitionFilterProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MixChannelAudioTest {
    private val rate = 44_100
    private val format = AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)
    private val channel = TransitionFilterProcessor().apply {
        configure(format)
        flush()
    }

    private fun tone(hz: Double, seconds: Double, level: Double = 8_000.0) =
        ShortArray((rate * seconds).toInt() * 2) { (level * sin(2 * PI * hz * (it / 2) / rate)).toInt().toShort() }

    private fun run(samples: ShortArray): ShortArray {
        val out = ShortArray(samples.size)
        var at = 0
        while (at < samples.size) {
            val n = minOf(2_048, samples.size - at)
            val buffer = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until n) buffer.putShort(samples[at + i])
            buffer.flip()
            channel.queueInput(buffer)
            val made = channel.output.order(ByteOrder.nativeOrder())
            for (i in 0 until n) out[at + i] = made.short
            at += n
        }
        return out
    }

    private fun rms(samples: ShortArray, from: Double, to: Double): Double {
        val a = (rate * from).toInt() * 2
        val b = (rate * to).toInt() * 2
        var sum = 0.0
        for (i in a until b) sum += samples[i].toDouble() * samples[i]
        return sqrt(sum / (b - a))
    }

    private fun changeDb(hz: Double): Double {
        val input = tone(hz, 1.0)
        return 20 * log10(rms(run(input), 0.5, 1.0) / rms(input, 0.5, 1.0))
    }

    @Test
    fun atRestNotOneSampleChanges() {
        val input = tone(440.0, 0.5)
        assertTrue(input.contentEquals(run(input)))
    }

    @Test
    fun takingOutTheBassLeavesTheRest() {
        channel.setEq(-12f, 0f, 0f)
        assertEquals(-12.0, changeDb(60.0), 1.0)
        assertEquals(0.0, changeDb(4_000.0), 0.5)
    }

    @Test
    fun eachBandMovesItsOwnRange() {
        channel.setEq(0f, 0f, -8f)
        assertEquals(-8.0, changeDb(12_000.0), 1.0)
        assertEquals(0.0, changeDb(100.0), 0.5)
        channel.setEq(0f, -6f, 0f)
        assertEquals(-6.0, changeDb(1_000.0), 0.7)
    }

    @Test
    fun theEchoRepeatsInTimeAndDiesAway() {
        channel.setEcho(0.5f, 1f, 1f)
        val burst = tone(1_000.0, 0.1) + ShortArray(rate * 2 * 3)
        val out = run(burst)
        val first = rms(out, 0.5, 0.6)
        val second = rms(out, 1.0, 1.1)
        val third = rms(out, 1.5, 1.6)
        assertTrue("first $first", first > 500)
        assertTrue("$first $second $third", second in first * 0.25..first * 0.45 && third in second * 0.25..second * 0.45)
        assertTrue("between repeats", rms(out, 0.75, 0.95) < first * 0.02)
    }

    @Test
    fun theSongCanGoWhileItsEchoStays() {
        channel.setEcho(0.5f, 1f, 1f)
        run(tone(1_000.0, 0.2))
        channel.setEcho(0.5f, 0f, 0f)
        val out = run(tone(1_000.0, 1.5))
        // Its dry level has gone and the repeat of what was fed remains.
        assertTrue(rms(out, 0.31, 0.45) > 500)
        assertTrue(rms(out, 0.1, 0.25) < 60)
    }

    @Test
    fun aTempoNudgeDoesNotCutTheEcho() {
        channel.setEcho(0.5f, 1f, 1f)
        run(tone(1_000.0, 0.2))
        channel.flush()
        val out = run(ShortArray(rate * 2))
        assertTrue(rms(out, 0.32, 0.45) > 500)
    }

    @Test
    fun lettingGoReturnsToUntouchedSound() {
        channel.setCutoffs(400f, 20f)
        channel.setEq(-12f, 0f, -8f)
        channel.setEcho(0.25f, 0.8f, 0.5f)
        run(tone(440.0, 0.5))
        channel.open()
        channel.parkEcho()
        channel.snapToTargets()
        assertFalse(channel.isEchoing)
        val input = tone(440.0, 0.5)
        assertTrue(input.contentEquals(run(input)))
    }

    @Test
    fun lettingGoGraduallyNeverClicks() {
        channel.setEq(-12f, 0f, 0f)
        run(tone(60.0, 0.5))
        channel.open()
        val out = run(tone(60.0, 1.0))
        val step = (4 until out.size step 2).maxOf { abs(out[it] - out[it - 2]) }
        assertTrue("step $step", step < 200)
    }
}
