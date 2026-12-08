//! WASAPI shared-mode capture of one microphone and one loopback stream.

use std::collections::VecDeque;
use std::path::Path;
use std::thread;
use std::time::{Duration, Instant};

use anyhow::{anyhow, Context, Result};
use serde::Serialize;
use wasapi::{
    initialize_mta, AudioCaptureClient, AudioClient, Device, DeviceEnumerator, Direction,
    SampleType, StreamMode, WaveFormat,
};

use super::Args;

const RATE: u32 = 48_000;
const CHANNELS: usize = 2;
const BYTES_PER_FRAME: usize = CHANNELS * 4;
/// Loopback delivers nothing while nothing plays. Gaps longer than this are
/// filled with silence so both files stay on the same timeline.
const GAP_TOLERANCE_S: f64 = 0.3;

#[derive(Debug, Default, Serialize)]
struct StreamReport {
    channel: String,
    devices: Vec<String>,
    recorded_s: f64,
    padded_silence_s: f64,
    /// WASAPI data-discontinuity flags: audio was lost.
    discontinuities: u32,
    rms_dbfs: f32,
    peak_dbfs: f32,
    events: Vec<String>,
    error: Option<String>,
}

/// Which endpoint a stream follows.
#[derive(Clone, Copy)]
enum Source {
    Microphone,
    Loopback,
}

impl Source {
    fn endpoint(self) -> Direction {
        match self {
            Source::Microphone => Direction::Capture,
            Source::Loopback => Direction::Render,
        }
    }
}

struct OpenStream {
    client: AudioClient,
    capture: AudioCaptureClient,
    id: String,
}

fn default_device(source: Source) -> Result<Device> {
    DeviceEnumerator::new()
        .and_then(|e| e.get_default_device(source.endpoint()))
        .map_err(|e| anyhow!("no default device: {e}"))
}

fn open(source: Source, report: &mut StreamReport) -> Result<OpenStream> {
    let device = default_device(source)?;
    let name = device.get_friendlyname().unwrap_or_else(|_| "?".into());
    let id = device.get_id()?;
    let mut client = device.get_iaudioclient()?;
    let format = WaveFormat::new(32, 32, SampleType::Float, RATE as usize, CHANNELS, None);
    // Capturing from a render device puts the stream in loopback mode.
    client.initialize_client(
        &format,
        Direction::Capture,
        StreamMode::PollingShared {
            autoconvert: true,
            buffer_duration_hns: 2_000_000, // 200 ms
        },
        None,
    )?;
    let capture = client.get_audiocaptureclient()?;
    client.start_stream()?;
    report.devices.push(name);
    Ok(OpenStream {
        client,
        capture,
        id,
    })
}

fn record(source: Source, duration: Duration, report: &mut StreamReport) -> Result<Vec<f32>> {
    initialize_mta()
        .ok()
        .context("initialising COM on the capture thread")?;
    let mut stream = Some(open(source, report)?);
    let mut mono: Vec<f32> = Vec::new();
    let mut queue: VecDeque<u8> = VecDeque::new();
    let started = Instant::now();
    let mut next_device_check = started;

    while started.elapsed() < duration {
        thread::sleep(Duration::from_millis(10));
        let now = Instant::now();

        // Follow the default device, e.g. when a headset is plugged in.
        if now >= next_device_check {
            next_device_check = now + Duration::from_secs(1);
            let current = default_device(source).and_then(|d| Ok(d.get_id()?)).ok();
            let changed = match (&stream, &current) {
                (Some(open), Some(id)) => open.id != *id,
                (None, Some(_)) => true,
                _ => false,
            };
            if changed {
                if let Some(old) = stream.take() {
                    let _ = old.client.stop_stream();
                }
                match open(source, report) {
                    Ok(new) => {
                        report.events.push(format!(
                            "{:.1} s: reopened on the new default device",
                            started.elapsed().as_secs_f64()
                        ));
                        stream = Some(new);
                    }
                    Err(e) => report.events.push(format!(
                        "{:.1} s: reopen failed: {e:#}",
                        started.elapsed().as_secs_f64()
                    )),
                }
            }
        }

        let mut failed = None;
        if let Some(open) = &stream {
            if let Err(e) = drain(&open.capture, &mut queue, report) {
                failed = Some(e);
            }
        }
        if let Some(e) = failed {
            report.events.push(format!(
                "{:.1} s: stream lost: {e:#}",
                started.elapsed().as_secs_f64()
            ));
            stream = None;
            queue.clear();
        }

        let frames = queue.len() / BYTES_PER_FRAME;
        if frames > 0 {
            let samples: Vec<f32> = queue
                .drain(..frames * BYTES_PER_FRAME)
                .collect::<Vec<u8>>()
                .as_chunks::<4>()
                .0
                .iter()
                .map(|b| f32::from_le_bytes(*b))
                .collect();
            pad(&mut mono, started, frames, report);
            mono.extend(lekha_audio::mix_to_mono(&samples, CHANNELS));
        }
    }
    pad(&mut mono, started, 0, report);
    if let Some(open) = stream {
        let _ = open.client.stop_stream();
    }
    Ok(mono)
}

/// Insert silence if the stream has fallen behind the clock.
fn pad(mono: &mut Vec<f32>, started: Instant, incoming: usize, report: &mut StreamReport) {
    let expected = (started.elapsed().as_secs_f64() * f64::from(RATE)) as usize;
    let missing = expected.saturating_sub(mono.len() + incoming);
    let seconds = missing as f64 / f64::from(RATE);
    if seconds > GAP_TOLERANCE_S {
        mono.resize(mono.len() + missing, 0.0);
        report.padded_silence_s += seconds;
    }
}

fn drain(
    capture: &AudioCaptureClient,
    queue: &mut VecDeque<u8>,
    report: &mut StreamReport,
) -> Result<()> {
    while capture.get_next_packet_size()?.unwrap_or(0) > 0 {
        let info = capture.read_from_device_to_deque(queue)?;
        if info.flags.data_discontinuity {
            report.discontinuities += 1;
        }
    }
    Ok(())
}

fn capture_to_file(source: Source, channel: &str, duration: Duration, path: &Path) -> StreamReport {
    let mut report = StreamReport {
        channel: channel.into(),
        ..StreamReport::default()
    };
    let outcome = record(source, duration, &mut report).and_then(|mono| {
        let resampled = lekha_audio::resample(&mono, RATE, lekha_audio::SAMPLE_RATE)?;
        report.recorded_s = resampled.len() as f64 / f64::from(lekha_audio::SAMPLE_RATE);
        let (rms, peak) = lekha_audio::level_dbfs(&resampled);
        report.rms_dbfs = rms;
        report.peak_dbfs = peak;
        lekha_audio::write_wav_16k_mono(path, &resampled)
    });
    if let Err(e) = outcome {
        report.error = Some(format!("{e:#}"));
    }
    report
}

pub fn run(args: &Args) -> Result<()> {
    let home = spikes::home_dir();
    let out = args
        .out
        .clone()
        .unwrap_or_else(|| home.join("spike-results"));
    std::fs::create_dir_all(&out)?;
    initialize_mta().ok().context("initialising COM")?;
    let duration = Duration::from_secs(args.seconds);

    let mut jobs = vec![(
        Source::Microphone,
        "me",
        if args.sample {
            home.join("sample_60s.wav")
        } else {
            out.join("me.wav")
        },
    )];
    if !args.sample {
        jobs.push((Source::Loopback, "others", out.join("others.wav")));
    }

    println!("Recording for {} seconds...", args.seconds);
    let handles: Vec<_> = jobs
        .into_iter()
        .map(|(source, channel, path)| {
            println!("  {channel} -> {}", path.display());
            thread::spawn(move || capture_to_file(source, channel, duration, &path))
        })
        .collect();
    let reports = handles
        .into_iter()
        .map(|h| h.join().map_err(|_| anyhow!("a capture thread panicked")))
        .collect::<Result<Vec<_>>>()?;

    for r in &reports {
        println!(
            "\n{}: {:.1} s, RMS {:.1} dBFS, peak {:.1} dBFS, {} discontinuities, {:.1} s padded",
            r.channel, r.recorded_s, r.rms_dbfs, r.peak_dbfs, r.discontinuities, r.padded_silence_s
        );
        println!("  devices: {}", r.devices.join(" -> "));
        for event in &r.events {
            println!("  {event}");
        }
        if let Some(error) = &r.error {
            println!("  FAILED: {error}");
        }
    }
    if args.sample {
        return Ok(());
    }
    spikes::report(&out, "loopback", &reports)
}
