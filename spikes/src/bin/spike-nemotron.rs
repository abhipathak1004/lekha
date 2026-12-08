//! Spike 0.3: streaming Nemotron 3.5 on NPU, GPU and CPU.

use std::path::{Path, PathBuf};
use std::time::Instant;

use anyhow::{ensure, Context, Result};
use clap::Parser;
use lekha_asr::nemotron::{Devices, MelFeaturizer, Metadata, Nemotron};
use openvino::{Core, DeviceType, ElementType, RwPropertyKey, Shape, Tensor};
use spikes::RunResult;

const SAMPLE: &str = "sample_60s.wav";

#[derive(Parser, Clone)]
struct Args {
    /// 16 kHz speech to transcribe (default: sample_60s.wav beside the exe).
    #[arg(long)]
    audio: Option<PathBuf>,
    /// Folder holding the model folders.
    #[arg(long)]
    models: Option<PathBuf>,
    /// Folder for results, patched graphs and the compile cache.
    #[arg(long)]
    out: Option<PathBuf>,
    /// Language code such as en or hi (default: auto).
    #[arg(long)]
    lang: Option<String>,
    /// Run only this model folder name...
    #[arg(long, requires = "device")]
    model: Option<String>,
    /// ...on this device, or ENCODER+DECODER such as NPU+CPU.
    #[arg(long, requires = "model")]
    device: Option<String>,
    /// Do not print the transcription.
    #[arg(long)]
    no_text: bool,
    /// Internal: run one combination in this process.
    #[arg(long, hide = true)]
    child: bool,
}

fn main() -> Result<()> {
    let args = Args::parse();
    let home = spikes::home_dir();
    let audio = args.audio.clone().unwrap_or_else(|| home.join(SAMPLE));
    let models = args.models.clone().unwrap_or_else(|| home.join("models"));
    let out = args
        .out
        .clone()
        .unwrap_or_else(|| home.join("spike-results"));

    if args.child {
        return child(&args, &audio, &models, &out);
    }
    ensure!(
        audio.is_file(),
        "no audio at {}. Record one with record-sample.cmd, or pass --audio",
        audio.display()
    );

    let runs: Vec<(String, String)> = match (&args.device, &args.model) {
        (Some(device), Some(model)) => vec![(device.clone(), model.clone())],
        _ => ["nemotron35-int8", "nemotron35-fp16"]
            .into_iter()
            .filter(|model| models.join(model).is_dir())
            .flat_map(|model| {
                ["NPU", "NPU+CPU", "GPU", "CPU"].map(|d| (d.to_string(), model.to_string()))
            })
            .collect(),
    };
    ensure!(
        !runs.is_empty(),
        "no nemotron35-int8 or nemotron35-fp16 folder in {}",
        models.display()
    );

    let mut results = Vec::new();
    for (device, model) in runs {
        println!("\n=== {device}: {model}");
        let mut child_args: Vec<String> = [
            "--child",
            "--device",
            &device,
            "--model",
            &model,
            "--audio",
            &audio.to_string_lossy(),
            "--models",
            &models.to_string_lossy(),
            "--out",
            &out.to_string_lossy(),
        ]
        .map(String::from)
        .to_vec();
        if let Some(lang) = &args.lang {
            child_args.extend(["--lang".into(), lang.clone()]);
        }
        if args.no_text {
            child_args.push("--no-text".into());
        }
        let result = spikes::run_isolated(
            &child_args,
            RunResult {
                device,
                precision: spikes::precision_of(&model),
                model,
                ..RunResult::default()
            },
        );
        if let Some(error) = &result.error {
            println!("FAILED: {error}");
        }
        results.push(result);
    }

    spikes::print_table(&results);
    spikes::report(&out, "nemotron", &results)
}

fn child(args: &Args, audio: &Path, models: &Path, out: &Path) -> Result<()> {
    let device = args.device.clone().context("--device is required")?;
    let model = args.model.clone().context("--model is required")?;
    let mut result = RunResult {
        device,
        precision: spikes::precision_of(&model),
        model: model.clone(),
        ..RunResult::default()
    };
    if let Err(e) = measure(args, &mut result, &models.join(&model), audio, out) {
        result.error = Some(format!("{e:#}"));
    }
    spikes::emit(&result)
}

fn measure(
    args: &Args,
    result: &mut RunResult,
    model_dir: &Path,
    audio: &Path,
    out: &Path,
) -> Result<()> {
    ensure!(
        model_dir.is_dir(),
        "model folder {} is missing",
        model_dir.display()
    );
    let pcm = lekha_audio::read_wav_16k_mono(audio)?;
    result.audio_s = pcm.len() as f64 / f64::from(lekha_audio::SAMPLE_RATE);

    let devices = match result.device.split_once('+') {
        Some((encoder, decoder)) => Devices {
            encoder: encoder.into(),
            decoder: decoder.into(),
        },
        None => Devices::all(&result.device),
    };
    let work = out.join("work").join(format!(
        "{}-{}",
        result.device,
        model_dir.file_name().unwrap_or_default().to_string_lossy()
    ));
    let _ = std::fs::remove_dir_all(&work);

    lekha_devices::init_runtime()?;
    let new_core = || -> Result<Core> {
        let mut core = Core::new()?;
        if lekha_devices::properties_supported() {
            let cache = work.join("ov_cache").to_string_lossy().into_owned();
            for device in [&devices.encoder, &devices.decoder] {
                // Not every plugin accepts a cache; the compile still works.
                let _ = core.set_property(
                    &DeviceType::from(device.as_str()),
                    &RwPropertyKey::CacheDir,
                    &cache,
                );
            }
        }
        Ok(core)
    };

    let start = Instant::now();
    let first = Nemotron::load(&mut new_core()?, model_dir, &devices, &work)?;
    result.load_first_s = Some(start.elapsed().as_secs_f64());
    drop(first);
    let start = Instant::now();
    let mut core = new_core()?;
    let mut model = Nemotron::load(&mut core, model_dir, &devices, &work)?;
    result.load_cached_s = Some(start.elapsed().as_secs_f64());
    result.notes.push(format!(
        "BitwiseNot layers rewritten for the NPU: {}",
        model.patched_layers
    ));

    if result.device == "CPU" {
        match mel_difference(&mut core, model_dir, model.metadata(), &pcm) {
            Ok((mean, max)) => result.notes.push(format!(
                "log-mel vs preprocessor graph: mean difference {mean:.4}, max {max:.4}"
            )),
            Err(e) => result.notes.push(format!("mel check failed: {e:#}")),
        }
    }

    // Feed the clip one chunk at a time, as live capture would.
    let chunk = model.metadata().chunk_samples();
    let chunk_s = chunk as f64 / f64::from(lekha_audio::SAMPLE_RATE);
    let mut slowest = 0.0_f64;
    let mut stream = model.stream(args.lang.as_deref())?;
    let start = Instant::now();
    for piece in pcm.chunks(chunk) {
        let step = Instant::now();
        stream.accept(piece)?;
        slowest = slowest.max(step.elapsed().as_secs_f64());
    }
    stream.finish()?;
    let wall = start.elapsed().as_secs_f64();
    result.wall_s = Some(wall);
    result.rtf = Some(wall / result.audio_s);

    let text = stream.text();
    result.notes.push(format!(
        "slowest chunk: {slowest:.3} s for {chunk_s:.2} s of audio"
    ));
    result.notes.push(format!(
        "transcript length: {} characters",
        text.chars().count()
    ));
    if !args.no_text {
        println!("{text}");
    }
    ensure!(
        !text.is_empty(),
        "the model ran but produced no text (is there speech in the clip?)"
    );
    Ok(())
}

/// Compare our features for one chunk with the exported preprocessor graph:
/// mean and largest absolute difference in log-mel units.
fn mel_difference(
    core: &mut Core,
    model_dir: &Path,
    metadata: &Metadata,
    pcm: &[f32],
) -> Result<(f32, f32)> {
    let path = |name: &str| model_dir.join(name).to_string_lossy().into_owned();
    let model = core.read_model_from_file(
        &path("nemotron_preprocessor.xml"),
        &path("nemotron_preprocessor.bin"),
    )?;
    let compiled = core.compile_model(&model, DeviceType::CPU)?;
    let mut request = compiled.create_infer_request()?;

    // Take a chunk from the middle, where there is likely to be sound.
    let length = metadata.chunk_samples();
    let start = (pcm.len() / 2).min(pcm.len().saturating_sub(length));
    let mut audio = pcm[start..]
        .iter()
        .copied()
        .take(length)
        .collect::<Vec<_>>();
    audio.resize(length, 0.0);

    let mut input = Tensor::new(ElementType::F32, &Shape::new(&[1, length as i64])?)?;
    input.get_data_mut::<f32>()?.copy_from_slice(&audio);
    let mut samples = Tensor::new(ElementType::I32, &Shape::new(&[1])?)?;
    samples.get_data_mut::<i32>()?[0] = i32::try_from(length)?;
    request.set_tensor("audio", &input)?;
    request.set_tensor("audio_length", &samples)?;
    request.infer()?;
    let expected = request.get_tensor("mel")?;
    let expected = expected.get_data::<f32>()?;

    let (ours, frames) =
        MelFeaturizer::new(metadata.sample_rate, metadata.mel_features).compute(&audio);
    ensure!(
        expected.len() == ours.len(),
        "shape differs: graph {} values, ours {} ({frames} frames)",
        expected.len(),
        ours.len()
    );
    let (mut sum, mut max) = (0.0_f32, 0.0_f32);
    for (a, b) in expected.iter().zip(&ours) {
        let difference = (a - b).abs();
        sum += difference;
        max = max.max(difference);
    }
    Ok((sum / ours.len() as f32, max))
}
