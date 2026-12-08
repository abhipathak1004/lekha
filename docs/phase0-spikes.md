# Phase 0 — Hardware spikes

Goal: test the riskiest assumptions on the **real ThinkPad (Core Ultra 7 165U, Windows 11)** before building the app. Each spike is a small Rust binary, shipped in `lekha-spikes.zip` built by `spikes.yml`. The developer runs them and sends back the output.

## Rules for the spike binaries
- Print results as plain text **and** write them to `spike-results/<name>.json` (device, model, precision, audio seconds, wall seconds, RTF, peak RSS, errors).
- No network calls. Models come from a `models/` folder next to the exe.
- On any failure, print the full error and **continue** to the next device.
- Never print transcript text from private eval clips to logs that might be shared. The 60 s sample clip is fine.

## Spikes

### 0.1 `spike-devices`
Load OpenVINO, print `available_devices`, the full device name for each, and the driver versions where available. Pass: `CPU`, `GPU` and `NPU` all listed.

### 0.2 `spike-whisper`
Run the bundled 60 s clip through `WhisperPipeline` on:
- GPU: whisper-large-v3-turbo INT8
- NPU: whisper-large-v3-turbo INT4, **stateless export**, `STATIC_PIPELINE`
- CPU: whisper-small INT8 (baseline)

Pass: correct text, RTF < 0.5 on the device used for live work. Record compile time (first and cached) and peak RAM.

### 0.3 `spike-nemotron`
Using the community IR (`FluidInference/Nemotron-3.5-ASR-Streaming-Multilingual-0.6b-ov`, int8 and fp16 folders), implement the minimal streaming loop (preprocessor → chunked encoder with caches → RNNT greedy decode) on NPU, then GPU, then CPU. Feed the 60 s clip in 1.12 s chunks. Pass: compiles on NPU and RTF < 0.5, with text close to the Whisper output. If NPU compilation fails, record the exact error (dynamic shapes? unsupported op? axis issue like eddy-audio PR 13?).

### 0.4 `spike-loopback`
Use the `wasapi` crate to record mic and default-output loopback for 2 minutes into `me.wav` and `others.wav` (16 kHz mono). The developer joins a Teams test call with a headset. Pass: both files are clear, with no dropouts. Also test unplugging or plugging a headset mid-recording and report what happens.

### 0.5 `lekha-cli eval`
For each `eval/private/*.wav` with a matching `.txt` reference, run every engine and device combination and report WER, CER and RTF. The set is about 10 clips of 30–60 s of the developer's own speech: English, Hindi, Hinglish, quiet and noisy. Keep the clips **out of git**.

### 0.6 Portable run
Confirm the spike zip runs on the work laptop with no installs, and report whether antivirus or SmartScreen blocks it.

## Output to share back
`spike-results/*.json` plus a short note on anything that errored. Claude Code should summarise them in `docs/hardware-results.md` and update the defaults in `IMPLEMENTATION_PLAN.md` §2 and §5.5.

## Decision gate
- NPU fails for an engine → that engine defaults to the GPU, and NPU support moves to Phase 6.
- RTF > 1.0 for live use on both NPU and GPU → fall back to Whisper-small on the GPU for live use, with a larger-model refine pass after the meeting.
- The Rust `openvino-genai` crate can't do what's needed → use the `-sys` C API, or a C++ shim.
