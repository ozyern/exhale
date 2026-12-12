package com.ozyern.exhale.eq.audio

import com.ozyern.exhale.playback.EqualizerProfileParser
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ozyern.exhale.dsp.NativeDsp
import com.ozyern.exhale.eq.data.ParametricEQ
import com.ozyern.exhale.eq.data.ParametricEQBand
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Custom audio processor for ExoPlayer that applies parametric EQ using biquad filters
 * Uses ParametricEQ format from AutoEQ project
 */
@UnstableApi
@SuppressWarnings("Deprecated")
class CustomEqualizerAudioProcessor : AudioProcessor {

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var pendingFormat = AudioProcessor.AudioFormat.NOT_SET
    @Volatile private var equalizerEnabled = false

    /** Bit Perfect bypass preserves the saved profile. */
    @Volatile
    var forceBypass = false

    private var processingBuffer: ByteBuffer = EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = EMPTY_BUFFER
    private var inputEnded = false

    private var filters: List<BiquadFilter> = emptyList()

    /**
     * The same filters laid out for the Rust kernel: per filter, the five
     * coefficients and then its history. Null when the kernel is unavailable,
     * in which case [filters] process every sample in Kotlin.
     */
    private var filterBlock: ByteBuffer? = null
    private var nativeScratch: ByteBuffer = EMPTY_BUFFER
    private var nativeFailed = false
    private var preampGain: Double = 1.0  // Linear preamp gain multiplier
    private var pendingProfile: ParametricEQ? = null

    companion object {
        private const val TAG = "CustomEqualizerAudioProcessor"
        private val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }

    /**
     * Apply an EQ profile
     */
    @Synchronized
    fun applyProfile(parametricEQ: ParametricEQ) {
        require(EqualizerProfileParser.validate(parametricEQ).isEmpty()) { "Invalid EQ profile" }
        // Retain the profile so a new sample rate rebuilds every coefficient.
        pendingProfile = parametricEQ
        if (sampleRate <= 0 || encoding != C.ENCODING_PCM_16BIT || channelCount !in 1..2) {
            Timber.tag(TAG)
                .d("Audio processor not configured yet. Storing profile as pending with ${parametricEQ.bands.size} bands")
            return
        }

        preampGain = 10.0.pow(parametricEQ.preamp / 20.0)

        createFilters(parametricEQ.bands)
        equalizerEnabled = true

        resetFilters()

        Timber.tag(TAG)
            .d("Applied EQ profile with ${filters.size} bands and ${parametricEQ.preamp} dB preamp")
    }

    /**
     * Disable the equalizer
     */
    @Synchronized
    fun disable() {
        equalizerEnabled = false
        setFilters(emptyList())
        preampGain = 1.0
        pendingProfile = null
        Timber.tag(TAG).d("Equalizer disabled")
    }

    fun isEnabled(): Boolean = equalizerEnabled

    /** Builds enabled bands below Nyquist using PK, LSC, or HSC filters. */
    private fun createFilters(bands: List<ParametricEQBand>) {
        if (sampleRate == 0) {
            Timber.tag(TAG).w("Cannot create filters: sample rate not set")
            return
        }

        // Filter out disabled bands and frequencies above Nyquist limit
        setFilters(bands
            .filter { it.enabled && it.gain != 0.0 && it.frequency < sampleRate / 2.0 }
            .map { band ->
                BiquadFilter(
                    sampleRate = sampleRate,
                    frequency = band.frequency,
                    gain = band.gain,
                    q = band.q,
                    filterType = band.filterType
                )
            })

        Timber.tag(TAG)
            .d("Created ${filters.size} biquad filters from ${bands.size} bands (PK/LSC/HSC)")
    }

    @Synchronized
    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    private fun applyFormat() {
        sampleRate = pendingFormat.sampleRate
        channelCount = pendingFormat.channelCount
        encoding = pendingFormat.encoding
        if (!supports(pendingFormat)) {
            setFilters(emptyList())
            return
        }
        pendingProfile?.let { profile ->
            preampGain = 10.0.pow(profile.preamp / 20.0)
            createFilters(profile.bands)
            equalizerEnabled = true
        }
    }

    private fun setFilters(newFilters: List<BiquadFilter>) {
        filters = newFilters
        filterBlock = if (NativeDsp.available && !nativeFailed && newFilters.size <= NativeDsp.EQ_MAX_FILTERS) {
            ByteBuffer.allocateDirect(newFilters.size * NativeDsp.EQ_FILTER_STRIDE * Double.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
                .apply {
                    val doubles = asDoubleBuffer()
                    newFilters.forEach { filter ->
                        doubles.put(filter.coefficients())
                        doubles.position(doubles.position() + NativeDsp.EQ_FILTER_STRIDE - 5)
                    }
                }
        } else {
            null
        }
    }

    /** Clears the history of every filter, on both the Kotlin and the native side. */
    private fun resetFilters() {
        filters.forEach { it.reset() }
        val block = filterBlock ?: return
        val doubles = block.asDoubleBuffer()
        for (index in filters.indices) {
            val history = index * NativeDsp.EQ_FILTER_STRIDE + 5
            for (slot in history until history + NativeDsp.EQ_FILTER_STRIDE - 5) doubles.put(slot, 0.0)
        }
    }

    private fun supports(format: AudioProcessor.AudioFormat): Boolean =
        format.encoding == C.ENCODING_PCM_16BIT && format.sampleRate > 0 && format.channelCount in 1..2

    override fun isActive(): Boolean = supports(pendingFormat) && !forceBypass

    @Synchronized
    override fun queueInput(inputBuffer: ByteBuffer) {
        inputBuffer.order(ByteOrder.nativeOrder())
        val inputSize = inputBuffer.remaining()
        if (inputSize == 0) return
        if (forceBypass || com.ozyern.exhale.playback.audio.DolbyHandoff.active || !equalizerEnabled || channelCount !in 1..2 ||
            encoding != C.ENCODING_PCM_16BIT || (filters.isEmpty() && preampGain == 1.0)
        ) {
            outputBuffer = inputBuffer.slice().order(ByteOrder.nativeOrder())
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val output = replaceOutputBuffer(inputSize)

        processAudioBuffer16Bit(inputBuffer, output)
        output.flip()
    }

    private fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (processingBuffer.capacity() < size) {
            processingBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        } else {
            processingBuffer.clear()
        }
        outputBuffer = processingBuffer
        return outputBuffer
    }

    /** Softens peaks above 0.9 without changing quieter samples. */
    private fun softClip(x: Double): Double {
        val threshold = 0.9
        return when {
            x > threshold -> threshold + (1 - threshold) * tanh((x - threshold) / (1 - threshold))
            x < -threshold -> -(threshold + (1 - threshold) * tanh((-x - threshold) / (1 - threshold)))
            else -> x
        }
    }

    private fun toPcm16Sample(sample: Double): Short =
        (softClip(sample) * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort()

    private fun processAudioBuffer16Bit(input: ByteBuffer, output: ByteBuffer) {
        if (processNative(input, output)) return
        val frames = input.remaining() / (Short.SIZE_BYTES * channelCount)
        repeat(frames) {
            var left = input.short / 32768.0
            var right = if (channelCount == 2) input.short / 32768.0 else 0.0
            for (index in filters.indices) {
                val filter = filters[index]
                left = filter.processSample(left)
                if (channelCount == 2) right = filter.processRightSample(right)
            }
            output.putShort(toPcm16Sample(left * preampGain))
            if (channelCount == 2) output.putShort(toPcm16Sample(right * preampGain))
        }
        output.put(input)
    }

    /**
     * Runs the buffer through the Rust kernel. Returns false, having consumed
     * nothing, when the kernel is unavailable or refuses the call.
     */
    private fun processNative(input: ByteBuffer, output: ByteBuffer): Boolean {
        val block = filterBlock ?: return false
        val frameBytes = Short.SIZE_BYTES * channelCount
        val frames = input.remaining() / frameBytes
        val bytes = frames * frameBytes
        val source = if (input.isDirect) {
            input
        } else {
            if (nativeScratch.capacity() < bytes) {
                nativeScratch = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            }
            nativeScratch.clear()
            nativeScratch.put(input.duplicate().limit(input.position() + bytes) as ByteBuffer)
            nativeScratch.flip()
            nativeScratch
        }
        val status = NativeDsp.nativeEqProcess(
            source, source.position(), output, output.position(),
            frames, channelCount, block, filters.size, preampGain,
        )
        if (status != 0) {
            // Stay on the Kotlin path from here on. Its filters start from an empty
            // history, so this costs at most a faint click, once.
            Timber.tag(TAG).w("Native EQ failed with status $status; using the Kotlin path")
            nativeFailed = true
            filterBlock = null
            return false
        }
        input.position(input.position() + bytes)
        output.position(output.position() + bytes)
        output.put(input)
        return true
    }

    override fun getOutput(): ByteBuffer {
        // queueInput flips this buffer before exposing it here.
        val buffer = outputBuffer
        outputBuffer = EMPTY_BUFFER
        return buffer
    }

    override fun isEnded(): Boolean {
        return inputEnded && outputBuffer.remaining() == 0
    }

    @Deprecated("Deprecated in Java")
    @Synchronized
    override fun flush() {
        outputBuffer = EMPTY_BUFFER
        inputEnded = false
        applyFormat()

        resetFilters()
    }

    @Synchronized
    override fun reset() {
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        @Suppress("DEPRECATION")
        flush()
        processingBuffer = EMPTY_BUFFER
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
        resetFilters()
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }
}
