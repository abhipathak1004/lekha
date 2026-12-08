//! 128-bin log-mel features, matching the exported Nemotron preprocessor.
//!
//! The preprocessor graph has a dynamic shape, which the NPU cannot compile, so
//! the features are computed here. The parameters follow the Apache-2.0
//! reference in FluidInference/eddy-audio, and `spike-nemotron` checks the output
//! against the preprocessor graph on the CPU.

use std::sync::Arc;

use realfft::{RealFftPlanner, RealToComplex};

const N_FFT: usize = 512;
const WINDOW: usize = 400; // 25 ms at 16 kHz
pub const HOP: usize = 160; // 10 ms at 16 kHz
const PREEMPHASIS: f32 = 0.97;
const LOG_GUARD: f32 = 6e-8;

pub struct MelFeaturizer {
    bins: usize,
    window: Vec<f32>,
    /// `bins` rows of `N_FFT / 2 + 1` weights.
    filters: Vec<f32>,
    fft: Arc<dyn RealToComplex<f32>>,
}

/// Slaney mel scale, as librosa with `htk=False`.
fn hz_to_mel(hz: f64) -> f64 {
    let (linear, break_hz) = (200.0 / 3.0, 1000.0);
    if hz < break_hz {
        hz / linear
    } else {
        break_hz / linear + (hz / break_hz).ln() / (6.4_f64.ln() / 27.0)
    }
}

fn mel_to_hz(mel: f64) -> f64 {
    let (linear, break_hz) = (200.0 / 3.0, 1000.0);
    let break_mel = break_hz / linear;
    if mel < break_mel {
        linear * mel
    } else {
        break_hz * ((6.4_f64.ln() / 27.0) * (mel - break_mel)).exp()
    }
}

impl MelFeaturizer {
    pub fn new(sample_rate: u32, bins: usize) -> Self {
        let mut window = vec![0.0; N_FFT];
        let offset = (N_FFT - WINDOW) / 2;
        for i in 0..WINDOW {
            let phase = std::f64::consts::TAU * i as f64 / (WINDOW - 1) as f64;
            window[offset + i] = (0.5 - 0.5 * phase.cos()) as f32;
        }

        let nyquist = f64::from(sample_rate) / 2.0;
        let max_mel = hz_to_mel(nyquist);
        let edges: Vec<f64> = (0..bins + 2)
            .map(|i| mel_to_hz(max_mel * i as f64 / (bins + 1) as f64))
            .collect();
        let frequencies = N_FFT / 2 + 1;
        let mut filters = vec![0.0; bins * frequencies];
        for (bin, row) in filters.chunks_exact_mut(frequencies).enumerate() {
            let (low, centre, high) = (edges[bin], edges[bin + 1], edges[bin + 2]);
            let area = 2.0 / (high - low);
            for (k, weight) in row.iter_mut().enumerate() {
                let hz = nyquist * k as f64 / (frequencies - 1) as f64;
                let slope = ((hz - low) / (centre - low)).min((high - hz) / (high - centre));
                *weight = (slope.max(0.0) * area) as f32;
            }
        }

        Self {
            bins,
            window,
            filters,
            fft: RealFftPlanner::new().plan_fft_forward(N_FFT),
        }
    }

    /// Features for one chunk, laid out bin by bin (`bins * frames`), with
    /// `frames = 1 + len / HOP`. As in the preprocessor, frames from index
    /// `len / HOP` onwards are left at zero.
    pub fn compute(&self, audio: &[f32]) -> (Vec<f32>, usize) {
        let frames = 1 + audio.len() / HOP;
        let valid = audio.len() / HOP;
        let mut out = vec![0.0; self.bins * frames];

        let mut emphasised = audio.to_vec();
        for i in 1..audio.len() {
            emphasised[i] = audio[i] - PREEMPHASIS * audio[i - 1];
        }

        let mut input = self.fft.make_input_vec();
        let mut spectrum = self.fft.make_output_vec();
        for frame in 0..valid {
            // Frames are centred: the signal is zero-padded by N_FFT / 2.
            let start = (frame * HOP) as isize - (N_FFT / 2) as isize;
            for (t, value) in input.iter_mut().enumerate() {
                let sample = usize::try_from(start + t as isize)
                    .ok()
                    .and_then(|i| emphasised.get(i))
                    .copied()
                    .unwrap_or(0.0);
                *value = sample * self.window[t];
            }
            self.fft
                .process(&mut input, &mut spectrum)
                .expect("FFT buffers have the planned lengths");

            for (bin, row) in self.filters.chunks_exact(spectrum.len()).enumerate() {
                let energy: f32 = row
                    .iter()
                    .zip(&spectrum)
                    .map(|(w, c)| w * c.norm_sqr())
                    .sum();
                out[bin * frames + frame] = (energy + LOG_GUARD).ln();
            }
        }
        (out, frames)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn shape_and_silence() {
        let mel = MelFeaturizer::new(16_000, 128);
        let (features, frames) = mel.compute(&vec![0.0; 17_920]);
        assert_eq!(frames, 113);
        assert_eq!(features.len(), 128 * 113);
        assert!((features[0] - LOG_GUARD.ln()).abs() < 1e-4);
        assert_eq!(features[112], 0.0, "the masked last frame stays zero");
    }

    #[test]
    fn a_tone_peaks_in_the_matching_bin() {
        let mel = MelFeaturizer::new(16_000, 128);
        let tone: Vec<f32> = (0..3200)
            .map(|i| (std::f32::consts::TAU * 1000.0 * i as f32 / 16_000.0).sin())
            .collect();
        let (features, frames) = mel.compute(&tone);
        let loudest = (0..128)
            .max_by(|&a, &b| features[a * frames + 10].total_cmp(&features[b * frames + 10]))
            .unwrap();
        // 1 kHz is mel 15 of about 45.2 at an 8 kHz ceiling, so near bin 42.
        assert!((40..=44).contains(&loudest), "peak at bin {loudest}");
    }
}
