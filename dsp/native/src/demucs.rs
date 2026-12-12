//! Demucs' spectrogram framing, ported from `DemucsStft.kt`.
//!
//! 4096 Hann window, 1024 hop, reflect padding of 1536 on the left, Nyquist bin
//! dropped, 1/sqrt(n) scaling, two lead and trail frames in the overlap-add
//! normalisation. Layout is the one the ONNX model uses: `[bin][frame]`, real
//! and imaginary parts in separate planes.
//!
//! The Kotlin version runs a scalar radix-2 FFT. This one uses realfft
//! (rustfft, NEON on arm64), which computes only the half spectrum a real
//! signal needs. Results match the Kotlin path to float rounding, not bit for
//! bit, since the FFT's order of operations differs.

use realfft::num_complex::Complex32;
use realfft::{ComplexToReal, RealFftPlanner, RealToComplex};
use std::sync::{Arc, OnceLock};

pub const N_FFT: usize = 4096;
pub const HOP: usize = 1024;
pub const BINS: usize = 2048;
const PAD: usize = HOP / 2 * 3;
const LEAD_FRAMES: isize = 2;

struct Plans {
    forward: Arc<dyn RealToComplex<f32>>,
    inverse: Arc<dyn ComplexToReal<f32>>,
    window: Vec<f32>,
}

fn plans() -> &'static Plans {
    static PLANS: OnceLock<Plans> = OnceLock::new();
    PLANS.get_or_init(|| {
        let mut planner = RealFftPlanner::<f32>::new();
        Plans {
            forward: planner.plan_fft_forward(N_FFT),
            inverse: planner.plan_fft_inverse(N_FFT),
            // Same as Kotlin: computed in f64, stored as f32.
            window: (0..N_FFT)
                .map(|n| (0.5 - 0.5 * (2.0 * std::f64::consts::PI * n as f64 / N_FFT as f64).cos()) as f32)
                .collect(),
        }
    })
}

pub fn frames(length: usize) -> usize {
    length.div_ceil(HOP)
}

fn reflect(index: isize, length: usize) -> usize {
    let len = length as isize;
    let i = if index < 0 {
        -index
    } else if index >= len {
        2 * (len - 1) - index
    } else {
        index
    };
    i.clamp(0, len - 1) as usize
}

/// One channel of `x` to `re` and `im`, each `BINS * frames(x.len())` long.
pub fn forward(x: &[f32], re: &mut [f32], im: &mut [f32]) {
    let length = x.len();
    let frames = frames(length);
    assert!(length > 0 && re.len() == BINS * frames && im.len() == BINS * frames);
    let p = plans();
    let scale = 1.0 / (N_FFT as f32).sqrt();
    let mut input = p.forward.make_input_vec();
    let mut spectrum = p.forward.make_output_vec();
    let mut scratch = p.forward.make_scratch_vec();
    for f in 0..frames {
        let start = (f * HOP) as isize - PAD as isize;
        for (n, slot) in input.iter_mut().enumerate() {
            *slot = x[reflect(start + n as isize, length)] * p.window[n];
        }
        p.forward
            .process_with_scratch(&mut input, &mut spectrum, &mut scratch)
            .expect("forward FFT buffers are planner-sized");
        for bin in 0..BINS {
            re[bin * frames + f] = spectrum[bin].re * scale;
            im[bin * frames + f] = spectrum[bin].im * scale;
        }
    }
}

/// Inverse of [`forward`]: overlap-adds `[bin][frame]` spectra into `out`.
pub fn inverse(re: &[f32], im: &[f32], out: &mut [f32]) {
    let length = out.len();
    let frames = frames(length);
    assert!(length > 0 && re.len() == BINS * frames && im.len() == BINS * frames);
    let p = plans();
    let total = frames * HOP + 2 * PAD;
    let mut acc = vec![0f32; total + N_FFT];
    let mut norm = vec![0f32; total + N_FFT];
    let offset = N_FFT / 2;
    let unscale = (N_FFT as f32).sqrt();
    // realfft's inverse is unnormalised; Kotlin's ifft divides by N.
    let scale = 1.0 / N_FFT as f32;
    let mut spectrum = p.inverse.make_input_vec();
    let mut time = p.inverse.make_output_vec();
    let mut scratch = p.inverse.make_scratch_vec();
    for f in -LEAD_FRAMES..frames as isize + LEAD_FRAMES {
        let position = (f * HOP as isize + offset as isize) as usize;
        if f >= 0 && (f as usize) < frames {
            let f = f as usize;
            for bin in 0..BINS {
                spectrum[bin] = Complex32::new(re[bin * frames + f] * unscale, im[bin * frames + f] * unscale);
            }
            // The Kotlin path leaves the Nyquist bin at zero, and the imaginary
            // part of DC never reaches the real output it keeps.
            spectrum[0].im = 0.0;
            spectrum[BINS] = Complex32::new(0.0, 0.0);
            p.inverse
                .process_with_scratch(&mut spectrum, &mut time, &mut scratch)
                .expect("inverse FFT buffers are planner-sized");
            for n in 0..N_FFT {
                acc[position + n] += time[n] * scale * p.window[n];
            }
        }
        for n in 0..N_FFT {
            norm[position + n] += p.window[n] * p.window[n];
        }
    }
    for (i, sample) in out.iter_mut().enumerate() {
        let at = PAD + i + offset;
        *sample = if norm[at] > 1e-6 { acc[at] / norm[at] } else { 0.0 };
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn signal(length: usize) -> Vec<f32> {
        (0..length)
            .map(|i| (0.3 * (i as f64 * 0.03).sin() + 0.2 * (i as f64 * 0.17).sin()) as f32)
            .collect()
    }

    #[test]
    fn round_trip_restores_the_signal() {
        for length in [HOP * 10, HOP * 10 + 333, 343_980] {
            let x = signal(length);
            let frames = frames(length);
            let (mut re, mut im) = (vec![0.0; BINS * frames], vec![0.0; BINS * frames]);
            forward(&x, &mut re, &mut im);
            let mut out = vec![0.0; length];
            inverse(&re, &im, &mut out);
            let worst = x.iter().zip(&out).map(|(a, b)| (a - b).abs()).fold(0.0, f32::max);
            assert!(worst < 1e-4, "length {length}: worst error {worst}");
        }
    }

    #[test]
    fn pure_tone_lands_in_its_bin() {
        let length = HOP * 16;
        // Bin 64 exactly: 64 cycles per window.
        let x: Vec<f32> = (0..length)
            .map(|i| (2.0 * std::f64::consts::PI * 64.0 * i as f64 / N_FFT as f64).sin() as f32)
            .collect();
        let frames = frames(length);
        let (mut re, mut im) = (vec![0.0; BINS * frames], vec![0.0; BINS * frames]);
        forward(&x, &mut re, &mut im);
        let f = frames / 2;
        let mag = |bin: usize| (re[bin * frames + f].powi(2) + im[bin * frames + f].powi(2)).sqrt();
        let peak = (0..BINS).max_by(|&a, &b| mag(a).total_cmp(&mag(b))).unwrap();
        assert_eq!(peak, 64);
    }
}
