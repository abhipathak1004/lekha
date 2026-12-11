# Lekha

**Lekha** (लेखा, "the record") is a meeting diary: transcription on your own device
in English, Hindi and Hinglish, with a to-do list of action items.

> **Direction changed on 8 Dec 2026.** Lekha is becoming an **Android app**
> (`docs/ANDROID_PLAN.md`), which so far records and transcribes. The Windows app below is
> paused. Do not run it on a managed work computer.

## Android app
It records meetings, transcribes them on the phone (about 0.6 times the length
of the audio, with the screen on), and turns notes into a to-do list and a diary, with
Today, reminders, a widget and search. Notes come from Gemini, Claude or an
OpenAI-compatible service with your own key, from copy and paste, or from a model on the
phone. Needs JDK 21, the Android command-line SDK with NDK 28.2 and CMake 3.22.1; put
`sdk.dir=...` in `android/local.properties`, then fetch the speech library and the
llama.cpp source once:

```bash
python3 tools/fetch_android_libs.py
```

```bash
cd android && JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew spotlessCheck :core:test :app:lintDebug :app:assembleDebug
```

Installing and testing on the phone: `docs/hardware-results.md`.

## Layout
| Path | Contents |
|---|---|
| `android/` | The Android app: `app/` (Compose UI, recording) and `core/` (plain Kotlin, tested) |
| `crates/` | Rust core |
| `app/` | Tauri 2 shell and Svelte UI |
| `spikes/` | Phase 0 hardware tests |
| `tools/` | Python used only in CI and development; never shipped |
| `docs/` | Plan, tasks, spike instructions, hardware results |

## Developing
Once per clone, turn on the hook that keeps recordings and transcripts out of git:

```bash
git config core.hooksPath .githooks
```

Build the UI, then check the workspace (the Rust version comes from `rust-toolchain.toml`):

```bash
cd app/ui && npm ci && npm run build && cd ../..
```

```bash
cargo clippy --workspace --all-targets -- -D warnings && cargo test --workspace
```

Run the app:

```bash
cd app/ui && npm run tauri -- dev
```

### Running inference on a Mac (CPU only)
Unpack the macOS archive listed in `tools/openvino.json` somewhere outside the
repository, then in your shell:

```bash
export OV=/path/to/openvino_genai
```

```bash
export OPENVINO_INSTALL_DIR=$OV DYLD_LIBRARY_PATH=$OV/runtime/lib/arm64/Release:$OV/runtime/3rdparty/tbb/lib
```

```bash
python3 tools/fetch_spike_models.py --out models whisper-tiny-int8 nemotron35-int8
```

```bash
cargo run --release -p spikes --bin spike-nemotron -- --audio your.wav --models models --out spike-results --model nemotron35-int8 --device CPU
```

Device properties (such as the compile cache) are skipped on Apple Silicon; see
`lekha_devices::properties_supported`.

## Licence
MIT. Third-party components: `THIRD_PARTY_NOTICES.md`.
