//! Audio helpers shared by capture, the spikes and evaluation.
//!
//! Everything downstream works on 16 kHz mono `f32`. The `AudioSource` trait,
//! `FileSource` and WASAPI capture arrive in Phase 1.

use std::path::Path;

use anyhow::{bail, Context, Result};
use rubato::audioadapter_buffers::direct::InterleavedSlice;
use rubato::{Fft, FixedSync, Resampler};

/// The sample rate every speech model here expects.
pub const SAMPLE_RATE: u32 = 16_000;

/// Average interleaved channels into one.
pub fn mix_to_mono(interleaved: &[f32], channels: usize) -> Vec<f32> {
    if channels <= 1 {
        return interleaved.to_vec();
    }
    interleaved
        .chunks_exact(channels)
        .map(|frame| frame.iter().sum::<f32>() / channels as f32)
        .collect()
}

/// Resample a whole mono clip.
pub fn resample(mono: &[f32], from_hz: u32, to_hz: u32) -> Result<Vec<f32>> {
    if from_hz == to_hz || mono.is_empty() {
        return Ok(mono.to_vec());
    }
    let mut resampler =
        Fft::<f32>::new(from_hz as usize, to_hz as usize, 1024, 1, FixedSync::Input)
            .context("creating the resampler")?;
    let input = InterleavedSlice::new(mono, 1, mono.len()).context("wrapping the input")?;
    let output = resampler
        .process_all(&input, mono.len(), None)
        .context("resampling")?;
    Ok(output.take_data())
}

/// Read any PCM or float WAV file as 16 kHz mono.
pub fn read_wav_16k_mono(path: &Path) -> Result<Vec<f32>> {
    let mut reader =
        hound::WavReader::open(path).with_context(|| format!("opening {}", path.display()))?;
    let spec = reader.spec();
    let samples: Vec<f32> = match spec.sample_format {
        hound::SampleFormat::Float => reader.samples::<f32>().collect::<Result<_, _>>()?,
        hound::SampleFormat::Int => {
            if spec.bits_per_sample > 32 {
                bail!("unsupported WAV bit depth {}", spec.bits_per_sample);
            }
            let scale = (1_i64 << (spec.bits_per_sample - 1)) as f32;
            reader
                .samples::<i32>()
                .map(|s| s.map(|v| v as f32 / scale))
                .collect::<Result<_, _>>()?
        }
    };
    let mono = mix_to_mono(&samples, usize::from(spec.channels));
    resample(&mono, spec.sample_rate, SAMPLE_RATE)
}

/// Write 16 kHz mono samples as 16-bit PCM.
pub fn write_wav_16k_mono(path: &Path, samples: &[f32]) -> Result<()> {
    let spec = hound::WavSpec {
        channels: 1,
        sample_rate: SAMPLE_RATE,
        bits_per_sample: 16,
        sample_format: hound::SampleFormat::Int,
    };
    let mut writer = hound::WavWriter::create(path, spec)
        .with_context(|| format!("creating {}", path.display()))?;
    for &sample in samples {
        let value = (sample.clamp(-1.0, 1.0) * f32::from(i16::MAX)).round() as i16;
        writer.write_sample(value)?;
    }
    writer.finalize()?;
    Ok(())
}

/// RMS and peak level in dB relative to full scale.
pub fn level_dbfs(samples: &[f32]) -> (f32, f32) {
    let to_db = |v: f32| 20.0 * v.max(1e-9).log10();
    let peak = samples.iter().fold(0.0_f32, |m, s| m.max(s.abs()));
    let mean_square = samples.iter().map(|s| s * s).sum::<f32>() / samples.len().max(1) as f32;
    (to_db(mean_square.sqrt()), to_db(peak))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tone(hz: f32, rate: u32, seconds: f32) -> Vec<f32> {
        (0..(rate as f32 * seconds) as usize)
            .map(|i| 0.5 * (std::f32::consts::TAU * hz * i as f32 / rate as f32).sin())
            .collect()
    }

    #[test]
    fn mixes_stereo_to_mono() {
        assert_eq!(mix_to_mono(&[1.0, 0.0, 0.5, 0.5], 2), vec![0.5, 0.5]);
    }

    #[test]
    fn resampling_keeps_duration_and_level() {
        let out = resample(&tone(440.0, 48_000, 1.0), 48_000, SAMPLE_RATE).unwrap();
        assert!((out.len() as i64 - 16_000).abs() <= 2, "got {}", out.len());
        let (rms, _) = level_dbfs(&out[1000..15_000]);
        assert!((rms - -9.03).abs() < 0.2, "rms {rms}");
    }

    #[test]
    fn wav_round_trip() {
        let path = std::env::temp_dir().join(format!("lekha-audio-{}.wav", std::process::id()));
        let original = tone(200.0, SAMPLE_RATE, 0.25);
        write_wav_16k_mono(&path, &original).unwrap();
        let read = read_wav_16k_mono(&path).unwrap();
        std::fs::remove_file(&path).unwrap();
        assert_eq!(read.len(), original.len());
        assert!(read
            .iter()
            .zip(&original)
            .all(|(a, b)| (a - b).abs() < 1e-3));
    }
}
