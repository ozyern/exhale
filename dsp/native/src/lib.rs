//! Exhale's native DSP kernels, called from Kotlin over JNI.
//!
//! Each kernel only replaces a hot inner loop. Kotlin keeps the processor
//! classes, the state machine and a pure-Kotlin fallback, so the app runs the
//! same whether or not this library loaded.

pub mod demucs;
pub mod eq;

use jni::objects::{JByteBuffer, JClass, JFloatArray};
use jni::sys::{jdouble, jint};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

/// Status codes returned to Kotlin. Anything but OK means "use the Kotlin path
/// for this buffer"; the buffers are left untouched.
const OK: jint = 0;
const BAD_ARGS: jint = -1;
const PANIC: jint = -2;

fn buffer(env: &JNIEnv, buf: &JByteBuffer) -> Option<(*mut u8, usize)> {
    let addr = env.get_direct_buffer_address(buf).ok()?;
    let cap = env.get_direct_buffer_capacity(buf).ok()?;
    if addr.is_null() {
        None
    } else {
        Some((addr, cap))
    }
}

/// `NativeDsp.nativeEqProcess`.
///
/// Reads `frames * channels` PCM16 samples from `input` at byte offset
/// `inPos`, writes as many to `output` at `outPos`, and updates the history in
/// `filterBlock` (`filterCount * eq::FILTER_STRIDE` native-order doubles).
#[no_mangle]
pub extern "system" fn Java_com_ozyern_exhale_dsp_NativeDsp_nativeEqProcess(
    env: JNIEnv,
    _class: JClass,
    input: JByteBuffer,
    in_pos: jint,
    output: JByteBuffer,
    out_pos: jint,
    frames: jint,
    channels: jint,
    filter_block: JByteBuffer,
    filter_count: jint,
    preamp: jdouble,
) -> jint {
    let Some((in_addr, in_cap)) = buffer(&env, &input) else { return BAD_ARGS };
    let Some((out_addr, out_cap)) = buffer(&env, &output) else { return BAD_ARGS };
    let Some((blk_addr, blk_cap)) = buffer(&env, &filter_block) else { return BAD_ARGS };

    if !(1..=2).contains(&channels) || frames < 0 || in_pos < 0 || out_pos < 0 || filter_count < 0 {
        return BAD_ARGS;
    }
    let (channels, frames, filter_count) = (channels as usize, frames as usize, filter_count as usize);
    let bytes = frames * channels * 2;
    let block_doubles = filter_count * eq::FILTER_STRIDE;
    if filter_count > eq::MAX_FILTERS
        || in_pos as usize + bytes > in_cap
        || out_pos as usize + bytes > out_cap
        || block_doubles * 8 > blk_cap
    {
        return BAD_ARGS;
    }

    catch_unwind(AssertUnwindSafe(|| unsafe {
        // The block buffer is a fresh allocateDirect, but copy it to an
        // aligned local array rather than trusting its alignment.
        let mut block = [0.0f64; eq::MAX_FILTERS * eq::FILTER_STRIDE];
        let block = &mut block[..block_doubles];
        std::ptr::copy_nonoverlapping(blk_addr, block.as_mut_ptr() as *mut u8, block_doubles * 8);
        eq::process_pcm16(
            in_addr.add(in_pos as usize),
            out_addr.add(out_pos as usize),
            frames,
            channels,
            block,
            preamp,
        );
        std::ptr::copy_nonoverlapping(block.as_ptr() as *const u8, blk_addr, block_doubles * 8);
        OK
    }))
    .unwrap_or(PANIC)
}

fn array_len(env: &JNIEnv, array: &JFloatArray) -> Option<usize> {
    env.get_array_length(array).ok().map(|n| n as usize)
}

/// `NativeDsp.nativeDemucsForward`.
///
/// STFT of the first `length` samples of `x`. Writes `BINS * frames` floats of
/// real part to `spec` at `reOffset` and as many of imaginary part at
/// `imOffset`, `[bin][frame]` order.
#[no_mangle]
pub extern "system" fn Java_com_ozyern_exhale_dsp_NativeDsp_nativeDemucsForward(
    env: JNIEnv,
    _class: JClass,
    x: JFloatArray,
    length: jint,
    spec: JFloatArray,
    re_offset: jint,
    im_offset: jint,
    frames: jint,
) -> jint {
    let (Some(x_len), Some(spec_len)) = (array_len(&env, &x), array_len(&env, &spec)) else { return BAD_ARGS };
    if length <= 0 || re_offset < 0 || im_offset < 0 || frames < 0 {
        return BAD_ARGS;
    }
    let (length, frames) = (length as usize, frames as usize);
    let plane = demucs::BINS * frames;
    if length > x_len
        || frames != demucs::frames(length)
        || re_offset as usize + plane > spec_len
        || im_offset as usize + plane > spec_len
    {
        return BAD_ARGS;
    }
    let mut samples = vec![0f32; length];
    if env.get_float_array_region(&x, 0, &mut samples).is_err() {
        return BAD_ARGS;
    }
    let Ok((re, im)) = catch_unwind(|| {
        let (mut re, mut im) = (vec![0f32; plane], vec![0f32; plane]);
        demucs::forward(&samples, &mut re, &mut im);
        (re, im)
    }) else {
        return PANIC;
    };
    if env.set_float_array_region(&spec, re_offset, &re).is_err()
        || env.set_float_array_region(&spec, im_offset, &im).is_err()
    {
        return BAD_ARGS;
    }
    OK
}

/// `NativeDsp.nativeDemucsInverse`.
///
/// Reads `BINS * frames` floats of real part from `spec` at `reOffset` and of
/// imaginary part at `imOffset`, and writes `length` samples to `out`.
#[no_mangle]
pub extern "system" fn Java_com_ozyern_exhale_dsp_NativeDsp_nativeDemucsInverse(
    env: JNIEnv,
    _class: JClass,
    spec: JFloatArray,
    re_offset: jint,
    im_offset: jint,
    frames: jint,
    length: jint,
    out: JFloatArray,
) -> jint {
    let (Some(spec_len), Some(out_len)) = (array_len(&env, &spec), array_len(&env, &out)) else { return BAD_ARGS };
    if length <= 0 || re_offset < 0 || im_offset < 0 || frames < 0 {
        return BAD_ARGS;
    }
    let (length, frames) = (length as usize, frames as usize);
    let plane = demucs::BINS * frames;
    if length > out_len
        || frames != demucs::frames(length)
        || re_offset as usize + plane > spec_len
        || im_offset as usize + plane > spec_len
    {
        return BAD_ARGS;
    }
    // Only the two planes this channel needs; the model's whole output is far larger.
    let (mut re, mut im) = (vec![0f32; plane], vec![0f32; plane]);
    if env.get_float_array_region(&spec, re_offset, &mut re).is_err()
        || env.get_float_array_region(&spec, im_offset, &mut im).is_err()
    {
        return BAD_ARGS;
    }
    let Ok(samples) = catch_unwind(|| {
        let mut samples = vec![0f32; length];
        demucs::inverse(&re, &im, &mut samples);
        samples
    }) else {
        return PANIC;
    };
    if env.set_float_array_region(&out, 0, &samples).is_err() {
        return BAD_ARGS;
    }
    OK
}
