//! Parametric EQ kernel: a cascade of biquads over interleaved PCM16.
//!
//! This is a port of the inner loop of `CustomEqualizerAudioProcessor`. The
//! arithmetic follows the Kotlin version operation for operation (same order,
//! f64 throughout, no fused multiply-add), so the output matches it sample for
//! sample. The one exception is `tanh` in the soft clipper, which may differ in
//! the last bit of an f64. That is far below one PCM16 step.
//!
//! Filter design (coefficients) stays in Kotlin, in `EqualizerBiquadFilter`.
//! Only the per-sample work moves here.

/// Doubles per filter in the filter block: `b0 b1 b2 a1 a2`, then the history
/// `x1L x2L y1L y2L x1R x2R y1R y2R`.
pub const FILTER_STRIDE: usize = 13;
const COEFFS: usize = 5;

#[derive(Clone, Copy)]
struct Biquad {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
}

#[derive(Clone, Copy, Default)]
struct History {
    x1: f64,
    x2: f64,
    y1: f64,
    y2: f64,
}

impl Biquad {
    #[inline(always)]
    fn process(&self, h: &mut History, input: f64) -> f64 {
        let output = self.b0 * input + self.b1 * h.x1 + self.b2 * h.x2 - self.a1 * h.y1 - self.a2 * h.y2;
        h.x2 = h.x1;
        h.x1 = input;
        h.y2 = h.y1;
        h.y1 = output;
        output
    }
}

#[inline(always)]
fn soft_clip(x: f64) -> f64 {
    const T: f64 = 0.9;
    if x > T {
        T + (1.0 - T) * ((x - T) / (1.0 - T)).tanh()
    } else if x < -T {
        -(T + (1.0 - T) * ((-x - T) / (1.0 - T)).tanh())
    } else {
        x
    }
}

#[inline(always)]
fn to_pcm16(sample: f64) -> i16 {
    // Same as Kotlin's coerceIn(...).toInt().toShort(): clamp, then truncate
    // toward zero. NaN becomes 0 in both.
    (soft_clip(sample) * 32768.0).clamp(-32768.0, 32767.0) as i32 as i16
}

/// Runs `frames` frames of interleaved PCM16 through the filter cascade.
///
/// `block` holds `FILTER_STRIDE` doubles per filter; the history part is read
/// at the start and written back at the end, so state carries across calls.
///
/// # Safety
/// `input` and `output` must be valid for `frames * channels` i16 reads and
/// writes respectively. Neither needs to be aligned.
pub unsafe fn process_pcm16(
    input: *const u8,
    output: *mut u8,
    frames: usize,
    channels: usize,
    block: &mut [f64],
    preamp: f64,
) {
    let count = block.len() / FILTER_STRIDE;
    // Small fixed-size scratch: a profile never has anywhere near this many
    // bands, and the caller rejects one that does.
    let mut filters = [Biquad { b0: 0.0, b1: 0.0, b2: 0.0, a1: 0.0, a2: 0.0 }; MAX_FILTERS];
    let mut left = [History::default(); MAX_FILTERS];
    let mut right = [History::default(); MAX_FILTERS];
    for i in 0..count {
        let f = &block[i * FILTER_STRIDE..(i + 1) * FILTER_STRIDE];
        filters[i] = Biquad { b0: f[0], b1: f[1], b2: f[2], a1: f[3], a2: f[4] };
        let s = &f[COEFFS..];
        left[i] = History { x1: s[0], x2: s[1], y1: s[2], y2: s[3] };
        right[i] = History { x1: s[4], x2: s[5], y1: s[6], y2: s[7] };
    }
    let filters = &filters[..count];

    let input = input as *const i16;
    let output = output as *mut i16;
    if channels == 2 {
        for frame in 0..frames {
            let mut l = input.add(frame * 2).read_unaligned() as f64 / 32768.0;
            let mut r = input.add(frame * 2 + 1).read_unaligned() as f64 / 32768.0;
            for (i, f) in filters.iter().enumerate() {
                l = f.process(&mut left[i], l);
                r = f.process(&mut right[i], r);
            }
            output.add(frame * 2).write_unaligned(to_pcm16(l * preamp));
            output.add(frame * 2 + 1).write_unaligned(to_pcm16(r * preamp));
        }
    } else {
        for frame in 0..frames {
            let mut l = input.add(frame).read_unaligned() as f64 / 32768.0;
            for (i, f) in filters.iter().enumerate() {
                l = f.process(&mut left[i], l);
            }
            output.add(frame).write_unaligned(to_pcm16(l * preamp));
        }
    }

    for i in 0..count {
        let s = &mut block[i * FILTER_STRIDE + COEFFS..(i + 1) * FILTER_STRIDE];
        let (l, r) = (left[i], right[i]);
        s.copy_from_slice(&[l.x1, l.x2, l.y1, l.y2, r.x1, r.x2, r.y1, r.y2]);
    }
}

pub const MAX_FILTERS: usize = 64;

#[cfg(test)]
mod tests {
    use super::*;

    fn run(input: &[i16], channels: usize, block: &mut [f64], preamp: f64) -> Vec<i16> {
        let mut out = vec![0i16; input.len()];
        unsafe {
            process_pcm16(
                input.as_ptr() as *const u8,
                out.as_mut_ptr() as *mut u8,
                input.len() / channels,
                channels,
                block,
                preamp,
            );
        }
        out
    }

    #[test]
    fn identity_filter_keeps_samples() {
        let mut block = [0.0; FILTER_STRIDE];
        block[0] = 1.0;
        let input = [32767, -32768, 30000, -30000, 0, 1];
        // 32767 and -32768 pass through the soft clipper; compare against it.
        let out = run(&input, 2, &mut block, 1.0);
        assert_eq!(out[4], 0);
        assert_eq!(out[5], 1);
        assert_eq!(out[0], to_pcm16(32767.0 / 32768.0));
    }

    #[test]
    fn preamp_halves() {
        let mut block: [f64; 0] = [];
        let out = run(&[10000], 1, &mut block, 0.5);
        assert_eq!(out[0], 5000);
    }

    #[test]
    fn history_carries_across_calls() {
        // y[n] = x[n] + 0.5 * y[n-1]
        let mut block = [0.0; FILTER_STRIDE];
        block[0] = 1.0;
        block[3] = -0.5;
        let whole = run(&[8000, 0, 0, 0], 1, &mut block.clone(), 1.0);
        let mut split = run(&[8000, 0], 1, &mut block, 1.0);
        split.extend(run(&[0, 0], 1, &mut block, 1.0));
        assert_eq!(whole, split);
        assert_eq!(whole, vec![8000, 4000, 2000, 1000]);
    }

    #[test]
    fn stereo_channels_are_independent() {
        let mut block = [0.0; FILTER_STRIDE];
        block[0] = 1.0;
        block[3] = -0.5;
        let out = run(&[8000, 0, 0, 0], 2, &mut block, 1.0);
        assert_eq!(out, vec![8000, 0, 4000, 0]);
    }
}
