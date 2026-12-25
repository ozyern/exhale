package com.ozyern.exhale.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * One song's channel of the DJ mixer: a low-pass and a high-pass, bass, mid and treble, and an echo
 * that keeps repeating after the song itself has gone. 16-bit PCM; other formats pass untouched, and
 * so does everything between transitions.
 */
@UnstableApi
class TransitionFilterProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetLowPassHz: Float = OPEN_HZ

    @Volatile
    private var targetHighPassHz: Float = OFF_HZ

    private var channelCount = 0
    private var sampleRate = 0

    private var currentLowPassHz = OPEN_HZ
    private var currentHighPassHz = OFF_HZ
    private var appliedLowPassHz = Float.NaN
    private var appliedHighPassHz = Float.NaN

    private var lowState = FloatArray(0)
    private var highState = FloatArray(0)

    private val lowA1 = FloatArray(STAGES)
    private val lowA2 = FloatArray(STAGES)
    private val lowA3 = FloatArray(STAGES)
    private val highA1 = FloatArray(STAGES)
    private val highA2 = FloatArray(STAGES)
    private val highA3 = FloatArray(STAGES)
    private val highK = FloatArray(STAGES)

    fun setCutoffs(lowPassHz: Float, highPassHz: Float) {
        targetLowPassHz = (if (lowPassHz.isFinite()) lowPassHz else OPEN_HZ).coerceIn(MIN_HZ, OPEN_HZ)
        targetHighPassHz = (if (highPassHz.isFinite()) highPassHz else OFF_HZ).coerceIn(OFF_HZ, MAX_HIGH_PASS_HZ)
    }

    /** Parks the filters and flattens the EQ, gliding there. The echo is dropped by [parkEcho]. */
    fun open() {
        setCutoffs(OPEN_HZ, OFF_HZ)
        setEq(0f, 0f, 0f)
    }

    /** Takes the current settings at once, for a song that can't be heard yet. */
    fun snapToTargets() {
        snapRequested = true
    }

    @Volatile private var snapRequested = false

    /**
     * How far ahead of the speaker this channel is working, in the song's microseconds: what is set now
     * is heard that much later, while a volume set now is heard at once.
     */
    @Volatile var leadUs: Long = 0L

    private val targetDb = FloatArray(BANDS)
    private val currentDb = FloatArray(BANDS)
    private val eqCoefficients = FloatArray(BANDS * 5)
    private var eqState = FloatArray(0)

    /** Bass, mid and treble, in dB. */
    fun setEq(lowDb: Float, midDb: Float, highDb: Float) {
        targetDb[0] = lowDb.coerceIn(MIN_EQ_DB, MAX_EQ_DB)
        targetDb[1] = midDb.coerceIn(MIN_EQ_DB, MAX_EQ_DB)
        targetDb[2] = highDb.coerceIn(MIN_EQ_DB, MAX_EQ_DB)
    }

    @Volatile private var echoEngaged = false
    @Volatile private var echoTargetSend = 0f
    @Volatile private var echoTargetDry = 1f
    @Volatile private var echoSeconds = 0f
    @Volatile private var echoGeneration = 0
    @Volatile private var pendingRing: FloatArray? = null

    private var ring = FloatArray(0)
    private var seenGeneration = 0
    private var delayFrames = 0
    private var ringPosition = 0
    private var send = 0f
    private var dry = 1f
    private var echoLow = FloatArray(0)
    private var echoHigh = FloatArray(0)

    /** Set while the echo is up, so the caller knows the song's own level is this channel's to fade. */
    val isEchoing: Boolean get() = echoEngaged

    /**
     * Repeats what is fed in at [send] every [delaySeconds], while the song itself passes at [dry].
     * A new delay starts a new echo; its memory is taken here, never on the audio thread.
     */
    fun setEcho(delaySeconds: Float, send: Float, dry: Float) {
        if (!echoEngaged || delaySeconds != echoSeconds) {
            val frames = (delaySeconds.coerceIn(0f, MAX_ECHO_SECONDS_F) * sampleRate).toInt()
            pendingRing = FloatArray(frames * channelCount)
            echoSeconds = delaySeconds
            echoGeneration++
        }
        echoTargetSend = send.coerceIn(0f, 1f)
        echoTargetDry = dry.coerceIn(0f, 1f)
        echoEngaged = true
    }

    fun parkEcho() {
        echoEngaged = false
        echoTargetSend = 0f
        echoTargetDry = 1f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount !in 1..8 || inputAudioFormat.sampleRate <= 0
        ) {
            Log.w(
                TAG,
                "Transition filtering inactive: encoding=${inputAudioFormat.encoding} " +
                    "channels=${inputAudioFormat.channelCount} is not 16-bit PCM",
            )
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        // Only once flushed: until then the old track is still playing out in the old format.
        val channels = inputAudioFormat.channelCount.coerceAtLeast(0)
        val rate = inputAudioFormat.sampleRate.coerceAtLeast(0)
        // A tempo nudge flushes the chain mid-mix. The same song goes straight on, so what the filters
        // and the echo hold still belongs to it: cleared, each nudge would click and cut the repeats.
        if (channels == channelCount && rate == sampleRate && (!settled() || echoEngaged)) return
        channelCount = channels
        sampleRate = rate
        if (lowState.size != channels * STAGES * 2) {
            lowState = FloatArray(channels * STAGES * 2)
            highState = FloatArray(channels * STAGES * 2)
        }
        if (eqState.size != channels * BANDS * 2) eqState = FloatArray(channels * BANDS * 2)
        if (echoLow.size != channels) {
            echoLow = FloatArray(channels)
            echoHigh = FloatArray(channels)
        }
        clearState()
        jumpToTargets()
        seenGeneration = echoGeneration - 1
    }

    private fun clearState() {
        lowState.fill(0f)
        highState.fill(0f)
        eqState.fill(0f)
        dirty = false
    }

    private fun jumpToTargets() {
        currentLowPassHz = targetLowPassHz
        currentHighPassHz = targetHighPassHz
        targetDb.copyInto(currentDb)
        appliedLowPassHz = Float.NaN
        appliedHighPassHz = Float.NaN
        if (sampleRate > 0) updateEq()
    }

    private fun filtersParked(): Boolean = targetLowPassHz >= OPEN_HZ && targetHighPassHz <= OFF_HZ &&
        currentLowPassHz >= OPEN_HZ - SETTLED_HZ && currentHighPassHz <= OFF_HZ + SETTLED_HZ

    private fun eqFlat(): Boolean = (0 until BANDS).all { targetDb[it] == 0f && abs(currentDb[it]) < SETTLED_DB }

    private fun settled(): Boolean = filtersParked() && eqFlat()

    private var dirty = false

    override fun onReset() {
        targetLowPassHz = OPEN_HZ
        targetHighPassHz = OFF_HZ
        targetDb.fill(0f)
        currentDb.fill(0f)
        parkEcho()
        leadUs = 0L
        ring = FloatArray(0)
        channelCount = 0
        sampleRate = 0
        appliedLowPassHz = Float.NaN
        appliedHighPassHz = Float.NaN
        lowState = FloatArray(0)
        highState = FloatArray(0)
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val bytesPerFrame = BYTES_PER_SAMPLE * channelCount
        if (bytesPerFrame == 0) return
        val frameCount = inputBuffer.remaining() / bytesPerFrame
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(inputBuffer.remaining())

        if (snapRequested) {
            snapRequested = false
            jumpToTargets()
        }
        val echoing = echoEngaged
        if (settled() && !echoing) {
            // Forgotten at rest, or the next mix would open on the last one's leftovers.
            if (dirty) clearState()
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }
        dirty = true
        if (echoing && seenGeneration != echoGeneration) startEcho()

        inputBuffer.order(ByteOrder.nativeOrder())
        outputBuffer.order(ByteOrder.nativeOrder())

        val sendStep = (echoTargetSend - send) / frameCount
        val dryStep = (echoTargetDry - dry) / frameCount
        var remaining = frameCount
        while (remaining > 0) {
            val block = min(remaining, GLIDE_FRAMES)
            currentLowPassHz = glide(currentLowPassHz, targetLowPassHz)
            currentHighPassHz = glide(currentHighPassHz, targetHighPassHz)
            val lowOn = currentLowPassHz < OPEN_HZ - SETTLED_HZ
            val highOn = currentHighPassHz > OFF_HZ + SETTLED_HZ
            if (lowOn && currentLowPassHz != appliedLowPassHz) {
                updateLowCoefficients()
                appliedLowPassHz = currentLowPassHz
            }
            if (highOn && currentHighPassHz != appliedHighPassHz) {
                updateHighCoefficients()
                appliedHighPassHz = currentHighPassHz
            }
            val eqOn = !eqFlat()
            if (eqOn) glideEq()

            repeat(block) {
                if (echoing) {
                    send += sendStep
                    dry += dryStep
                }
                for (channel in 0 until channelCount) {
                    var sample = inputBuffer.short.toFloat()
                    if (lowOn) sample = lowPass(channel, sample)
                    if (highOn) sample = highPass(channel, sample)
                    if (eqOn) sample = equalize(channel, sample)
                    if (echoing) sample = echo(channel, sample)
                    outputBuffer.putShort(clampToShort(sample))
                }
                if (echoing && delayFrames > 0 && ++ringPosition == delayFrames) ringPosition = 0
            }
            remaining -= block
        }
        if (inputBuffer.hasRemaining()) outputBuffer.put(inputBuffer)
        outputBuffer.flip()
    }

    private fun startEcho() {
        seenGeneration = echoGeneration
        pendingRing?.let { ring = it }
        pendingRing = null
        delayFrames = (echoSeconds * sampleRate).toInt().coerceIn(0, ring.size / channelCount.coerceAtLeast(1))
        ring.fill(0f)
        echoLow.fill(0f)
        echoHigh.fill(0f)
        ringPosition = 0
        send = 0f
        dry = 1f
    }

    /** Each repeat comes back quieter, darker and thinner than the last, so the low end never piles up. */
    private fun echo(channel: Int, input: Float): Float {
        if (delayFrames <= 0) return input * dry
        val at = ringPosition * channelCount + channel
        val delayed = ring[at]
        echoLow[channel] += echoLowCoefficient * (delayed - echoLow[channel])
        val darker = echoLow[channel]
        echoHigh[channel] += echoHighCoefficient * (darker - echoHigh[channel])
        ring[at] = input * send + (darker - echoHigh[channel]) * ECHO_FEEDBACK
        return input * dry + delayed * ECHO_WET
    }

    private val echoLowCoefficient: Float get() = echoCoefficients[0]
    private val echoHighCoefficient: Float get() = echoCoefficients[1]
    private val echoCoefficients = FloatArray(2)

    private fun glideEq() {
        var moved = false
        for (band in 0 until BANDS) {
            val next = currentDb[band] + (targetDb[band] - currentDb[band]) * GLIDE_RATE
            val value = if (abs(targetDb[band] - next) < SETTLED_DB / 4) targetDb[band] else next
            if (value != currentDb[band]) {
                currentDb[band] = value
                moved = true
            }
        }
        if (moved) updateEq()
    }

    private fun equalize(channel: Int, input: Float): Float {
        var x = input
        for (band in 0 until BANDS) {
            val c = band * 5
            val st = (channel * BANDS + band) * 2
            val y = eqCoefficients[c] * x + eqState[st]
            eqState[st] = eqCoefficients[c + 1] * x - eqCoefficients[c + 3] * y + eqState[st + 1]
            eqState[st + 1] = eqCoefficients[c + 2] * x - eqCoefficients[c + 4] * y
            x = y
        }
        return x
    }

    /** Two shelves of slope 1 and a peak between them, from the usual audio EQ formulas. */
    private fun updateEq() {
        echoCoefficients[0] = onePole(ECHO_LOW_PASS_HZ)
        echoCoefficients[1] = onePole(ECHO_HIGH_PASS_HZ)
        shelf(0, EQ_LOW_HZ, currentDb[0], high = false)
        peak(1, EQ_MID_HZ, currentDb[1])
        shelf(2, EQ_HIGH_HZ, currentDb[2], high = true)
    }

    private fun onePole(hz: Float): Float = (1.0 - exp(-2.0 * Math.PI * hz / sampleRate)).toFloat()

    private fun peak(band: Int, hz: Float, db: Float) {
        val a = 10.0.pow(db / 40.0)
        val w = 2.0 * Math.PI * usableCutoff(hz) / sampleRate
        val alpha = sin(w) / (2.0 * EQ_MID_Q)
        store(band, 1 + alpha * a, -2 * cos(w), 1 - alpha * a, 1 + alpha / a, -2 * cos(w), 1 - alpha / a)
    }

    private fun shelf(band: Int, hz: Float, db: Float, high: Boolean) {
        val a = 10.0.pow(db / 40.0)
        val w = 2.0 * Math.PI * usableCutoff(hz) / sampleRate
        val cosW = if (high) -cos(w) else cos(w)
        val k = 2 * sqrt(a) * sin(w) / 2.0 * sqrt(2.0)
        // The high shelf is the low one mirrored, which flips the sign of the odd terms.
        val odd = if (high) -1 else 1
        store(
            band,
            a * ((a + 1) - (a - 1) * cosW + k),
            odd * 2 * a * ((a - 1) - (a + 1) * cosW),
            a * ((a + 1) - (a - 1) * cosW - k),
            (a + 1) + (a - 1) * cosW + k,
            odd * -2 * ((a - 1) + (a + 1) * cosW),
            (a + 1) + (a - 1) * cosW - k,
        )
    }

    private fun store(band: Int, b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        val c = band * 5
        eqCoefficients[c] = (b0 / a0).toFloat()
        eqCoefficients[c + 1] = (b1 / a0).toFloat()
        eqCoefficients[c + 2] = (b2 / a0).toFloat()
        eqCoefficients[c + 3] = (a1 / a0).toFloat()
        eqCoefficients[c + 4] = (a2 / a0).toFloat()
    }

    private fun glide(current: Float, target: Float): Float {
        if (abs(current - target) <= SETTLED_HZ) return target
        val from = ln(current.coerceAtLeast(MIN_HZ))
        val to = ln(target.coerceAtLeast(MIN_HZ))
        return exp(from + (to - from) * GLIDE_RATE)
    }

    private fun usableCutoff(hz: Float): Float =
        hz.coerceIn(MIN_HZ, sampleRate * MAX_CUTOFF_FRACTION)

    private fun updateLowCoefficients() {
        val g = tan(Math.PI * usableCutoff(currentLowPassHz) / sampleRate).toFloat()
        for (stage in 0 until STAGES) {
            val k = 1f / BUTTERWORTH_Q[stage]
            val a1 = 1f / (1f + g * (g + k))
            lowA1[stage] = a1
            lowA2[stage] = g * a1
            lowA3[stage] = g * (g * a1)
        }
    }

    private fun updateHighCoefficients() {
        val g = tan(Math.PI * usableCutoff(currentHighPassHz) / sampleRate).toFloat()
        for (stage in 0 until STAGES) {
            val k = 1f / BUTTERWORTH_Q[stage]
            val a1 = 1f / (1f + g * (g + k))
            highA1[stage] = a1
            highA2[stage] = g * a1
            highA3[stage] = g * (g * a1)
            highK[stage] = k
        }
    }

    private fun lowPass(channel: Int, input: Float): Float {
        var value = input
        for (stage in 0 until STAGES) {
            val i = (channel * STAGES + stage) * 2
            val ic1 = lowState[i]
            val ic2 = lowState[i + 1]
            val v3 = value - ic2
            val v1 = lowA1[stage] * ic1 + lowA2[stage] * v3
            val v2 = ic2 + lowA2[stage] * ic1 + lowA3[stage] * v3
            lowState[i] = 2f * v1 - ic1
            lowState[i + 1] = 2f * v2 - ic2
            value = v2
        }
        return value
    }

    private fun highPass(channel: Int, input: Float): Float {
        var value = input
        for (stage in 0 until STAGES) {
            val i = (channel * STAGES + stage) * 2
            val ic1 = highState[i]
            val ic2 = highState[i + 1]
            val v3 = value - ic2
            val v1 = highA1[stage] * ic1 + highA2[stage] * v3
            val v2 = ic2 + highA2[stage] * ic1 + highA3[stage] * v3
            highState[i] = 2f * v1 - ic1
            highState[i + 1] = 2f * v2 - ic2
            value -= highK[stage] * v1 + v2
        }
        return value
    }

    private fun clampToShort(value: Float): Short =
        value.coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat()).toInt().toShort()

    companion object {
        private const val TAG = "ExhaleTransitionFilter"

        const val OPEN_HZ = 20_000f

        const val OFF_HZ = 20f

        const val MAX_HIGH_PASS_HZ = 2_000f

        const val MIN_EQ_DB = -24f
        const val MAX_EQ_DB = 6f

        /** The first repeat against the song it echoes, and what each one keeps of the one before. */
        const val ECHO_WET = 0.5f
        const val ECHO_FEEDBACK = 0.4f

        private const val ECHO_LOW_PASS_HZ = 3_500f
        private const val ECHO_HIGH_PASS_HZ = 250f
        private const val MAX_ECHO_SECONDS_F = 1f

        private const val BANDS = 3
        private const val EQ_LOW_HZ = 250f
        private const val EQ_MID_HZ = 1_000f
        private const val EQ_MID_Q = 0.6
        private const val EQ_HIGH_HZ = 4_000f
        private const val SETTLED_DB = 0.05f

        private const val MIN_HZ = 10f
        private const val BYTES_PER_SAMPLE = 2

        private const val STAGES = 2

        private val BUTTERWORTH_Q = floatArrayOf(0.54120f, 1.30656f)

        private const val GLIDE_FRAMES = 64

        private const val GLIDE_RATE = 0.05f

        private const val SETTLED_HZ = 1f

        private const val MAX_CUTOFF_FRACTION = 0.45f
    }
}

interface TransitionFilters {
    fun incoming(lowPassHz: Float, highPassHz: Float)

    fun outgoing(lowPassHz: Float, highPassHz: Float)

    fun open() {
        incoming(TransitionFilterProcessor.OPEN_HZ, TransitionFilterProcessor.OFF_HZ)
        outgoing(TransitionFilterProcessor.OPEN_HZ, TransitionFilterProcessor.OFF_HZ)
    }

    object None : TransitionFilters {
        override fun incoming(lowPassHz: Float, highPassHz: Float) = Unit
        override fun outgoing(lowPassHz: Float, highPassHz: Float) = Unit
    }
}
