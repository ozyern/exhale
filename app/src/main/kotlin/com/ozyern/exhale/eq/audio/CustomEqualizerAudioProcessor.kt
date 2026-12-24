package com.ozyern.exhale.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ozyern.exhale.eq.data.ParametricEQ
import com.ozyern.exhale.playback.EqualizerProfileParser
import com.ozyern.exhale.playback.audio.DolbyHandoff
import com.ozyern.exhale.playback.audio.output.OutputStage
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The output stage of the effects chain: parametric EQ, loudness normalization and the true-peak
 * limiter, worked out in floating point in one pass (see [OutputStage]) and only then rounded back
 * to the stream's format. It sits last in the chain so the limiter sees everything that came before.
 *
 * Under Bit Perfect, or while a track is left to the device's own renderer, the bytes pass through untouched.
 */
@UnstableApi
class CustomEqualizerAudioProcessor : BaseAudioProcessor() {

    /** Bit Perfect bypass preserves the saved profile. */
    @Volatile
    var forceBypass = false

    /** Loudness normalization for the song this player is on, in dB. */
    @Volatile
    var normalizationDb = 0.0

    @Volatile private var profile: ParametricEQ? = null
    @Volatile private var profileChanged = false

    private var stage: OutputStage? = null
    private var stageRate = 0
    private var stageChannels = 0
    private var scratch = FloatArray(0)
    private var bypassing = false
    private var tailPending = false
    private var tailTaken = false

    fun applyProfile(parametricEQ: ParametricEQ) {
        require(EqualizerProfileParser.validate(parametricEQ).isEmpty()) { "Invalid EQ profile" }
        profile = parametricEQ
        profileChanged = true
    }

    fun disable() {
        profile = null
        profileChanged = true
    }

    fun isEnabled(): Boolean = profile != null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val supported = pcm && inputAudioFormat.sampleRate > 0 && inputAudioFormat.channelCount in 1..MAX_CHANNELS
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) {
            if (tailPending) playTail()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        if (forceBypass || DolbyHandoff.active) {
            bypassing = true
            replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
            return
        }
        val stage = currentStage()
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val channels = inputAudioFormat.channelCount
        val frames = inputBuffer.remaining() / (channels * if (float) 4 else 2)
        val count = frames * channels
        if (scratch.size < count) scratch = FloatArray(count)
        if (float) {
            for (i in 0 until count) scratch[i] = clean(inputBuffer.float)
        } else {
            for (i in 0 until count) scratch[i] = inputBuffer.short / 32768f
        }
        stage.process(scratch, frames)
        val output = replaceOutputBuffer(count * (if (float) 4 else 2) + inputBuffer.remaining())
        write(stage, output, count, float)
        // A torn trailing frame can't be processed; pass it on as it came.
        output.put(inputBuffer)
        output.flip()
    }

    // The limiter holds back a couple of milliseconds, played out at the end. The pipeline repeats this call
    // until the processor has ended, so the tail is owed once per stream: owed again on every call, the old
    // track never finished and the next one waited behind it in silence.
    override fun onQueueEndOfStream() {
        if (tailTaken) return
        tailTaken = true
        tailPending = stage != null && !bypassing
    }

    override fun isEnded(): Boolean = super.isEnded() && !tailPending

    private fun playTail() {
        tailPending = false
        val stage = stage ?: return
        val channels = inputAudioFormat.channelCount
        val frames = stage.limiter.latencyFrames
        val count = frames * channels
        if (scratch.size < count) scratch = FloatArray(count)
        scratch.fill(0f, 0, count)
        stage.process(scratch, frames)
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val output = replaceOutputBuffer(count * if (float) 4 else 2)
        write(stage, output, count, float)
        output.flip()
    }

    private fun write(stage: OutputStage, output: ByteBuffer, count: Int, float: Boolean) {
        if (float) {
            for (i in 0 until count) output.putFloat(scratch[i])
        } else {
            for (i in 0 until count) output.putShort(stage.toPcm16(scratch[i]))
        }
    }

    /** A sample a decoder got wrong must not reach the filters: their memory would keep it for good. */
    private fun clean(sample: Float) = if (sample.isFinite()) sample.coerceIn(-MAX_INPUT, MAX_INPUT) else 0f

    private fun currentStage(): OutputStage {
        var stage = stage
        if (stage == null) {
            stage = OutputStage(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
            stageRate = inputAudioFormat.sampleRate
            stageChannels = inputAudioFormat.channelCount
            this.stage = stage
            profileChanged = true
        } else if (bypassing) {
            // Whatever the stage still held predates the bypass.
            stage.reset()
        }
        bypassing = false
        if (profileChanged) {
            profileChanged = false
            stage.setProfile(profile)
        }
        stage.protection = peakProtection
        stage.setOverlap(overlap)
        stage.setGainDb(normalizationDb)
        return stage
    }

    override fun onFlush() {
        val existing = stage
        if (existing != null && inputAudioFormat.sampleRate == stageRate && inputAudioFormat.channelCount == stageChannels) {
            existing.reset()
        } else {
            stage = null
        }
        bypassing = false
        tailPending = false
        tailTaken = false
    }

    override fun onReset() {
        stage = null
        scratch = FloatArray(0)
        bypassing = false
        tailPending = false
        tailTaken = false
    }

    companion object {
        private const val MAX_CHANNELS = 8
        private const val MAX_INPUT = 16f

        /** The Headroom & peak protection setting, shared by every player. */
        @Volatile
        var peakProtection = true

        /**
         * Summed gain of the songs currently playing over each other (1 when only one plays). Every
         * player's limiter lowers its ceiling by it, so a crossfade's mix can't pass the ceiling either.
         */
        @Volatile
        var overlap = 1.0
    }
}
