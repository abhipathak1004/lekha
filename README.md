# Lekha

**Lekha** (लेखा, "the record") is a private, on-device meeting diary for Windows 11:
local transcription in English, Hindi and Hinglish on the Intel NPU and GPU, a
diary of meetings and a to-do list of action items.

> **Status: Phase 0.** There is no usable app yet. The repository holds the plan,
> the hardware spikes and a placeholder window. See `docs/TASKS.md`.

## Layout
| Path | Contents |
|---|---|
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

## Running the spikes on the Windows laptop
See `docs/hardware-results.md`.

## Licence
MIT. Third-party components: `THIRD_PARTY_NOTICES.md`.
