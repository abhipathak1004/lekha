//! Nemotron 3.5 ASR Streaming: a cache-aware FastConformer encoder with an RNNT
//! decoder, driven chunk by chunk.
//!
//! Tensor names and chunk layout follow the community OpenVINO export
//! (FluidInference) and its reference loop. They are checked against NeMo in
//! Phase 2.

mod mel;
mod patch;
mod text;

use std::collections::HashMap;
use std::path::{Path, PathBuf};

use anyhow::{anyhow, bail, ensure, Context, Result};
use openvino::{CompiledModel, Core, DeviceType, ElementType, InferRequest, Model, Shape, Tensor};
use serde::Deserialize;

pub use mel::MelFeaturizer;
pub use patch::patch_bitwise_not;
pub use text::Vocabulary;

/// Safety cap on symbols emitted for one encoder frame.
const MAX_SYMBOLS_PER_FRAME: usize = 10;

#[derive(Debug, Clone, Deserialize)]
pub struct Metadata {
    pub sample_rate: u32,
    pub mel_features: usize,
    pub chunk_mel_frames: usize,
    pub pre_encode_cache: usize,
    pub total_mel_frames: usize,
    pub blank_idx: usize,
    pub cache_channel_shape: Vec<i64>,
    pub cache_time_shape: Vec<i64>,
    pub decoder_hidden: i64,
    pub decoder_layers: i64,
    #[serde(default)]
    pub default_prompt_id: i64,
    #[serde(default)]
    pub prompt_dictionary: HashMap<String, i64>,
    #[serde(default)]
    pub lang_tag_token_ids: Vec<usize>,
}

impl Metadata {
    pub fn read(model_dir: &Path) -> Result<Self> {
        let path = model_dir.join("metadata.json");
        let json = std::fs::read_to_string(&path)
            .with_context(|| format!("reading {}", path.display()))?;
        serde_json::from_str(&json).context("parsing metadata.json")
    }

    /// New audio consumed per encoder step.
    pub fn chunk_samples(&self) -> usize {
        self.chunk_mel_frames * mel::HOP
    }

    /// The prompt id for a language such as `auto`, `en` or `hi`.
    pub fn prompt_id(&self, language: Option<&str>) -> Result<i64> {
        match language {
            None => Ok(self.default_prompt_id),
            Some(language) => self
                .prompt_dictionary
                .get(language)
                .copied()
                .with_context(|| format!("this model has no prompt for language '{language}'")),
        }
    }
}

/// Where each part of the model runs.
#[derive(Debug, Clone)]
pub struct Devices {
    pub encoder: String,
    /// Prediction and joint networks, which run once or more per output frame.
    pub decoder: String,
}

impl Devices {
    pub fn all(device: &str) -> Self {
        Self {
            encoder: device.into(),
            decoder: device.into(),
        }
    }
}

/// One compiled network. Inputs and outputs are addressed by tensor name.
struct Network {
    request: InferRequest,
}

impl Network {
    fn new(compiled: &CompiledModel) -> Result<Self> {
        Ok(Self {
            request: compiled.create_infer_request()?,
        })
    }

    fn has_input(&self, name: &str) -> bool {
        self.request.get_tensor(name).is_ok()
    }

    fn set(&mut self, name: &str, tensor: &Tensor) -> Result<()> {
        self.request
            .set_tensor(name, tensor)
            .with_context(|| format!("setting input '{name}'"))
    }

    /// A tensor holding one integer, in whichever width the input wants.
    fn integer(&self, name: &str, shape: &[i64], value: i64) -> Result<Tensor> {
        let kind = self
            .request
            .get_tensor(name)
            .with_context(|| format!("the model has no input '{name}'"))?
            .get_element_type()?;
        let mut tensor = Tensor::new(kind, &Shape::new(shape)?)?;
        match kind {
            ElementType::I64 => tensor.get_data_mut::<i64>()?.fill(value),
            ElementType::I32 => tensor.get_data_mut::<i32>()?.fill(i32::try_from(value)?),
            other => bail!("input '{name}' has unexpected type {other}"),
        }
        Ok(tensor)
    }

    fn infer(&mut self) -> Result<()> {
        self.request.infer().map_err(|e| {
            let detail = openvino::get_last_error_message().unwrap_or_default();
            anyhow!("inference failed: {e}: {detail}")
        })
    }

    fn output(&self, name: &str) -> Result<Tensor> {
        self.request
            .get_tensor(name)
            .with_context(|| format!("reading output '{name}'"))
    }
}

fn floats(shape: &[i64], data: Option<&[f32]>) -> Result<Tensor> {
    let mut tensor = Tensor::new(ElementType::F32, &Shape::new(shape)?)?;
    if let Some(data) = data {
        let target = tensor.get_data_mut::<f32>()?;
        ensure!(target.len() == data.len(), "tensor size mismatch");
        target.copy_from_slice(data);
    }
    Ok(tensor)
}

/// A private copy of an output tensor, so it can be fed back as an input.
fn copy_floats(source: &Tensor) -> Result<Tensor> {
    let shape = source.get_shape()?;
    floats(shape.get_dimensions(), Some(source.get_data::<f32>()?))
}

fn read_integer(tensor: &Tensor) -> Result<i64> {
    Ok(match tensor.get_element_type()? {
        ElementType::I64 => tensor.get_data::<i64>()?[0],
        _ => i64::from(tensor.get_data::<i32>()?[0]),
    })
}

/// Compiled networks for one model folder.
pub struct Nemotron {
    metadata: Metadata,
    vocabulary: Vocabulary,
    mel: MelFeaturizer,
    encoder: Network,
    decoder: Network,
    joint: Network,
    /// Number of layers rewritten for the NPU.
    pub patched_layers: usize,
}

impl Nemotron {
    /// Load and compile. `work_dir` receives the patched encoder XML. The
    /// OpenVINO runtime must already be initialised.
    pub fn load(
        core: &mut Core,
        model_dir: &Path,
        devices: &Devices,
        work_dir: &Path,
    ) -> Result<Self> {
        let metadata = Metadata::read(model_dir)?;
        let vocabulary = Vocabulary::from_json(
            &std::fs::read_to_string(model_dir.join("nemotron_vocab.json"))
                .context("reading the vocabulary")?,
            &metadata.lang_tag_token_ids,
        )?;
        let (encoder_xml, patched_layers) = patched_encoder(model_dir, work_dir)?;
        let encoder = compile(
            core,
            &encoder_xml,
            &model_dir.join("nemotron_encoder.bin"),
            &devices.encoder,
        )?;
        let mut part = |name: &str| {
            compile(
                core,
                &model_dir.join(format!("nemotron_{name}.xml")),
                &model_dir.join(format!("nemotron_{name}.bin")),
                &devices.decoder,
            )
        };
        let decoder = part("decoder")?;
        let joint = part("joint")?;
        let mel = MelFeaturizer::new(metadata.sample_rate, metadata.mel_features);
        Ok(Self {
            metadata,
            vocabulary,
            mel,
            encoder,
            decoder,
            joint,
            patched_layers,
        })
    }

    pub fn metadata(&self) -> &Metadata {
        &self.metadata
    }

    /// Start a new utterance stream.
    pub fn stream(&mut self, language: Option<&str>) -> Result<Stream<'_>> {
        let prompt_id = self.metadata.prompt_id(language)?;
        let m = &self.metadata;
        let state_shape = [m.decoder_layers, 1, m.decoder_hidden];
        let cache_len = self.encoder.integer("cache_len", &[1], 0)?;
        let mut stream = Stream {
            prompt_id,
            cache_channel: floats(&m.cache_channel_shape, None)?,
            cache_time: floats(&m.cache_time_shape, None)?,
            cache_len,
            mel_cache: vec![0.0; m.mel_features * m.pre_encode_cache],
            hidden: floats(&state_shape, None)?,
            cell: floats(&state_shape, None)?,
            predicted: None,
            tokens: Vec::new(),
            pending: Vec::new(),
            model: self,
        };
        let blank = stream.model.metadata.blank_idx;
        stream.predict(blank)?;
        Ok(stream)
    }
}

fn patched_encoder(model_dir: &Path, work_dir: &Path) -> Result<(PathBuf, usize)> {
    let source = model_dir.join("nemotron_encoder.xml");
    let xml = std::fs::read_to_string(&source)
        .with_context(|| format!("reading {}", source.display()))?;
    let (patched, changed) = patch_bitwise_not(&xml);
    if changed == 0 {
        return Ok((source, 0));
    }
    std::fs::create_dir_all(work_dir)?;
    let target = work_dir.join("nemotron_encoder.patched.xml");
    std::fs::write(&target, patched).with_context(|| format!("writing {}", target.display()))?;
    Ok((target, changed))
}

fn compile(core: &mut Core, xml: &Path, bin: &Path, device: &str) -> Result<Network> {
    let name = xml.file_name().unwrap_or_default().to_string_lossy();
    let utf8 = |p: &Path| {
        p.to_str()
            .map(str::to_owned)
            .context("model path is not valid UTF-8")
    };
    let describe = |e: openvino::InferenceError| {
        let detail = openvino::get_last_error_message().unwrap_or_default();
        anyhow!("compiling {name} for {device}: {e}: {detail}")
    };
    let model: Model = core
        .read_model_from_file(&utf8(xml)?, &utf8(bin)?)
        .map_err(describe)?;
    let compiled = core
        .compile_model(&model, DeviceType::from(device))
        .map_err(describe)?;
    Network::new(&compiled)
}

/// The state carried between chunks.
pub struct Stream<'a> {
    model: &'a mut Nemotron,
    prompt_id: i64,
    cache_channel: Tensor,
    cache_time: Tensor,
    cache_len: Tensor,
    /// The last mel frames of the previous chunk, bin by bin.
    mel_cache: Vec<f32>,
    hidden: Tensor,
    cell: Tensor,
    /// Prediction network result for the last emitted token: output and the
    /// states to adopt if another token is emitted.
    predicted: Option<(Tensor, Tensor, Tensor)>,
    tokens: Vec<usize>,
    pending: Vec<f32>,
}

impl Stream<'_> {
    /// Add 16 kHz mono audio and decode every complete chunk.
    pub fn accept(&mut self, pcm: &[f32]) -> Result<()> {
        self.pending.extend_from_slice(pcm);
        let chunk = self.model.metadata.chunk_samples();
        while self.pending.len() >= chunk {
            let audio: Vec<f32> = self.pending.drain(..chunk).collect();
            self.step(&audio)?;
        }
        Ok(())
    }

    /// Decode the remaining audio, padded with silence to a whole chunk.
    pub fn finish(&mut self) -> Result<()> {
        if self.pending.is_empty() {
            return Ok(());
        }
        let mut audio = std::mem::take(&mut self.pending);
        audio.resize(self.model.metadata.chunk_samples(), 0.0);
        self.step(&audio)
    }

    /// Everything decoded so far.
    pub fn text(&self) -> String {
        self.model.vocabulary.decode(&self.tokens)
    }

    fn step(&mut self, audio: &[f32]) -> Result<()> {
        let m = &self.model.metadata;
        let (bins, total, cached) = (m.mel_features, m.total_mel_frames, m.pre_encode_cache);
        let (mel, frames) = self.model.mel.compute(audio);
        ensure!(frames >= cached, "chunk is shorter than the mel cache");

        // Encoder input: the cached frames, then this chunk, cut to `total`.
        let mut input = vec![0.0; bins * total];
        let mut cache = vec![0.0; bins * cached];
        let take = frames.min(total - cached);
        for bin in 0..bins {
            let row = &mel[bin * frames..(bin + 1) * frames];
            let target = &mut input[bin * total..(bin + 1) * total];
            target[..cached].copy_from_slice(&self.mel_cache[bin * cached..(bin + 1) * cached]);
            target[cached..cached + take].copy_from_slice(&row[..take]);
            cache[bin * cached..(bin + 1) * cached].copy_from_slice(&row[frames - cached..]);
        }
        self.mel_cache = cache;

        let encoder = &mut self.model.encoder;
        encoder.set(
            "mel",
            &floats(&[1, bins as i64, total as i64], Some(&input))?,
        )?;
        let mel_length = encoder.integer("mel_length", &[1], total as i64)?;
        encoder.set("mel_length", &mel_length)?;
        encoder.set("cache_channel", &self.cache_channel)?;
        encoder.set("cache_time", &self.cache_time)?;
        encoder.set("cache_len", &self.cache_len)?;
        if encoder.has_input("prompt_id") {
            let prompt = encoder.integer("prompt_id", &[1], self.prompt_id)?;
            encoder.set("prompt_id", &prompt)?;
        }
        encoder.infer()?;

        self.cache_channel = copy_floats(&encoder.output("cache_channel_out")?)?;
        self.cache_time = copy_floats(&encoder.output("cache_time_out")?)?;
        let length = read_integer(&encoder.output("cache_len_out")?)?;
        self.cache_len = encoder.integer("cache_len", &[1], length)?;

        // `encoded` is [1, dimension, frames].
        let encoded = encoder.output("encoded")?;
        let shape = encoded.get_shape()?.get_dimensions().to_vec();
        ensure!(shape.len() == 3, "unexpected encoder output rank");
        let (dimension, steps) = (shape[1] as usize, shape[2] as usize);
        let data = encoded.get_data::<f32>()?.to_vec();
        for t in 0..steps {
            let frame: Vec<f32> = (0..dimension).map(|d| data[d * steps + t]).collect();
            self.decode_frame(&floats(&[1, dimension as i64, 1], Some(&frame))?)?;
        }
        Ok(())
    }

    /// Greedy RNNT: emit tokens for this frame until the joint predicts blank.
    fn decode_frame(&mut self, frame: &Tensor) -> Result<()> {
        for _ in 0..MAX_SYMBOLS_PER_FRAME {
            let (output, _, _) = self.predicted.as_ref().context("no prediction")?;
            let joint = &mut self.model.joint;
            joint.set("encoder", frame)?;
            joint.set("decoder", output)?;
            joint.infer()?;
            let logits = joint.output("logits")?;
            let token = argmax(logits.get_data::<f32>()?).context("empty joint output")?;
            if token == self.model.metadata.blank_idx {
                break;
            }
            self.tokens.push(token);
            let (_, hidden, cell) = self.predicted.take().context("no prediction")?;
            self.hidden = hidden;
            self.cell = cell;
            self.predict(token)?;
        }
        Ok(())
    }

    /// Run the prediction network. Its result only changes when a token is
    /// emitted, so it is computed once per token rather than once per frame.
    fn predict(&mut self, token: usize) -> Result<()> {
        let decoder = &mut self.model.decoder;
        let token = decoder.integer("token", &[1, 1], token as i64)?;
        let length = decoder.integer("token_length", &[1], 1)?;
        decoder.set("token", &token)?;
        decoder.set("token_length", &length)?;
        decoder.set("h_in", &self.hidden)?;
        decoder.set("c_in", &self.cell)?;
        decoder.infer()?;
        self.predicted = Some((
            copy_floats(&decoder.output("decoder_out")?)?,
            copy_floats(&decoder.output("h_out")?)?,
            copy_floats(&decoder.output("c_out")?)?,
        ));
        Ok(())
    }
}

fn argmax(values: &[f32]) -> Option<usize> {
    (0..values.len()).max_by(|&a, &b| values[a].total_cmp(&values[b]))
}
