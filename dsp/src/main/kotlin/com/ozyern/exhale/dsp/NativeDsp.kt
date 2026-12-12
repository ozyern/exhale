package com.ozyern.exhale.dsp

import java.nio.ByteBuffer

/**
 * JNI surface over the Rust DSP kernels in `dsp/native`.
 *
 * Loading is best effort: on a build without the library, or an ABI it was not
 * built for, [available] is false and callers keep their Kotlin path.
 */
object NativeDsp {

    /** Doubles per filter in an EQ filter block: 5 coefficients, then 8 of history. */
    const val EQ_FILTER_STRIDE = 13
    const val EQ_MAX_FILTERS = 64

    val available: Boolean = try {
        System.loadLibrary("exhale_dsp")
        true
    } catch (_: Throwable) {
        false
    }

    /**
     * Runs [frames] frames of interleaved native-order PCM16 through the EQ.
     *
     * Every buffer must be direct. Positions are byte offsets; neither buffer's
     * position is moved. Returns 0 on success; anything else means nothing was
     * consumed and the caller should process the buffer itself.
     */
    @JvmStatic
    external fun nativeEqProcess(
        input: ByteBuffer,
        inPos: Int,
        output: ByteBuffer,
        outPos: Int,
        frames: Int,
        channels: Int,
        filterBlock: ByteBuffer,
        filterCount: Int,
        preamp: Double,
    ): Int

    /**
     * Demucs STFT of the first [length] samples of [x]: writes `2048 * frames`
     * floats of real part to [spec] at [reOffset] and of imaginary part at
     * [imOffset], `[bin][frame]` order. Returns 0 on success; on anything else
     * [spec] may be partly written and the caller should redo it in Kotlin.
     */
    @JvmStatic
    external fun nativeDemucsForward(
        x: FloatArray,
        length: Int,
        spec: FloatArray,
        reOffset: Int,
        imOffset: Int,
        frames: Int,
    ): Int

    /**
     * Inverse of [nativeDemucsForward]: reads the planes at [reOffset] and
     * [imOffset] of [spec] and writes [length] samples to [out]. Returns 0 on
     * success; on anything else [out] is untouched.
     */
    @JvmStatic
    external fun nativeDemucsInverse(
        spec: FloatArray,
        reOffset: Int,
        imOffset: Int,
        frames: Int,
        length: Int,
        out: FloatArray,
    ): Int
}
