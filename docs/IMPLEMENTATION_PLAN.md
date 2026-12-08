> **Paused (8 Dec 2026).** The Windows app is on hold; see `ANDROID_PLAN.md`. The diary, to-do and notes-format sections here still apply.

# Lekha — Implementation Plan (v2)

> **Lekha** (लेखा, "the record") is your private, on-device meeting diary for Windows.
> It transcribes every meeting locally on the Intel NPU and GPU in English, Hindi and Hinglish. It keeps a dated diary of all your meetings and notes, and turns action items into a to-do list you can tick off.

*Draft 2 · 8 Dec 2026 · replaces "Meeting Scribe" draft 1*
*Repo: `lekha` · App ID: `in.lekha.desktop` · Tagline: "Every meeting, remembered. Nothing leaves your laptop."*

---

## 0. What changed since draft 1

| Topic | Draft 1 | Draft 2 |
|---|---|---|
| Name | meeting-scribe | **Lekha** |
| Core language | Python + Qt | **Rust**: audio, inference, storage, diary and to-do logic. Python is used only in CI to convert models and never ships. |
| UI | PySide6 | **Tauri 2** (Rust backend plus a small Svelte UI in the built-in Windows WebView2) |
| Inference bindings | `openvino_genai` Python | **`openvino-genai` and `openvino` Rust crates** (wrappers over OpenVINO's C API) |
| Audio | PyAudioWPatch | **`wasapi` crate** (mic plus loopback, native Rust) |
| Features | Transcribe and copy for Copilot | Plus **Diary** (calendar, day pages, meeting pages, personal journal) and a **To-Do list** (action items from notes, tick to complete, reminders) |
| Hardware | Unknown | **Core Ultra 7 165U** (Meteor Lake: NPU plus Intel Graphics iGPU), **Windows 11** |
| Capture default | Undecided | **Separate channels (Me / Others)**, since you always use a headset or headphones |

---

## 1. Goals and non-goals

### Goals
1. **Local transcription with no network calls** while running, and no Ollama, Hugging Face or Python on the laptop.
2. **Captures any meeting app** (Teams, Zoom, Meet, Webex) through mic plus system-audio loopback. No bot joins the call.
3. **Uses the NPU and iGPU from the first version.** CPU is only the fallback.
4. **Lets you switch speech-to-text engines:** Whisper and NVIDIA Nemotron ASR, behind one Rust trait.
5. **Handles English, Hindi and Hinglish**, with Roman or Devanagari output.
6. **Diary:** every meeting filed by date with its transcript, notes, action items and your own journal notes. Fully searchable.
7. **To-do list:** action items pulled from the notes you get back from Copilot, with owner, due date, tick-to-complete, overdue tracking and reminders.
8. **Hands off to Copilot both ways:** one click copies a prompt to Copilot, and one click brings Copilot's notes back into the diary.
9. **Small footprint:** a Rust core that uses well under 10 GB of RAM at peak and stays small when idle in the tray.
10. **One public GitHub repo.** CI builds the Windows installer and model packs.

### Non-goals (v1)
- No Copilot API integration. You copy and paste.
- No cloud sync, accounts or telemetry.
- No macOS or Linux release builds. The Mac is used for development only.
- No local LLM summaries (possible later through OpenVINO GenAI's LLM pipeline).

---

## 2. Your laptop: Intel Core Ultra 7 165U

| Part | What it means for Lekha |
|---|---|
| **NPU** (Intel AI Boost, Meteor Lake generation) | Low-power engine for **live** transcription during long meetings. It needs **static-shape** models, which streaming Nemotron (fixed 1.12 s chunks) suits well. NVIDIA's Parakeet (a close relative of Nemotron) has been benchmarked at about 38× real time on the same NPU generation in a Core Ultra 7 155H, so the approach is proven on this class of chip. |
| **iGPU** (Intel Graphics, U-series, fewer Xe cores than H-series Arc) | Good for Whisper and for the **post-meeting refine pass**. It's modest, so large models are best run after the meeting rather than live. |
| **CPU** (12 cores / 14 threads, low power) | Fallback, plus small jobs like voice activity detection. |
| **32 GB RAM, 10 GB budget** | Plenty. Expected peak is about 3–5 GB (§7.4). |
| **Windows 11** | Required for the Intel NPU driver ✓ |

**Defaults (Phase 0 will confirm them):**
- **Live:** Nemotron 3.5 ASR on the **NPU**
- **Live alternative:** Whisper large-v3-turbo on the **GPU**, or INT4 on the NPU
- **Refine after the meeting (on mains power):** Whisper Hinglish fine-tune on the **GPU**

---

## 3. Product overview

### 3.1 Main screens

```
┌───────────────────────────────────────────────────────────────────────────────┐
│ Lekha                                    🔍 Search everything…     ● Recording │
├──────────────┬────────────────────────────────────────────────────────────────┤
│ 📅 Diary     │  Tuesday, 8 December 2026                          ◀  Today  ▶ │
│ ✅ To-Do (7) │  ───────────────────────────────────────────────────────────── │
│ 🎙 Live      │  10:30–11:15  Sprint planning (Teams)      Hinglish · 45 min   │
│ 🔎 Search    │    Summary: Agreed to move release to Fri; QA needs 2 more… │
│ ⚙ Settings   │    ☐ Share test plan with QA — Me — due Wed 9 Dec              │
│              │    ☑ Update Jira epics — Me — done 11:40                       │
│  Mini        │    ⏳ Infra estimate — Ankit — due Fri                          │
│  calendar    │                                                                 │
│  ▪▪ ▪ ▪▪     │  15:00–15:30  Client sync (Zoom)            English · 30 min    │
│              │    Notes pending — [Copy for Copilot] [Paste notes]             │
│              │                                                                 │
│              │  📝 My journal for today                                        │
│              │  ┌───────────────────────────────────────────────────────────┐  │
│              │  │ Felt the client is worried about timelines. Follow up…    │  │
│              │  └───────────────────────────────────────────────────────────┘  │
└──────────────┴────────────────────────────────────────────────────────────────┘
```

1. **Diary.** A month calendar with a dot on each meeting day, and a **day page** listing that day's meetings with their summaries and action items, plus a free-form **journal** for the day.
2. **Meeting page.** Tabs for Notes, Transcript (timestamped, Me/Others), Action items and Details (engine, device, language, duration and optional audio).
3. **To-Do.** Smart lists: **Today**, **Overdue**, **Upcoming**, **All mine**, **Waiting on others** and **Done**. Each item links back to its meeting and to the moment in the transcript.
4. **Live.** The transcript during recording, a bookmark button ("⭐ action item here") and quick notes.
5. **Search.** Full-text search over transcripts, notes, journal and to-dos.
6. **Tray.** Start/Stop recording, a badge with the overdue count, and "Open today".

### 3.2 The meeting-to-to-do loop

```
 Record ──▶ Transcript ──▶ [Copy for Copilot] ──▶ paste into M365 Copilot
                                                          │
   To-Do list ◀── Review dialog ◀── [Paste notes] ◀───────┘  Copilot's reply
   (tick when done)   (confirm owners/dates)              (strict format, §6.3)
        │
        └─▶ Reminders (Windows notifications) · Day page · Weekly review
```

---

## 4. Architecture (Rust-first)

```
┌──────────────────────────── lekha.exe (Tauri 2, one process + WebView2 UI) ───────────────────────────┐
│                                                                                                       │
│  RUST CORE (always running, small)                                     UI (Svelte in WebView2)        │
│  ┌──────────────┐  ┌──────────────┐  ┌───────────────┐  ┌───────────┐  ┌───────────────────────────┐   │
│  │ lekha-audio  │─▶│ lekha-vad    │─▶│ lekha-asr     │─▶│ lekha-    │  │ Diary · To-Do · Live ·    │   │
│  │ wasapi mic + │  │ Silero (OV   │  │ trait AsrEngine│  │ store     │◀▶│ Search · Settings         │   │
│  │ loopback,    │  │ CPU) + rubato│  │ • Whisper (OV │  │ SQLite +  │  │ (closed when hidden →     │   │
│  │ rubato resamp│  │ resample     │  │   GenAI)      │  │ FTS5 +    │  │  frees its memory)        │   │
│  └──────────────┘  └──────────────┘  │ • Nemotron (OV│  │ Markdown  │  └─────────────▲─────────────┘   │
│                                      │   core, own   │  │ files     │                │ Tauri commands │
│  ┌──────────────┐  ┌──────────────┐  │   streaming)  │  └─────▲─────┘                │ + events       │
│  │ lekha-devices│  │ lekha-lang   │  └───────────────┘        │       ┌──────────────┴─────────────┐   │
│  │ NPU→GPU→CPU, │  │ Devanagari→  │                           │       │ lekha-diary                │   │
│  │ bench, cache │  │ Roman, vocab │                           └──────▶│ notes parser, action items,│   │
│  └──────────────┘  └──────────────┘                                   │ reminders, weekly review   │   │
│                                                                       └────────────────────────────┘   │
│  Bundled runtime: openvino.dll, openvino_genai.dll, CPU/GPU/NPU plugins, tbb (shipped next to the exe)  │
└───────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

### 4.1 Why Rust and Tauri, and what it really saves
- **Rust core:** no interpreter or garbage collector, predictable memory, and a single native binary. Capture, inference orchestration and storage add only tens of MB on top of the models.
- **Tauri 2** uses Windows' built-in WebView2, so it doesn't ship Chromium the way Electron does. Independent 2026 benchmarks put Tauri's idle RAM at a fraction of Electron's (tens of MB against 150 MB or more), though results vary by app.
- **Background mode:** when the window is hidden, Lekha **destroys the WebView** and only the Rust core keeps running (recording, reminders). Reopening the window recreates it in under a second.
- **Model weights dominate memory either way** (1–3 GB). Rust and Tauri save a few hundred MB compared with Python and Qt, and give faster start-up, a smaller installer and better battery life. That's worthwhile, but the bigger lever is model precision (INT8/INT4) and unloading idle models.

### 4.2 Threads and data flow
- **Capture threads** (one per WASAPI stream) → lock-free ring buffer (`rtrb`) → **pipeline thread** (resample, VAD, segmentation) → bounded channel → **inference thread**, which owns all OpenVINO objects → `crossbeam` channel → **store thread** (SQLite writer) → Tauri events → UI.
- Capture never blocks. If inference lags, the queue grows (spilling to disk after 2 min of backlog) and the UI shows "catching up".

### 4.3 Key crates

| Need | Crate | Notes |
|---|---|---|
| App shell, tray, IPC | `tauri` 2.x plus plugins: `notification`, `global-shortcut`, `single-instance`, `autostart`, `clipboard-manager` | MIT/Apache |
| Whisper inference | `openvino-genai` (`WhisperPipeline`) | Wraps the OpenVINO GenAI C API |
| Nemotron, VAD inference | `openvino` (core API) | Intel-maintained `openvino-rs`. Needs OpenVINO 2025.1 or later. |
| Audio capture | `wasapi` | Mic and loopback capture, device-change notifications |
| Resampling | `rubato` | 48 kHz → 16 kHz |
| Storage | `rusqlite` (bundled SQLite with FTS5) | |
| Markdown parsing | `pulldown-cmark` | Parses Copilot notes and action items |
| Dates | `chrono` plus a small natural-date parser ("tomorrow", "Fri") | |
| Windows APIs (meeting detection, phase 6) | `windows` | |
| Logging | `tracing` plus a rolling file appender | Never logs transcript text |
| UI | Svelte 5 plus TypeScript, CodeMirror 6 (Markdown editor) | Small bundle |

---

## 5. Speech-to-text engines

### 5.1 Rust trait

```rust
// crates/lekha-asr/src/lib.rs
pub struct Segment {
    pub start_s: f32,
    pub end_s: f32,
    pub text: String,
    pub channel: Channel,          // Me | Others | Mixed
    pub lang: Option<Lang>,        // En | Hi | None (mixed/unknown)
    pub is_final: bool,            // partial preview vs committed
}

pub trait AsrEngine: Send {
    fn id(&self) -> &'static str;                         // "whisper-ov", "nemotron-ov"
    fn supports_streaming(&self) -> bool;
    fn load(&mut self, pack: &ModelPack, device: Device, mode: LangMode) -> Result<()>;
    fn feed(&mut self, pcm16k: &[f32], t0: f32) -> Result<Vec<Segment>>;      // streaming
    fn transcribe(&mut self, pcm16k: &[f32], t0: f32) -> Result<Vec<Segment>>; // windowed
    fn flush(&mut self) -> Result<Vec<Segment>>;
    fn unload(&mut self);
}
```

Each model pack holds a `model.json` manifest with its engine id, languages, output script, precision, preferred devices, license and SHA-256. The engine registry finds packs by reading these manifests.

### 5.2 Engine A: Whisper (`openvino-genai` crate)
- `WhisperPipeline::new(pack_dir, "GPU" | "NPU" | "CPU", props)`. For NPU, use static-pipeline mode and models exported **stateless** (`--disable-stateful`).
- **Pseudo-streaming:** VAD cuts speech into utterances (finalized after 600 ms of silence or a 20 s cap). Each utterance is transcribed once, producing a final segment. A partial preview every 2 s is optional and off on NPU.
- **Language:** `<|en|>`, `<|hi|>` or auto. For **Roman Hinglish**, use a Hinglish fine-tune that writes Roman script (Oriserve Whisper-Hindi2Hinglish, Apache-2.0).

| Pack | Base | Precision | Main use |
|---|---|---|---|
| `whisper-turbo-ml-int8` | openai/whisper-large-v3-turbo | INT8 | Multilingual live, GPU |
| `whisper-turbo-ml-int4-npu` | openai/whisper-large-v3-turbo | INT4, stateless | Live on NPU |
| `whisper-hinglish-prime-int8` | Oriserve/Whisper-Hindi2Hinglish-Prime | INT8 | Roman Hinglish refine pass, GPU |
| `whisper-small-ml-int8` | openai/whisper-small | INT8 | Lightweight fallback |

### 5.3 Engine B: Nemotron 3.5 ASR Streaming (`openvino` crate, our own loop)
- **Model:** `nvidia/nemotron-3.5-asr-streaming-0.6b`. It's a cache-aware FastConformer encoder with an RNNT decoder (600M parameters) and covers 40 locales including **hi-IN**, with automatic language detection. NVIDIA says it follows Hindi-English switches mid-sentence (to be validated in Phase 0).
- **Conversion (CI):** NeMo checkpoint → ONNX with static streaming shapes (preprocessor, encoder, decoder, joint) → OpenVINO IR in FP16 and INT8. A community OpenVINO export (FluidInference) serves as a cross-check and a Phase 0 shortcut.
- **Streaming loop in Rust** (`crates/lekha-asr/src/nemotron.rs`, about 400 lines):
  1. Preprocessor IR: 128-bin log-mel features at 16 kHz.
  2. Encoder: fixed 121-frame chunks (112 new frames plus 9 frames of cache, about 1.12 s). The cache tensors (`cache_channel`, `cache_time`, `cache_len`) carry over between chunks. Static shapes suit the NPU.
  3. RNNT greedy decode: the decoder network (2× LSTM, state carried over) plus the joint network, with a cap on symbols per frame. Vocabulary lookup comes from `vocab.json`.
  4. Language prompt id per chunk (auto, en or hi). Language tags are stripped from the output.
  5. Finalize a segment on a VAD pause or sentence punctuation. Text before that shows as a partial.
- **Expected latency:** about 1.1–1.5 s from speech to screen.
- **Packs:** `nemotron35-ml-int8` (about 0.75 GB, default on NPU) and `nemotron35-ml-fp16` (about 1.3 GB).

### 5.4 Later engines
- `nemotron-en-0.6b`: English-only streaming.
- `indicconformer-hi`: AI4Bharat Hindi model (MIT).

### 5.5 Device manager (`lekha-devices`)
- Lists devices from the OpenVINO core and shows NPU and GPU driver versions on the Diagnostics page.
- **Fallback chain** for each engine (for example Nemotron: NPU → GPU → CPU). A failed compile is logged and you see one line, for example "NPU unavailable for this model, using GPU".
- **Compile cache** in `%LOCALAPPDATA%\Lekha\ov_cache`, so only the first start is slow.
- **"Test my hardware"** runs a bundled 60 s clip on every engine and device, measures real-time factor and peak RAM, and saves the best defaults.
- **Power-aware:** on battery, prefer the NPU and skip the refine pass. On mains power, run the refine pass automatically if you've turned it on.

---

## 6. English, Hindi and Hinglish

### 6.1 Language modes

| Mode | Live engine | Output |
|---|---|---|
| **Auto (default)** | Nemotron 3.5 (auto) | Mixed script, as spoken |
| English | Nemotron 3.5 (en) or Whisper turbo | Latin |
| Hindi | Nemotron 3.5 (hi) or Whisper turbo (hi) | Devanagari |
| **Hinglish (Roman)** | Nemotron 3.5 plus transliteration. Refine pass: Whisper Hinglish | "kal tak test plan share karna hai" |

### 6.2 Script handling (`lekha-lang`, Rust)
- **Devanagari → Roman** transliterator: rule-based, with a lookup table, schwa-deletion heuristics and a **Hinglish exceptions dictionary** ("है"→"hai", "नहीं"→"nahi", "क्या"→"kya"). The dictionary is editable in Settings and grows as you correct words.
- **Custom vocabulary:** names, products and acronyms. It goes into Whisper's initial prompt, and both engines get a fuzzy post-correction pass.
- **Evaluation set** (Phase 0): about 10 private clips of 30–60 s each (English, Hindi, Hinglish; quiet and noisy) with hand-written references. Kept in `eval/private/`, which git ignores. `lekha-cli eval` prints WER, CER and real-time factor per engine and device.

### 6.3 Copilot round trip

**Copy for Copilot** puts this on the clipboard (templates are editable):

```
You are my meeting-notes assistant. Meeting: "{title}" on {date}, {duration}.
Speakers: "Me" = {my_name}; "Others" = other participants. The transcript may be in
Hindi, English or Hinglish. Write the notes in English.

Reply EXACTLY in this format:
LEKHA-NOTES v1
## Summary
(5 lines max)
## Decisions
- ...
## Action Items
- [ ] <task> | owner: <name, or Me> | due: <YYYY-MM-DD or none>
## Open Questions
- ...
Do not invent facts. If an owner or date isn't stated, write "unknown" / "none".
--- TRANSCRIPT ---
{transcript}
--- END ---
```

- **Long meetings** are split into numbered parts. The last part asks Copilot to produce the single combined reply. The split size is set after testing your tenant's paste limit.
- **Paste notes:**
  - On a meeting page, press `Ctrl+Shift+V`, or accept the toast that appears when Lekha sees `LEKHA-NOTES v1` on the clipboard. Clipboard detection is opt-in and only reads the clipboard while a meeting is waiting for notes.
  - The parser (`pulldown-cmark`) pulls out the sections and the action-item lines.
  - A **Review dialog** shows each item with its owner, due date and a "This is mine" switch. Owners matching your name or aliases ("Me", "Rahul", "मैं") are marked as yours automatically. Edit, then save.
  - If Copilot ignores the format, fall back to a looser parse that finds the Action Items heading or `- [ ]` lines anywhere. As a last resort, save the notes as-is and add items by hand.

---

## 7. Diary and to-do (`lekha-diary`, `lekha-store`)

### 7.1 Data model (SQLite)

```sql
meetings      (id TEXT PK, title, started_at, ended_at, source_app, lang_mode,
               engine, device, transcript_path, audio_path NULL, status, tags)
segments      (meeting_id, idx, start_s, end_s, channel, lang, text)      -- + FTS5
notes         (meeting_id PK, markdown, source 'copilot'|'manual', version, updated_at)
action_items  (id PK, meeting_id NULL, text, owner, is_mine BOOL, due_date NULL,
               priority 0-2, status 'open'|'done'|'dropped', done_at NULL,
               transcript_ts NULL, created_at, updated_at)
journal_days  (date PK, markdown, updated_at)                              -- + FTS5
people        (name PK, aliases)          -- "me" aliases, frequent owners
reminders     (item_id, remind_at, sent BOOL)
search_index  (FTS5 virtual table over transcripts, notes, journal, items)
```

### 7.2 Files you own (works with Obsidian)

```
Documents\Lekha\
  2026\12\2026-12-08\
     1030 Sprint planning\  transcript.md  notes.md  meeting.json  [audio.flac]
     journal.md
  lekha.db              (index and to-do state; can be rebuilt from the files)
  backups\lekha-2026-12-08.zip   (automatic daily backup, keep the last 14)
```

- Markdown files are the source of truth for content. SQLite holds the index plus to-do status, and `lekha-cli reindex` rebuilds it from the files.
- **Storage folder** is chosen in Settings. If you point it at OneDrive, the data syncs to your company M365. That's your choice, and the app warns about it.

### 7.3 To-do features
- **Lists:**
  - **Today:** due today, plus items you've starred.
  - **Overdue:** shown in red.
  - **Upcoming:** the next 7 days.
  - **All mine:** grouped by meeting or by due date.
  - **Waiting on others:** items owned by someone else. A "Nudge" button copies a polite follow-up message.
  - **Done:** with completion dates, and **Undo**.
- **Tick to complete** sets `done_at`, adds a strike-through, and shows it on that meeting's page and the day page.
- **Quick add:** `Ctrl+N` anywhere, for example "Send deck to Priya fri !high". Due dates and priority are parsed from the text.
- **Edit inline:** text, owner, due date, priority, or move to another meeting.
- **Reminders** (Windows notifications through the Tauri plugin):
  - Morning digest at 09:30 (adjustable): "3 due today, 1 overdue".
  - Per-item reminders at a set time.
  - Tray badge showing the overdue count.
- **Carry-over:** at day end, open items due today roll into tomorrow's "Carried over" group, so nothing silently disappears.
- **Weekly review** (Friday, or on demand): meetings held, items completed, open items, decisions made. **Copy weekly summary for Copilot** turns it into a status update.

### 7.4 Memory budget (limit 10 GB)

| Component | Approx. RAM |
|---|---|
| Rust core (capture, pipeline, store, reminders) | 20–60 MB |
| WebView2 UI, only while the window is open | 80–200 MB |
| Audio ring buffers (spill to FLAC every 5 min) | under 50 MB |
| Nemotron 3.5 INT8 on NPU | about 1–1.5 GB |
| Whisper large-v3-turbo INT8 (if chosen live) | about 1.5–2.5 GB |
| Whisper Hinglish refine (loaded after the live engine is unloaded) | about 2–4 GB |
| **Typical peak** | **about 3–5 GB.** A hard cap in Settings unloads idle models. |

*(Model figures are estimates and will be replaced by Phase 0 measurements.)*

---

## 8. Audio capture (`lekha-audio`)

- **`wasapi` crate:** two shared-mode streams:
  - default **microphone** → channel **Me**
  - **loopback** of the default output device → channel **Others**
- **Default mode: Separate**, because you use a headset or headphones, so there's no echo. **Mixed mode** (one stream, no labels) is available for speaker use, along with a duplicate-text filter (drop a Me segment if it matches an Others segment within ±2 s).
- **Device changes:** when a Bluetooth headset connects or the default device changes, Lekha reopens the stream on the new device and the session continues.
- **Format:** native rate (usually 48 kHz) → mono → `rubato` resampling to 16 kHz `f32`.
- **Saving audio:** off by default. You can keep it as FLAC for the refine pass, with automatic deletion after N days (default 7).
- **Mac development:** the `AudioSource` trait has a `FileSource` (WAV or FLAC, played in real time) and a `SilenceSource`, so the whole pipeline runs on macOS.

---

## 9. Repository layout

```
lekha/
├─ README.md · LICENSE (MIT) · THIRD_PARTY_NOTICES.md · SECURITY.md · PRIVACY.md
├─ Cargo.toml                     # workspace
├─ crates/
│  ├─ lekha-audio/                # wasapi capture (cfg windows), FileSource, resample
│  ├─ lekha-vad/                  # Silero VAD via openvino (CPU)
│  ├─ lekha-asr/                  # AsrEngine trait, whisper.rs, nemotron.rs, registry.rs
│  ├─ lekha-devices/              # device listing, fallback, benchmark, compile cache
│  ├─ lekha-lang/                 # transliteration, Hinglish dictionary, vocabulary
│  ├─ lekha-store/                # SQLite + FTS5, Markdown files, backups, reindex
│  ├─ lekha-diary/                # notes parser, action items, reminders, weekly review
│  ├─ lekha-pipeline/             # capture → VAD → ASR → store orchestration
│  ├─ lekha-detect/               # (phase 6) meeting auto-detection, windows crate
│  └─ lekha-cli/                  # record / eval / bench / reindex / import-pack
├─ app/
│  ├─ src-tauri/                  # Tauri 2 shell: commands, tray, notifications, resources
│  └─ ui/                         # Svelte 5 + TS: Diary, To-Do, Live, Search, Settings
├─ tools/ (Python, CI only)
│  ├─ export_whisper.py           # optimum-cli export openvino (+ stateless NPU variant)
│  ├─ export_nemotron.py          # NeMo → ONNX (static streaming) → OpenVINO IR, NNCF INT8
│  ├─ make_model_pack.py          # zip + model.json + sha256
│  └─ requirements-ci.txt
├─ assets/sample_60s.wav          # self-recorded, consented demo clip (not a real meeting)
├─ spikes/                        # Phase 0 Rust mini-binaries
├─ docs/                          # architecture.md, hardware-results.md, copilot-format.md
└─ .github/workflows/
   ├─ ci.yml                      # fmt, clippy, tests: windows-latest + macos-latest
   ├─ spikes.yml                  # builds the spike zip for the ThinkPad
   ├─ models.yml                  # manual: convert models → Release "models-vN"
   └─ release.yml                 # tag v*: tauri build → NSIS installer + portable zip
```

`.gitignore` includes `eval/private/`, `Documents/`, `*.flac`, `*.wav` (except `assets/`), `models/`, `ov_cache/` and `target/`. A pre-commit hook blocks audio and transcript files.

---

## 10. Build, packaging and model delivery

### 10.1 OpenVINO runtime in a Rust app
- In CI, download the **OpenVINO GenAI Windows archive** (it includes OpenVINO core). Build the `openvino` and `openvino-genai` crates with **runtime linking**, so the libraries load from a known path at start-up.
- Ship `openvino.dll`, `openvino_c.dll`, `openvino_genai.dll`, `openvino_genai_c.dll`, the CPU, GPU and NPU plugin DLLs, `openvino_tokenizers`, and TBB as **Tauri resources** next to the exe.
- Pin exact versions (crate ↔ OpenVINO release) in `Cargo.toml` and in CI. Phase 0 confirms which OpenVINO release the current crates support.
- **Fallback if the `openvino-genai` crate is missing something we need** (for example NPU properties or word timestamps): call the C API directly through `openvino-genai-sys`, or in the worst case add a tiny C++ shim compiled in CI.

### 10.2 Workflows
- **`ci.yml`:** `cargo fmt`, `clippy` and `cargo test` on Windows and macOS. UI type-check and unit tests. The pipeline test uses `FileSource` and the small Whisper pack (CPU).
- **`spikes.yml`:** builds `spike-devices.exe`, `spike-whisper.exe`, `spike-nemotron.exe` and `spike-loopback.exe` with DLLs and small models into **`lekha-spikes.zip`**.
- **`models.yml`** (manual run): uses Python with `optimum[openvino]`, `nncf` and `nemo_toolkit[asr]`. It converts each pack, smoke-tests it on CPU, writes `model.json` with its SHA-256, and uploads each zip (under 2 GiB) to Release `models-vN`.
- **`release.yml`** (on a `v*` tag): `tauri build` produces an **NSIS installer** that includes the default pack (Nemotron INT8 plus Whisper small), a **portable zip**, and `SHA256SUMS.txt`.

### 10.3 Getting models onto the laptop (no Hugging Face needed)
1. The installer includes the default model pack, so Lekha works offline straight away.
2. For extra packs, download the zip from **GitHub Releases** (or the **Google Drive** mirror), then use **Settings → Models → Import pack**. The SHA-256 is checked, then the pack is installed to `%LOCALAPPDATA%\Lekha\models`.
3. The app never downloads anything by itself.

### 10.4 Developing on the Mac
- Rust, Tauri and the Svelte UI all run natively on macOS. The Diary, To-Do, Search and Settings screens are built and tested entirely on the Mac.
- OpenVINO runs on the macOS CPU, so the pipeline runs with `FileSource`. WASAPI capture and NPU/GPU are tested only on the ThinkPad.
- Loop: push → CI builds Windows artifacts → download them on the ThinkPad → run `lekha-cli bench` and `lekha-cli eval` → results go into `docs/hardware-results.md`.

---

## 11. Phased delivery

> Rough estimates assume one developer working part-time with Claude's help. Each phase ends with something you can run.

### Phase 0: Hardware spikes (3–4 days) ⚠️ first

| # | Spike (Rust binary in `lekha-spikes.zip`) | Pass criteria |
|---|---|---|
| 0.1 | `spike-devices` | Lists `CPU`, `GPU` and `NPU`, plus driver versions |
| 0.2 | `spike-whisper` (turbo INT8 on GPU, INT4 stateless on NPU, 60 s clip) | Real-time factor under 0.5, correct text |
| 0.3 | `spike-nemotron` (community IR, chunked, NPU then GPU) | Compiles on NPU, real-time factor under 0.5 |
| 0.4 | `spike-loopback` (2 min Teams test call, headset) | Clean Me and Others WAV files |
| 0.5 | `lekha-cli eval` on your 10 private clips | WER/CER table → final defaults |
| 0.6 | Runs from the portable zip with nothing installed | Not blocked by antivirus or SmartScreen policy |

**Gate:** any engine that fails on the NPU defaults to the GPU, and its NPU support moves to Phase 6.

### Phase 1: Rust core pipeline, CLI (1–1.5 weeks)
- Workspace and crates: `audio`, `vad`, `asr` (Whisper), `devices`, `pipeline`, `store` (basic).
- `lekha-cli record --engine whisper-ov --device GPU --mode auto` streams the transcript to the terminal and writes it to the diary folder.
- **Done when:** a 30-minute Teams call on the ThinkPad gives a complete, time-aligned Me/Others transcript, with no dropped audio and under 5 GB RAM.

### Phase 2: Nemotron and languages (1–1.5 weeks)
- `nemotron.rs` streaming loop, plus a golden test against the NeMo reference (in CI).
- `export_nemotron.py` in `models.yml`.
- `lekha-lang`: transliteration, Hinglish dictionary, vocabulary correction.
- **Done when:** both engines can be switched at runtime. Hinglish accuracy meets the target set from Phase 0. NPU, or a clean fallback, works.

### Phase 3: Tauri app shell and live view (1 week)
- Tray, start/stop, global hotkey (`Ctrl+Alt+R`), live transcript, bookmarks, Settings, Diagnostics and benchmark.
- "Copy for Copilot" with templates and chunking.
- WebView destroyed when hidden, and single-instance.
- **Done when:** you can install it, record from the tray and copy to Copilot.

### Phase 4: Diary and to-do (1.5–2 weeks)
- SQLite schema, Markdown file layout, daily backups, reindex.
- Diary calendar, day page, meeting page and journal editor.
- Notes paste, parser, Review dialog and action items.
- To-Do smart lists, tick/undo, quick add, inline edit, reminders, morning digest, tray badge, carry-over.
- Global search (FTS5).
- **Done when:** a full week of real meetings is captured, notes are imported, and to-dos are ticked off without leaving Lekha.

### Phase 5: Packaging and releases (3–4 days)
- `release.yml`: NSIS installer with bundled DLLs and the default pack, plus the portable zip.
- `models.yml` covering all packs. Import-pack UI with checksum checks.
- First-run onboarding: pick mic, test loopback, enter your name and aliases, recording-consent reminder.
- **Done when:** a clean Windows 11 machine goes from installer to transcript to notes to ticked to-do with no network connection.

### Phase 6: Extras (pick and choose)
- **Meeting auto-detection:** a meeting app is running **and** the mic is in use (Windows CapabilityAccessManager registry, `LastUsedTimeStop == 0`). Lekha then prompts "Record 'Sprint planning (Teams)'?", or starts automatically per app. The title comes from the window.
- **Post-meeting refine pass** on the GPU, with a diff view.
- **Telling other speakers apart** (streaming diarization model on the Others channel).
- **Local LLM summaries and action-item extraction** through OpenVINO GenAI's LLM pipeline on the NPU, as an alternative to Copilot.
- **Outlook calendar titles** through local COM (no Graph calls).
- **Export:** weekly report (.md or .docx), to-dos to .csv.

**Rough total for Phases 0–5: 6–8 weeks part-time.** Rust adds some time at first compared with Python, but keeps the app lean.

---

## 12. Licensing and compliance

| Item | License | Action |
|---|---|---|
| Lekha code | MIT | `LICENSE` |
| Tauri, `wasapi`, `rubato`, `rusqlite`, Svelte | MIT / Apache-2.0 | Notices |
| OpenVINO, OpenVINO GenAI, `openvino-rs` | Apache-2.0 | Notices, ship the license with the DLLs |
| Whisper weights | MIT | Notices |
| Oriserve Whisper-Hindi2Hinglish | Apache-2.0 | Include LICENSE in the pack |
| **Nemotron 3.5 ASR** | NVIDIA pages list **OpenMDW-1.1** or the **NVIDIA Open Model License** | ⚠️ Confirm on the official model card that redistributing converted weights is allowed **before** publishing packs. Convert only from the official repo. Fallback: publish the conversion script and build packs in a private CI run. |
| Silero VAD | MIT | Notices |

**Privacy and workplace:**
- Onboarding shows a recording-consent reminder, with an optional notice you can paste into meeting chat. Follow your company policy.
- Public repo hygiene: no recordings, transcripts, company names or internal URLs. A pre-commit hook enforces this.
- Unsigned exe: the portable zip works around installer restrictions. Request an IT allow-list entry if antivirus blocks it. Code signing can come later.
- Pasting into Copilot keeps data inside your company's M365 boundary. Use judgement for sensitive meetings.

---

## 13. Risks and mitigations

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Model doesn't compile on the Meteor Lake NPU | Medium | Medium | Static-shape exports, Phase 0 spike, GPU fallback |
| `openvino-genai` Rust crate lags behind the C API (NPU properties, timestamps) | Medium | Medium | Call `-sys` directly, C++ shim fallback, pin versions |
| Nemotron Rust port has accuracy bugs | Medium | High | Golden tests against NeMo, community IR cross-check |
| Hinglish accuracy is weak | Medium | High | Private eval set, Hinglish Whisper refine, dictionary and vocabulary |
| Copilot ignores the notes format | Medium | Low | Loose parser fallback, Review dialog, manual add |
| Antivirus blocks unsigned exe or DLLs | Medium | High | Portable zip, IT allow-list, code signing later |
| WebView2 memory higher than expected | Low | Low | Destroy WebView when hidden. Core keeps running. |
| Nemotron license blocks redistributing packs | Low–Medium | Medium | Ship the script and build packs privately |
| Data loss | Low | High | Markdown as source of truth, SQLite WAL, daily zip backups |

---

## 14. Settled decisions

- CPU: **Core Ultra 7 165U** ✓ · OS: **Windows 11** ✓ · Downloads from **GitHub and Google Drive** ✓
- Audio: **headset or headphones**, so **Separate (Me/Others)** is the default ✓
- Name: **Lekha** ✓ · Stack: **Rust plus Tauri** ✓ · Notes: **Copilot copy and paste** ✓

### Still to decide (with defaults; change them any time)
1. Hinglish output script: **Roman** (default)
2. Keep audio after meetings: **no** (default), or keep for 7 days for the refine pass
3. Morning digest time: **09:30**
4. Storage folder: **Documents\Lekha** (local, not OneDrive)

---

## 15. Next steps
1. I create the `lekha` repo skeleton: the Cargo workspace, the Tauri shell with a placeholder UI, the `spikes/` binaries, and all four workflows.
2. You push it to a new public GitHub repo, run `spikes.yml` and `models.yml`, and download `lekha-spikes.zip` onto the ThinkPad.
3. You send back the spike output and the eval table, and we lock the defaults.
4. Phases 1–5.

---

### References
- `openvino-genai` Rust crate (Whisper, LLM pipelines): https://docs.rs/openvino-genai
- `openvino-rs` (Intel's Rust bindings): https://github.com/intel/openvino-rs
- OpenVINO GenAI C API, Whisper sample: https://openvinotoolkit.github.io/openvino.genai/docs/samples/c/whisper_speech_recognition
- Whisper on NPU (static pipeline, stateless export): https://openvinotoolkit.github.io/openvino.genai/docs/samples/js/whisper_speech_recognition
- `wasapi` crate (loopback capture): https://github.com/HEnquist/wasapi-rs
- Tauri vs Electron benchmarks (2026): https://tech-insider.org/tauri-vs-electron-2026/
- Nemotron 3.5 ASR Streaming 0.6B: https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b
- Nemotron NIM locales (includes hi-IN): https://docs.nvidia.com/nim/speech/26.05.0/about/release-notes.html
- NVIDIA on Hindi-English code-switching: https://perspectives.nvidia.com/nemotron-speech/task/faq/what-open-speech-models-handle-hindi-english-or-mandarin-english-code-switching/
- Nemotron 3.5 OpenVINO IR (community): https://huggingface.co/FluidInference/Nemotron-3.5-ASR-Streaming-Multilingual-0.6b-ov
- Parakeet on Intel NPU (Core Ultra 7 155H benchmark): https://huggingface.co/FluidInference/parakeet-tdt-0.6b-v2-ov
- Whisper-Hindi2Hinglish (Oriserve): https://huggingface.co/Oriserve/Whisper-Hindi2Hinglish-Swift
- GitHub file and release limits: https://docs.github.com/en/repositories/working-with-files/managing-large-files/about-large-files-on-github
- Intel NPU driver notes (Windows 11): https://downloadmirror.intel.com/870903/NPU_Win_Release_Notes_v32.0.100.4511.pdf
