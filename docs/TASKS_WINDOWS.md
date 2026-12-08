> **Paused (8 Dec 2026).** Current work: `TASKS.md` and `ANDROID_PLAN.md`.

# TASKS — Lekha

Tick items as you go. Phases follow `IMPLEMENTATION_PLAN.md` §11. Items marked 🖥 can only be verified on the Windows ThinkPad (Core Ultra 7 165U).

## Phase 0: Scaffold and hardware spikes
- [x] Cargo workspace with the crates from plan §9 (empty crates compile)
- [x] `.gitignore`, pre-commit hook (blocks audio, transcripts, `Documents/`, `eval/private/`), `LICENSE` (MIT), `THIRD_PARTY_NOTICES.md`, `PRIVACY.md`
- [x] `ci.yml`: fmt, clippy, tests on `windows-latest` and `macos-latest`
  - Passed on both runners (8 Dec 2026, commit b2aceee).
- [x] Tauri 2 shell with placeholder Svelte UI that builds on Mac and Windows
  - Launches on the Mac; compiles on Windows in CI. The window has not been opened on Windows.
- [ ] `spike-devices`: list OpenVINO devices and driver versions 🖥
  - Written; run on Mac CPU only.
- [ ] `spike-whisper`: turbo INT8 on GPU and INT4 stateless on NPU, 60 s clip, print RTF 🖥
  - Written; run on Mac CPU with whisper-tiny only. NPU/GPU pending.
- [ ] `spike-nemotron`: community IR, chunked streaming, NPU then GPU then CPU, print RTF and text 🖥
  - Written; transcribes correctly on Mac CPU (INT8). NPU/GPU and FP16 pending.
- [ ] `spike-loopback`: record mic and loopback to two WAVs for 2 minutes 🖥
  - Written; type-checks for Windows, never run.
- [x] `lekha-cli eval`: WER/CER/RTF over `eval/private/*.wav` + `.txt`
  - Checked on Mac CPU with synthetic clips; the real eval set is still to be recorded.
- [x] `spikes.yml`: build `lekha-spikes.zip` (exes, OpenVINO DLLs, small models)
  - Passed (8 Dec 2026, commit b2aceee): runtime 97 MB, models 3.3 GB.
- [ ] Verify the Rust `openvino-genai` crate covers needs (static pipeline, language, timestamps); else use `-sys` or a C++ shim
  - Language and segment timestamps work; properties can be passed; word timestamps are not exposed. Static pipeline on NPU pending.
- [ ] **STOP: developer runs spikes on the ThinkPad and shares results → write `docs/hardware-results.md`**
- [ ] Decide defaults from results (live engine, device, refine engine)

## Phase 1: Core pipeline (CLI)
- [ ] `lekha-audio`: `AudioSource` trait, `FileSource` (Mac), `WasapiSource` (mic and loopback, device-change handling) 🖥
- [ ] Resampling (`rubato`), ring buffers (`rtrb`), pipeline threads with bounded queues and spill-to-disk
- [ ] `lekha-vad` (Silero via OpenVINO CPU)
- [ ] `lekha-asr`: `AsrEngine` trait, `model.json` manifest, registry, Whisper engine
- [ ] `lekha-devices`: device listing, NPU→GPU→CPU fallback, compile cache, "Test my hardware"
- [ ] `lekha-store` (basic): write transcript `.md` / `.jsonl`
- [ ] `lekha-cli record` end to end
- [ ] 🖥 30-minute Teams call: complete, time-aligned Me/Others transcript, no dropped audio, RAM under 5 GB

## Phase 2: Nemotron and languages
- [ ] `nemotron.rs` streaming loop (preprocessor, chunked encoder with caches, RNNT greedy decode, prompt_id)
- [ ] Golden test against NeMo reference output (CI)
  - Check which mel frames are cached between chunks (we follow eddy-audio, whose cache includes one zeroed frame).
  - Speech starting at the very first sample was garbled in a Hindi test; 300 ms of leading silence fixed it.
- [ ] `tools/export_nemotron.py` (NeMo → ONNX static shapes → OpenVINO IR FP16 + INT8)
- [ ] `tools/export_whisper.py` (multilingual turbo INT8, INT4 stateless for NPU, Hinglish fine-tune)
- [ ] `tools/make_model_pack.py` (zip, `model.json`, SHA-256, license files)
- [ ] `lekha-lang`: Devanagari→Roman transliteration, Hinglish dictionary, custom vocabulary
- [ ] Language modes: Auto / English / Hindi / Hinglish (Roman)
- [ ] 🖥 Hinglish quality check on private eval set; record WER in `docs/hardware-results.md`

## Phase 3: App shell and live view
- [ ] Tray icon, start/stop, global hotkey (`Ctrl+Alt+R`), single instance
- [ ] Live transcript view with partial/final text and bookmarks
- [ ] Settings (engine, device, language, devices, storage folder, RAM cap, vocabulary, templates)
- [ ] Diagnostics page and benchmark button
- [ ] Destroy WebView when window hidden; core keeps recording
- [ ] "Copy for Copilot" with templates and long-meeting chunking

## Phase 4: Diary and to-do
- [ ] SQLite schema (`docs/schema.sql`), FTS5, reindex from Markdown files, daily zip backups
- [ ] Diary: month calendar, day page, meeting page (Notes / Transcript / Actions / Details), journal editor
- [ ] Paste notes: parser for `LEKHA-NOTES v1` with loose fallback; Review dialog
- [ ] To-Do: lists (Today, Overdue, Upcoming, All mine, Waiting on others, Done), tick/undo, quick add (`Ctrl+N`), inline edit
- [ ] Reminders: morning digest, per-item, tray badge, carry-over
- [ ] Global search
- [ ] Weekly review and "Copy weekly summary for Copilot"
- [ ] 🖥 A full week of real use

## Phase 5: Packaging and release
- [ ] `release.yml`: NSIS installer with OpenVINO DLLs and the default pack, portable zip, `SHA256SUMS.txt`
- [ ] `models.yml`: all packs → Release `models-vN`
- [ ] Import-pack UI with checksum verification
- [ ] Load OpenVINO only from the install folder (drop the PATH / environment fallback in release builds)
- [ ] 🖥 Confirm with a network monitor that nothing, WebView2 included, makes a connection
- [ ] First-run onboarding (mic test, loopback test, name/aliases, recording-consent reminder)
- [ ] **Confirm Nemotron license before publishing packs** (see HANDOFF §5.5)
- [ ] 🖥 Clean Windows 11 machine, no network: install → record → notes → ticked to-do

## Phase 6: Extras (optional)
- [ ] Meeting auto-detection (meeting app running + mic in use via CapabilityAccessManager registry)
- [ ] Post-meeting refine pass on GPU with diff view
- [ ] Speaker diarization on the Others channel
- [ ] Local LLM summaries via OpenVINO GenAI LLM pipeline
- [ ] Outlook calendar titles via local COM
- [ ] Exports: weekly report, to-dos as CSV
