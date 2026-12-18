# Third-party notices

Lekha's own code is MIT licensed (`LICENSE`). It builds on the work below. Full
licence texts for redistributed models are in `licenses/`; the OpenVINO licence
files are copied from the runtime archive into each packaged build.

## Runtime libraries (shipped as DLLs)
| Component | Licence |
|---|---|
| OpenVINO and OpenVINO GenAI (Intel) | Apache-2.0, with their third-party notices |
| oneTBB | Apache-2.0 |
| Microsoft Visual C++ runtime | Microsoft redistributable terms |

## Models (never committed to git)
| Model | Source of the OpenVINO files | Licence |
|---|---|---|
| Whisper large-v3-turbo INT8 | `OpenVINO/whisper-large-v3-turbo-int8-ov` | MIT (OpenAI) |
| Whisper large-v3-turbo INT4, NPU | `FluidInference/whisper-large-v3-turbo-int4-ov-npu` | Apache-2.0 (converter); MIT base weights |
| Whisper small and tiny INT8 | `OpenVINO/whisper-*-int8-ov` | Apache-2.0 (converter); MIT base weights |
| Nemotron 3.5 ASR Streaming 0.6B (NVIDIA) | `FluidInference/Nemotron-3.5-ASR-Streaming-Multilingual-0.6b-ov` | OpenMDW-1.1 |

## Ported techniques
The Nemotron log-mel parameters, streaming chunk layout and the NPU
`BitwiseNot` workaround follow FluidInference/eddy-audio (Apache-2.0,
`licenses/Apache-2.0.txt`), reimplemented in Rust.

## Android app
Kotlin, kotlinx.coroutines, AndroidX and Jetpack Compose (Apache-2.0); the Gradle
wrapper (Apache-2.0). Versions are in `android/gradle/libs.versions.toml`.
The interface icons (record, check, tune, today, more, back, stop) are Material icons by Google (Apache-2.0).
sherpa-onnx (Apache-2.0) with ONNX Runtime (MIT). The Whisper large-v3-turbo
model (MIT, OpenAI), converted by the sherpa-onnx project, is copied to the phone
separately and is not part of the app or this repository.
llama.cpp (MIT, ggml authors) is compiled into the app from source fetched at build
time (`tools/android_libs.json`). The Qwen3 4B model (Apache-2.0, Alibaba Cloud),
quantised to GGUF, is copied to the phone separately like the speech model.
The additional interface icons (book, arrow, share, and similar) are Material icons by Google (Apache-2.0).
Space Grotesk (Florian Karsten) and DM Sans (Colophon Foundry, Indian Type Foundry, Google) are bundled in the app under the SIL Open Font License 1.1; the licence texts are `licenses/OFL-SpaceGrotesk.txt` and `licenses/OFL-DMSans.txt`.

## Rust crates and UI packages
Including Tauri, openvino-rs, wasapi, rubato, realfft, hound, serde, clap,
anyhow and Svelte, under MIT and/or Apache-2.0 licences. Versions are recorded
in `Cargo.lock` and `app/ui/package-lock.json`. A generated, complete notice
file is part of Phase 5.
