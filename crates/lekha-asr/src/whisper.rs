//! Whisper through OpenVINO GenAI.

use std::path::Path;

use anyhow::{Context, Result};
use openvino_genai::WhisperPipeline;

/// A timestamped piece of a transcription.
#[derive(Debug, Clone)]
pub struct Chunk {
    pub start_s: f32,
    pub end_s: f32,
    pub text: String,
}

#[derive(Debug, Clone)]
pub struct Transcription {
    pub text: String,
    /// Empty if the runtime returned no timestamps.
    pub chunks: Vec<Chunk>,
}

pub struct Whisper {
    pipeline: WhisperPipeline,
}

impl Whisper {
    /// Load a Whisper model folder. `lekha_devices::init_genai` must have run.
    pub fn load(model_dir: &Path, device: &str, properties: &[(&str, &str)]) -> Result<Self> {
        let dir = model_dir
            .to_str()
            .context("model path is not valid UTF-8")?;
        let pipeline = WhisperPipeline::with_properties(dir, device, properties)
            .map_err(|e| describe(&format!("loading Whisper on {device}"), &e))?;
        Ok(Self { pipeline })
    }

    /// Transcribe 16 kHz mono audio. `language` is `en`, `hi`, ... or `None` to
    /// auto-detect.
    pub fn transcribe(&mut self, pcm16k: &[f32], language: Option<&str>) -> Result<Transcription> {
        let mut config = self
            .pipeline
            .get_generation_config()
            .context("reading the generation config")?;
        if let Some(language) = language {
            config
                .set_language(&format!("<|{language}|>"))
                .context("setting the language")?;
        }
        config
            .set_return_timestamps(true)
            .context("asking for timestamps")?;

        let results = self
            .pipeline
            .generate(pcm16k, Some(&config))
            .map_err(|e| describe("transcribing", &e))?;

        let mut chunks = Vec::new();
        if results.has_chunks()? {
            for i in 0..results.get_chunks_count()? {
                let chunk = results.get_chunk_at(i)?;
                chunks.push(Chunk {
                    start_s: chunk.get_start_ts()?,
                    end_s: chunk.get_end_ts()?,
                    text: chunk.get_text()?,
                });
            }
        }
        Ok(Transcription {
            text: results.get_string()?.trim().to_string(),
            chunks,
        })
    }
}

/// The runtime's own error text carries the detail that matters when a model
/// fails to compile on the NPU. Append it unless the error already includes it.
fn describe(context: &str, error: &dyn std::fmt::Display) -> anyhow::Error {
    let message = error.to_string();
    match openvino::get_last_error_message() {
        Some(detail) if !message.contains(detail.trim()) => {
            anyhow::anyhow!("{context}: {message}: {detail}")
        }
        _ => anyhow::anyhow!("{context}: {message}"),
    }
}
