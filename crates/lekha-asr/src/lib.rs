//! Speech-to-text engines.
//!
//! Phase 0 scope: the two inference paths the spikes need to prove on real
//! hardware. The `AsrEngine` trait, `model.json` manifest and registry arrive in
//! Phase 1, once the spike results settle what each engine can do.
//!
//! Nothing here logs transcript text.

pub mod nemotron;
pub mod whisper;
