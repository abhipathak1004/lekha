//! Spike 0.2: Whisper through OpenVINO GenAI on GPU, NPU and CPU.

use std::path::{Path, PathBuf};
use std::time::Instant;

use anyhow::{ensure, Context, Result};
use clap::Parser;
use lekha_asr::whisper::Whisper;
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
    /// Folder for results and the compile cache.
    #[arg(long)]
    out: Option<PathBuf>,
    /// Language code such as en or hi (default: auto-detect).
    #[arg(long)]
    lang: Option<String>,
    /// Run only this model folder name...
    #[arg(long, requires = "device")]
    model: Option<String>,
    /// ...on this device.
    #[arg(long, requires = "model")]
    device: Option<String>,
    /// Do not print the transcription.
    #[arg(long)]
    no_text: bool,
    /// Internal: run one combination in this process.
    #[arg(long, hide = true)]
    child: bool,
    /// Internal: pass STATIC_PIPELINE to the pipeline.
    #[arg(long, hide = true)]
    static_pipeline: bool,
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

    // (device, model, pass STATIC_PIPELINE)
    let runs: Vec<(String, String, bool)> = match (&args.device, &args.model) {
        (Some(device), Some(model)) => vec![(device.clone(), model.clone(), false)],
        _ => [
            ("GPU", "whisper-large-v3-turbo-int8", false),
            ("NPU", "whisper-large-v3-turbo-int4-npu", false),
            ("NPU", "whisper-large-v3-turbo-int4-npu", true),
            ("CPU", "whisper-small-int8", false),
        ]
        .map(|(d, m, s)| (d.to_string(), m.to_string(), s))
        .to_vec(),
    };

    let mut results = Vec::new();
    for (device, model, static_pipeline) in runs {
        let label = if static_pipeline {
            format!("{model}+static")
        } else {
            model.clone()
        };
        println!("\n=== {device}: {label}");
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
        if static_pipeline {
            child_args.push("--static-pipeline".into());
        }
        let result = spikes::run_isolated(
            &child_args,
            RunResult {
                device,
                precision: spikes::precision_of(&model),
                model: label,
                ..RunResult::default()
            },
        );
        if let Some(error) = &result.error {
            println!("FAILED: {error}");
        }
        results.push(result);
    }

    spikes::print_table(&results);
    spikes::report(&out, "whisper", &results)
}

fn child(args: &Args, audio: &Path, models: &Path, out: &Path) -> Result<()> {
    let device = args.device.clone().context("--device is required")?;
    let model = args.model.clone().context("--model is required")?;
    let mut result = RunResult {
        device: device.clone(),
        precision: spikes::precision_of(&model),
        model: if args.static_pipeline {
            format!("{model}+static")
        } else {
            model.clone()
        },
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
    lekha_devices::init_genai()?;

    let cache = out.join("ov_cache").join(format!(
        "{}-{}{}",
        result.device,
        model_dir.file_name().unwrap_or_default().to_string_lossy(),
        if args.static_pipeline { "-static" } else { "" }
    ));
    let cache_text = cache.to_string_lossy().into_owned();
    let mut properties: Vec<(&str, &str)> = Vec::new();
    if lekha_devices::properties_supported() {
        // Start cold so the first load time means something.
        let _ = std::fs::remove_dir_all(&cache);
        properties.push(("CACHE_DIR", &cache_text));
        if args.static_pipeline {
            properties.push(("STATIC_PIPELINE", "TRUE"));
        }
    } else {
        ensure!(
            !args.static_pipeline,
            "device properties are unsupported on this platform"
        );
        result
            .notes
            .push("no compile cache on this platform".into());
    }

    let start = Instant::now();
    let first = Whisper::load(model_dir, &result.device, &properties)?;
    result.load_first_s = Some(start.elapsed().as_secs_f64());
    drop(first);
    let start = Instant::now();
    let mut whisper = Whisper::load(model_dir, &result.device, &properties)?;
    result.load_cached_s = Some(start.elapsed().as_secs_f64());

    let start = Instant::now();
    let transcription = whisper.transcribe(&pcm, args.lang.as_deref())?;
    let wall = start.elapsed().as_secs_f64();
    result.wall_s = Some(wall);
    result.rtf = Some(wall / result.audio_s);

    result.notes.push(format!(
        "timestamp chunks: {}; last ends at {:.1} s",
        transcription.chunks.len(),
        transcription.chunks.last().map_or(0.0, |c| c.end_s)
    ));
    result.notes.push(format!(
        "transcript length: {} characters",
        transcription.text.chars().count()
    ));
    if !args.no_text {
        println!("{}", transcription.text);
    }
    Ok(())
}
