//! Spike 0.5: score every engine and device on `<name>.wav` + `<name>.txt` pairs.
//!
//! The clips are private. Nothing here prints or saves transcribed or reference
//! text: only clip names and numbers.

use std::path::{Path, PathBuf};
use std::time::Instant;

use anyhow::{ensure, Context, Result};
use lekha_asr::nemotron::{Devices, Nemotron};
use lekha_asr::whisper::Whisper;
use lekha_cli::metrics::{char_errors, word_errors, Errors};
use openvino::Core;
use serde::Serialize;

#[derive(clap::Args)]
pub struct Args {
    /// Folder of `<name>.wav` files with `<name>.txt` references.
    #[arg(long, default_value = "eval/private")]
    dir: PathBuf,
    /// Folder holding the model folders (`whisper-*`, `nemotron35-*`).
    #[arg(long, default_value = "models")]
    models: PathBuf,
    /// Devices to try.
    #[arg(long, value_delimiter = ',', default_value = "CPU,GPU,NPU")]
    devices: Vec<String>,
    /// Only models whose folder name contains one of these.
    #[arg(long, value_delimiter = ',')]
    only: Vec<String>,
    /// Force a language such as en or hi (default: auto-detect).
    #[arg(long)]
    lang: Option<String>,
    /// Where to write eval.json.
    #[arg(long, default_value = "spike-results")]
    out: PathBuf,
}

struct Clip {
    name: String,
    audio: Vec<f32>,
    reference: String,
}

#[derive(Serialize)]
struct ClipScore {
    clip: String,
    wer: f64,
    cer: f64,
    rtf: f64,
}

#[derive(Serialize)]
struct Row {
    model: String,
    device: String,
    wer: Option<f64>,
    cer: Option<f64>,
    rtf: Option<f64>,
    clips: Vec<ClipScore>,
    error: Option<String>,
}

fn load_clips(dir: &Path) -> Result<Vec<Clip>> {
    let mut paths: Vec<PathBuf> = std::fs::read_dir(dir)
        .with_context(|| format!("reading {}", dir.display()))?
        .filter_map(|entry| entry.ok().map(|e| e.path()))
        .filter(|p| p.extension().is_some_and(|e| e.eq_ignore_ascii_case("wav")))
        .collect();
    paths.sort();

    let mut clips = Vec::new();
    for path in paths {
        let name = path
            .file_stem()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned();
        let Ok(reference) = std::fs::read_to_string(path.with_extension("txt")) else {
            eprintln!("skipping {name}: no matching .txt reference");
            continue;
        };
        clips.push(Clip {
            name,
            audio: lekha_audio::read_wav_16k_mono(&path)?,
            reference: reference.trim_start_matches('\u{feff}').to_string(),
        });
    }
    ensure!(!clips.is_empty(), "no wav + txt pairs in {}", dir.display());
    Ok(clips)
}

fn model_names(args: &Args) -> Result<Vec<String>> {
    let mut names: Vec<String> = std::fs::read_dir(&args.models)
        .with_context(|| format!("reading {}", args.models.display()))?
        .filter_map(Result::ok)
        .filter(|e| e.path().is_dir())
        .map(|e| e.file_name().to_string_lossy().into_owned())
        .filter(|n| n.starts_with("whisper-") || n.starts_with("nemotron35-"))
        .filter(|n| args.only.is_empty() || args.only.iter().any(|o| n.contains(o)))
        .collect();
    names.sort();
    ensure!(!names.is_empty(), "no matching model folders");
    Ok(names)
}

type Transcriber = Box<dyn FnMut(&[f32]) -> Result<String>>;

struct Scored {
    score: ClipScore,
    words: Errors,
    chars: Errors,
    wall_s: f64,
    audio_s: f64,
}

/// Load one model on one device and transcribe every clip.
fn score(args: &Args, clips: &[Clip], model: &str, device: &str) -> Result<Vec<Scored>> {
    let dir = args.models.join(model);
    let language = args.lang.as_deref();
    let mut transcribe: Transcriber = if model.starts_with("whisper-") {
        let mut whisper = Whisper::load(&dir, device, &[])?;
        let language = language.map(str::to_owned);
        Box::new(move |pcm| Ok(whisper.transcribe(pcm, language.as_deref())?.text))
    } else {
        let work = args.out.join("work").join(format!("{device}-{model}"));
        let mut core = Core::new()?;
        let mut nemotron = Nemotron::load(&mut core, &dir, &Devices::all(device), &work)?;
        let language = language.map(str::to_owned);
        Box::new(move |pcm| {
            let mut stream = nemotron.stream(language.as_deref())?;
            stream.accept(pcm)?;
            stream.finish()?;
            Ok(stream.text())
        })
    };

    clips
        .iter()
        .map(|clip| {
            let start = Instant::now();
            let text = transcribe(&clip.audio)?;
            let wall = start.elapsed().as_secs_f64();
            let seconds = clip.audio.len() as f64 / f64::from(lekha_audio::SAMPLE_RATE);
            let words = word_errors(&clip.reference, &text);
            let chars = char_errors(&clip.reference, &text);
            let score = ClipScore {
                clip: clip.name.clone(),
                wer: words.rate(),
                cer: chars.rate(),
                rtf: wall / seconds,
            };
            Ok(Scored {
                score,
                words,
                chars,
                wall_s: wall,
                audio_s: seconds,
            })
        })
        .collect()
}

pub fn run(args: &Args) -> Result<()> {
    let clips = load_clips(&args.dir)?;
    let models = model_names(args)?;
    lekha_devices::init_genai()?;
    let available: Vec<String> = lekha_devices::list_devices(&Core::new()?)?
        .into_iter()
        .map(|d| d.id)
        .collect();
    println!(
        "{} clips, devices present: {}",
        clips.len(),
        available.join(", ")
    );

    let mut rows = Vec::new();
    for model in &models {
        for device in &args.devices {
            if !available.iter().any(|a| a.starts_with(device.as_str())) {
                continue;
            }
            eprintln!("running {model} on {device}...");
            let mut row = Row {
                model: model.clone(),
                device: device.clone(),
                wer: None,
                cer: None,
                rtf: None,
                clips: Vec::new(),
                error: None,
            };
            match score(args, &clips, model, device) {
                Ok(scores) => {
                    let (mut words, mut chars) = (Errors::default(), Errors::default());
                    let (mut wall, mut audio) = (0.0, 0.0);
                    for scored in scores {
                        words.add(scored.words);
                        chars.add(scored.chars);
                        wall += scored.wall_s;
                        audio += scored.audio_s;
                        row.clips.push(scored.score);
                    }
                    row.wer = Some(words.rate());
                    row.cer = Some(chars.rate());
                    row.rtf = Some(wall / audio);
                }
                Err(e) => row.error = Some(format!("{e:#}")),
            }
            rows.push(row);
        }
    }

    println!("\n| model | device | WER | CER | RTF |\n|---|---|---|---|---|");
    for row in &rows {
        match (row.wer, row.cer, row.rtf) {
            (Some(wer), Some(cer), Some(rtf)) => println!(
                "| {} | {} | {:.1}% | {:.1}% | {rtf:.2} |",
                row.model,
                row.device,
                wer * 100.0,
                cer * 100.0
            ),
            _ => println!("| {} | {} | failed | | |", row.model, row.device),
        }
    }
    for row in rows.iter().filter(|r| r.error.is_some()) {
        println!(
            "\n{} on {}: {}",
            row.model,
            row.device,
            row.error.as_deref().unwrap_or_default()
        );
    }

    std::fs::create_dir_all(&args.out)?;
    let path = args.out.join("eval.json");
    std::fs::write(&path, serde_json::to_string_pretty(&rows)?)?;
    println!("\nSaved {}", path.display());
    Ok(())
}
