# HANDOFF — Lekha

*Written 8 Dec 2026 at the end of the planning session. Nothing has been built yet: there is no code, only research and a plan.*

## 1. The user's request in their own words (condensed)
- A local Windows app that keeps taking notes of every meeting they join.
- Runs locally, with a **local speech-to-text model**.
- Use the **Intel GPU and NPU from the first draft**.
- Support multiple engines, **Whisper and NVIDIA Nemotron**, selectable.
- **Inference lives inside the app** (no separate server).
- **Hindi, English and Hinglish.**
- **Company laptop blocks Ollama and Hugging Face**, so everything must come from **one GitHub repo** (Releases for large files). Google Drive and GitHub downloads work.
- **Summaries: copy and paste into Microsoft 365 Copilot** (the Copilot API isn't available to them). The app only transcribes.
- Add a **diary** (all meeting notes well kept) and a **to-do list** where action items can be ticked off.
- **Use Rust wherever possible** to keep memory low.
- Developed on a **personal Mac**, pushed to a **public GitHub repo**.
- Name: "innovative and professional", so we chose **Lekha**.

## 2. Environment facts
| Item | Value |
|---|---|
| Target machine | Lenovo ThinkPad, **Intel Core Ultra 7 165U** (Meteor Lake: NPU, Intel Graphics iGPU), 32 GB RAM, **Windows 11** |
| RAM budget | up to **10 GB** |
| Audio | **Headset in the office, headphones at home**, so use separate Me/Others channels |
| Dev machine | personal Mac |
| Downloads allowed at work | github.com and Google Drive |
| Blocked at work | Ollama, Hugging Face |

## 3. Decisions made (see `docs/IMPLEMENTATION_PLAN.md` for the detail)
- **Stack:** Rust workspace + Tauri 2 + Svelte 5. Python only in CI for model conversion.
- **Inference:** OpenVINO in-process, using the `openvino-genai` crate (Whisper) and the `openvino` crate (Nemotron streaming loop, VAD). OpenVINO is the only runtime found that reaches the Intel NPU.
- **Engines:** (A) Whisper through OpenVINO GenAI. (B) NVIDIA Nemotron 3.5 ASR Streaming 0.6B, a streaming FastConformer-RNNT with our own Rust streaming loop. Both sit behind an `AsrEngine` trait with a `model.json` manifest per pack.
- **Default live engine:** Nemotron 3.5 on the NPU. **Refine pass:** Whisper Hinglish fine-tune on the GPU after the meeting, on mains power (Phase 6).
- **Audio:** `wasapi` crate, mic → "Me", loopback → "Others", 48 kHz → 16 kHz with `rubato`.
- **Copilot:** manual copy and paste both ways. The prompt forces a `LEKHA-NOTES v1` format (see `docs/copilot-format.md`) so we can parse action items into the to-do list.
- **Storage:** Markdown files as the source of truth plus SQLite (FTS5) for the index and to-do state. Folder `Documents\Lekha`. Daily zip backups.
- **Packaging:** Tauri NSIS installer with the default pack bundled, plus a portable zip. Large packs ship as GitHub Release zips (each under 2 GiB) and are imported via Settings → Models → Import pack, with SHA-256 checks.
- **Hinglish:** Auto mode uses Nemotron; "Roman Hinglish" adds a rule-based Devanagari → Roman transliterator plus an editable dictionary. The refine pass uses a Roman-output Whisper fine-tune.

## 4. Research findings (with sources). Verify before relying on them.
- **Existing OSS projects** (we chose to build rather than fork, because of Rust, Nemotron, the diary and to-do features, and NPU needs): Meetily (MIT, Rust/Tauri, Whisper/Parakeet, Ollama; auto-detect is Pro-only) <https://github.com/Zackriya-Solutions/meetily>; Meeting Assistant (joactr, Windows) <https://github.com/joactr/meeting-assistant>; LocalScribe (C#/WPF, whisper.cpp) <https://github.com/imnotwallace/LocalScribe>; Anarlog/Char (MIT, local-first, SQLite) <https://github.com/fastrepl/anarlog>. **Worth skimming Meetily's audio capture and Anarlog's data model before writing ours.**
- **Rust bindings:** `openvino-genai` (safe bindings with `WhisperPipeline`) <https://docs.rs/openvino-genai>; `openvino-rs` (Intel) <https://github.com/intel/openvino-rs> (needs OpenVINO 2025.1 or later); `wasapi` crate <https://github.com/HEnquist/wasapi-rs>.
- **Whisper on NPU:** needs `STATIC_PIPELINE` and models exported with `--disable-stateful`. <https://openvinotoolkit.github.io/openvino.genai/docs/samples/js/whisper_speech_recognition>. An INT4 turbo model for NPU exists: <https://huggingface.co/FluidInference/whisper-large-v3-turbo-int4-ov-npu>.
- **Nemotron 3.5 ASR Streaming 0.6B** (June 2026): 40 locales incl. hi-IN with auto language detection <https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b>. NVIDIA claims Hindi-English code-switching support <https://perspectives.nvidia.com/nemotron-speech/task/faq/what-open-speech-models-handle-hindi-english-or-mandarin-english-code-switching/> (vendor claim, untested).
- **Community OpenVINO IR of Nemotron 3.5:** <https://huggingface.co/FluidInference/Nemotron-3.5-ASR-Streaming-Multilingual-0.6b-ov>. Chunk = 112 mel frames + 9 cache frames (121); encoder caches `cache_channel [1,24,56,1024]`, `cache_time [1,24,1024,8]`, `cache_len [1]`; 128-bin log-mel at 16 kHz; RNNT decoder = 2×LSTM (640 units); joint vocab 13088 with blank = 13087; per-chunk `prompt_id` (auto = 101, see `metadata.json`). Sizes: fp32 ≈ 2.5 GB, fp16 ≈ 1.3 GB, int8 ≈ 749 MB. It was measured only on a Xeon CPU (RTFx ≈ 3.66×). **No NPU or iGPU numbers are published.** It targets a runtime called `eddy-audio` (<https://github.com/FluidInference/eddy-audio>), whose language and Windows support we did not confirm.
- **NPU precedent:** Parakeet TDT 0.6B v2 ran at about 38× real time on the NPU of a Core Ultra 7 155H (Meteor Lake, same generation) via `eddy`. <https://huggingface.co/FluidInference/parakeet-tdt-0.6b-v2-ov>. Known NPU pitfalls: dynamic shapes fail to compile (use static chunk shapes), some INT8 ONNX graphs break, and negative `LogSoftmax` axes need normalising (<https://github.com/FluidInference/eddy-audio/pull/13>).
- **Hinglish models:** Oriserve Whisper-Hindi2Hinglish (Apache-2.0; emits Roman script) <https://huggingface.co/Oriserve/Whisper-Hindi2Hinglish-Swift>; Trelis Whisper Hinglish preview (check license) <https://huggingface.co/Trelis/whisper-hinglish-preview>; AI4Bharat IndicConformer (MIT, Hindi) <https://github.com/AI4Bharat/IndicConformerASR>.
- **GitHub limits:** release assets under 2 GiB each; git files blocked over 100 MiB. <https://docs.github.com/en/repositories/working-with-files/managing-large-files/about-large-files-on-github>
- **Copilot Chat API** exists but needs a Microsoft 365 Copilot add-on license and delegated tokens, and the free Copilot Chat has no API. The user chose copy and paste, so that's out of scope.
- **Windows 11 is required for the Intel NPU driver** <https://downloadmirror.intel.com/870903/NPU_Win_Release_Notes_v32.0.100.4511.pdf>.

## 5. Unverified assumptions and open risks. Check these first.
1. **The Rust `openvino-genai` crate may not expose everything we need** (NPU properties like `STATIC_PIPELINE`, word timestamps, language config). Fallbacks: `openvino-genai-sys` (C API) or a small C++ shim built in CI.
2. **OpenVINO ↔ crate version compatibility** has to be pinned, and runtime linking with bundled DLLs must work from a Tauri app.
3. **Nemotron on the Meteor Lake NPU** is unproven (no published numbers). It may need a graph rewrite or may fall back to the GPU. Phase 0 spike 0.3 decides this.
4. **Nemotron ONNX/IR export with static streaming shapes** is our own work to do in CI (NeMo → ONNX → OpenVINO IR + NNCF INT8). The community IR is a shortcut and a reference.
5. **Nemotron license for redistributing converted weights.** NVIDIA pages show **OpenMDW-1.1** in some places and the **NVIDIA Open Model License** in others, and one community port's provenance was questioned. **Read the official model card before publishing packs.** Fallback: publish the conversion script and let CI build packs privately.
6. **Hinglish quality** of Nemotron (mixed script output) is unmeasured. The Roman transliteration is approximate.
7. **Model RAM figures** in the plan are estimates.
8. **Copilot may not follow the `LEKHA-NOTES v1` format.** The parser needs a loose fallback.
9. **Antivirus/SmartScreen** may block an unsigned exe or DLLs on the work laptop.
10. **Workplace policy:** the developer should confirm they may publish this and run it at work, and should respect recording-consent rules. Remind them in onboarding.

## 6. Open questions with defaults (change anytime)
| Question | Default |
|---|---|
| Hinglish output script | Roman |
| Keep audio after a meeting | No (optional 7 days for the refine pass) |
| Morning digest time | 09:30 |
| Storage folder | `Documents\Lekha` (local, not OneDrive) |
| GitHub username / repo visibility | Public repo `lekha` (username not given) |

## 7. How to start (first session with Claude Code)
1. `git init lekha`, then copy this folder's `CLAUDE.md`, `HANDOFF.md` and `docs/` into it.
2. Scaffold the Cargo workspace per `docs/IMPLEMENTATION_PLAN.md` §9, plus the Tauri 2 shell with a placeholder UI.
3. Write the **Phase 0 spike binaries** (`docs/phase0-spikes.md`) and the `spikes.yml` workflow so the developer can run them on the ThinkPad.
4. Write `ci.yml`, the pre-commit hook and the `.gitignore` rules.
5. **Stop and ask the developer to run the spikes** on the ThinkPad and share the output before building Phase 1.
6. Use `docs/schema.sql` and `docs/copilot-format.md` when you reach Phase 4.

## 8. Decision log (append here)
| Date | Decision | Why |
|---|---|---|
| 2026-12-08 | Build new instead of forking Meetily | Rust + Nemotron + NPU + diary/to-do requirements; fork would fight its design |
| 2026-12-08 | Copilot via copy and paste | No Copilot API license; avoids IT approval |
| 2026-12-08 | OpenVINO as the single runtime | Only practical path to the Intel NPU |
| 2026-12-08 | Tauri 2 + Svelte over Qt | Low idle memory; WebView can be destroyed when hidden |
| 2026-12-08 | Pin OpenVINO GenAI 2026.5.0 with openvino-rs 0.11.2 (`tools/openvino.json`, `Cargo.toml`) | Latest release; Whisper and Nemotron ran with it on the Mac CPU |
| 2026-12-08 | Compute Nemotron log-mel in Rust, not with the preprocessor graph | The graph has a dynamic shape, which the NPU cannot compile |
| 2026-12-08 | Rewrite boolean `BitwiseNot` to `LogicalNot` in the encoder XML at load | eddy-audio reports the NPU otherwise produces empty transcripts |
| 2026-12-08 | Spikes run each model/device in a child process; Whisper NPU is tried with and without `STATIC_PIPELINE` | A driver crash loses one row; the property may be unnecessary |
| 2026-12-08 | No device properties on Apple Silicon | The bindings call variadic C functions through fixed signatures, which is wrong on arm64 macOS |
| 2026-12-08 | Spike models are built as short-lived Actions artifacts, not Releases, with licence files included | Official Nemotron card says OpenMDW-1.1, which allows redistribution with a licence copy. Developer to confirm before publishing Release packs |
| 2026-12-08 | No sample clip in git; the developer records one on the laptop | Avoids committing voice data and licensed TTS audio |
| 2026-12-08 | Copyright line reads "Lekha contributors" | Keeps personal names out of the public repo; change if wanted |
| 2026-12-08 | **Pivot to Android** (OnePlus 11); Windows app paused, code kept | Running the spikes raised a security concern on the work laptop |
| 2026-12-08 | Phone records laptop speakers and the user through its mic; one channel | Developer's choice; no Me/Others labels |
| 2026-12-08 | Notes by Gemini API (user's key and model name) or copy and paste | Developer's choice; ends the "no network" rule for this one request |
| 2026-12-08 | Speech stays on the phone, via sherpa-onnx | It ships Nemotron 3.5 streaming INT8 and an Android AAR; OpenVINO does not apply |
| 2026-12-08 | Developer decided company approval is not a concern for this project | Developer's call and responsibility; consent reminder stays in the app |

| 2026-12-08 | Android app is all Kotlin and Jetpack Compose | Developer confirmed; replaces "Rust wherever possible" for this app |
| 2026-12-08 | App ID `in.lekha.android`, Kotlin package `app.lekha`; min SDK 33, target 36, compile 37.2 | `in` is a Kotlin keyword; the OnePlus 11 ships with Android 13 or later |
| 2026-12-08 | Record 16 kHz mono WAV from `VOICE_RECOGNITION`, header refreshed every 5 s | Matches the speech models; survives a killed process |
| 2026-12-08 | The app has no internet permission until the Gemini step | Makes the privacy claim checkable |
| 2026-12-08 | Refuse to record without notification permission | Recording must always be visible |
| 2026-12-08 | Build the recorder before the audio check, and use it for the check | Tests the real capture path instead of the phone's own recorder |
| 2026-12-08 | Speech model is Whisper large-v3-turbo INT8, not Nemotron; transcribe after recording | Clearly better on the first phone clip (one mostly English sample, judged by reading) |
| 2026-12-08 | Split audio at quiet points in our own code rather than adding a VAD model | Enough to measure with; revisit Silero VAD if cuts or silence handling disappoint |
| 2026-12-08 | sherpa-onnx 2.0.3 AAR fetched at build time with a pinned SHA-256, not committed | 52 MB binary |
| 2026-12-08 | Keep the screen on while transcribing | With the screen off the OnePlus 11 took 6 to 11 minutes for a piece that takes 13 s |
| 2026-12-08 | Gemini through the Interactions API with `store: false`; default model `gemini-3.5-flash-lite`, editable | Current recommended API; it stores requests unless told not to |
| 2026-12-08 | Notes and tasks in Android's own SQLite; no Room | Two tables; avoids an annotation processor |
| 2026-12-08 | Deleting a recording keeps its notes and tasks | To-dos should outlive the audio |
| 2026-12-08 | Internet permission added for the one Gemini request | As planned; cleartext traffic stays disabled |
| 2026-12-08 | Layout "recorder first" with a bottom navigation bar | Developer chose it from three mockups |
| 2026-12-08 | Follow design rules from nutlope/hallmark, without installing it | It targets web pages, and installing adds scripts and an every-edit hook. Rules used: one primary action, rows with dividers, destructive actions in menus, empty states that say what to do |
| 2026-12-08 | Database version 2 adds meeting names | Keeps existing notes and tasks |
| 2026-12-11 | **Proposed, not decided:** more providers, editable prompts, a local Qwen model and ADHD-focused assistant features, in `docs/ASSISTANT_PLAN.md` | Developer request; widens the network rule in CLAUDE.md, so it needs a yes first |
| 2026-12-11 | **Decided (developer: "Yes, start"):** transcript text may go to any service the user sets up, after confirmation; CLAUDE.md and PRIVACY.md updated | Widens the old "one request to Gemini" rule |
| 2026-12-11 | Note styles are editable templates; built-ins are stored as overrides, so "Reset" deletes the override | Keeps the shipped defaults in code |
| 2026-12-11 | Claude and OpenAI-compatible calls use plain HTTPS, like Gemini, not the Anthropic or OpenAI SDKs | No extra libraries on the phone; one small client for all three. The Claude request is the plain Messages API, `anthropic-version: 2023-06-01` |
| 2026-12-11 | The Gemini and Claude apps are reached through Android's share sheet, not by package name | No guessing package names; works with any chat app |
| 2026-12-11 | Today is its own tab; Record stays the home screen | Developer chose "recorder first"; Today needs room |
| 2026-12-11 | At most three picks a day, and overdue tasks become "needs a decision" with undoable "let go" | Reduces overwhelm; nothing is lost because dropped tasks are kept |
| 2026-12-11 | One inexact alarm (`setAndAllowWhileIdle`) drives all reminders; no exact-alarm permission | Reminders can be a few minutes late; avoids a special permission |
| 2026-12-11 | Marks are stored as seconds into the audio file; the assistant is told about them in the prompt | Cheap, and works with every provider |
| 2026-12-11 | Morning plan stays silent when there is nothing to plan | Avoid noise |
| 2026-12-11 | Not built yet: widget and quick-settings tile (recording needs a visible screen), AI first-step suggestions | Shortcuts cover quick start for now |
| 2026-12-11 | minSdk raised to 34 | The quick-settings tile needs a PendingIntent API added in Android 14; the target phone runs Android 16 |
| 2026-12-11 | Widget is plain RemoteViews, not Glance | One small layout; no extra library |
| 2026-12-11 | Search uses SQLite FTS4 (unicode61), rebuilt from the data when stale | Works for Hindi words; the index is never the only copy |
| 2026-12-11 | Roman letters are rule-based (dictionary + syllables), shown only on request; the stored transcript stays Devanagari | No model; reversible |
| 2026-12-11 | Backup holds only the database and transcripts, validated on restore | Keys and audio never leave the phone |
| 2026-12-11 | Notes on the phone: llama.cpp v1.1.1 (pinned commit, fetched at build time) with Qwen3-4B Q4_K_M, thinking switched off, 6k context, 4 threads | Apache-2.0 model that fits in memory beside nothing else; the file is imported and SHA-256 checked, never downloaded by the app |
| 2026-12-11 | Long meetings are summarised in parts of at most 3,600 tokens and the notes written from the condensed parts | The small model cannot read an hour in one go |
| 2026-12-11 | The on-phone writer is a separate path, not a `Provider` | It has no key, host or confirmation; "Ask my meetings" and "Break it down" still need a cloud service |
| 2026-12-11 | Direct "Send to Claude / Gemini" buttons (package `com.anthropic.claude`, `com.google.android.apps.bard`) replace relying on the share sheet alone. Supersedes the earlier "no package names" entry | Developer has no API keys, so the installed apps are the main route. Both packages accept `ACTION_SEND` text on the OnePlus 11. Buttons show only for installed apps (`<queries>`); the share sheet stays for other apps |
| 2026-12-11 | After a hand-off, returning to Lekha reads the clipboard once and uses it if it looks like notes; "Use the copied reply" does it by hand | The user copies the reply in the app; no clipboard reading otherwise |
| 2026-12-11 | Ask my meetings and Break it down also use the apps when no key is saved; Break it down offers them beside a saved key | Same reason; only the question and excerpts, or one task, are handed over |
| 2026-12-15 | Audio may leave the phone only to the developer's own Mac over Tailscale, off by default (supersedes "audio never leaves the phone") | The on-phone writer is slow and Tara (Whisper large-v3 tuned for Hindi/Hinglish, 3 GB) fits a Mac, not a phone. Decided by the developer in chat |
| 2026-12-15 | Mac server: FastAPI + SQLite queue + one worker; the speech model sits behind one `Transcriber` interface and is loaded only while jobs run, then freed; notes come from `claude -p` with no tools | Tomorrow's test picks the model by config, not code |
| 2026-12-16 | Mac server: the speech model runs in a child process that exits after each batch; Rust (candle) not adopted | Measured: candle with Metal was about 3.4x slower than PyTorch and used no less memory; exiting the process returns all of it |
| 2026-12-16 | Phone side of the Mac link: plain HTTP allowed only to `*.ts.net` (network security config), bearer token in the Keystore, results fetched every 15 minutes and on opening, notes reviewed like pasted ones | Tailscale already encrypts the tunnel; the review step keeps the user's check before tasks are added |
| 2026-12-16 | Mac link has two routes: home-network address first, Tailscale name second; the server accepts only loopback, private and Tailscale client addresses; the phone sends the token only after the Mac answers an HMAC challenge | The developer works from home 3 days a week; a stranger holding the same private IP on another network must not get the token or audio. Cleartext is allowed at the network layer (Android cannot restrict it to private IPs); the app accepts only private or .ts.net addresses for the Mac |
| 2026-12-16 | Dark redesign (near-black, one lavender accent, red only while recording, floating tab bar) applied through one theme; fixed dark, not following the phone's setting. Space Grotesk and DM Sans are not bundled yet (needs a font download the developer has not approved), so the phone's own fonts are used and `LekhaFonts` is the one place to change | The developer approved the dark row of the redesign. Projects and Learn tabs are not built: they are new features, not restyling |
| 2026-12-16 | Recording modes Online call / Room / Just me under the record button and on the recording card; last pick remembered; can change mid-recording (the microphone is reopened, same file). Online call opens the UNPROCESSED input where the phone has it and switches the phone's noise suppression, gain control and echo cancellation off; Room opens MIC with gain control on and +12 dB in software; Just me keeps VOICE_RECOGNITION with noise suppression on | Voices from laptop speakers are faint and the call-oriented cleaning treats them as noise. Not yet heard on the phone: which input each phone really opens is the thing to test |
| 2026-12-16 | Mac clean-up before the speech model (`server/lekha_server/audio.py`): even out loudness, mute silences of 1 s or more (never anything above -55 dB, so faint voices are safe), soft limit. A tidied copy of the same length is made; the original is kept until deleted as before | Same length keeps time marks and bookmarks aligned. Measured on the 54 s clip: median speech level -46.6 dB to -28.0 dB, 0.5% muted, peak 0.93 |
| 2026-12-16 | Quiet recording (Settings, on by default): silent recording channel, no app buzz on Mark, "Notes are ready" on a low-importance channel, no screen takeover. Android's own notification and microphone dot stay | The developer's wish for recording that does not draw attention in a meeting. Consent reminder (first recording) is unchanged |
| 2026-12-16 | Double-press volume down starts or stops recording through an accessibility service the developer switches on once (key events only; it reads no screen content). Android does not let an accessibility service start a microphone service from the background, so starting tries directly, then a see-through screen, then buzzes three times; stopping needs no Intent and always works. The first press still lowers the volume | Checked against developer.android.com (foreground-service and background-start exemption lists). Whether the see-through screen is allowed to start from the background on this phone is unknown until tested |
| 2026-12-16 | Mac server runs as two launchd user agents (`in.lekha.server`, `in.lekha.worker`), loaded with the developer's yes; `claude setup-token` not run because `claude -p` already works from a launchd job with his login | Tested with a one-shot launchd job. Agents start at login, not at power-on |
| 2026-12-16 | App renamed Sherpa in everything the user sees (launcher label, titles, notifications, settings text, clipboard labels). Package id `in.lekha.android`, signing key, code names, repo folder, server paths and launchd job names stay "lekha" | The developer asked for the name; the package id stays so the phone installs it as an update and keeps his data |
| 2026-12-18 | Pause while recording: the microphone is let go while paused (the phone's indicator goes out), the same WAV file carries on, the timer and the notification clock stop. Pause is on Home and in the notification | Part of the redesign |
| 2026-12-18 | Projects and Learn tabs, built only from what the saved notes already say: projects are named by the user, meetings are filed under one (from the meeting menu, or the project picked on Home for new recordings); a project card counts your open to-dos, decisions this week and meetings, and "Prep for next call" lists up to five lines (Decided, Open, Waiting, Raise) taken from the notes and to-dos. Learn shows this week's decisions and open questions, four counts, and one open question to think through today. Nothing is generated by a model. Not built: talk share, first-spoke time, filler words, the Coach tab and "phrase to try", because they need the transcript to say who spoke | The design's numbers cannot be had without speaker labels; showing invented ones would mislead |
| 2026-12-18 | Space Grotesk (headings) and DM Sans (body) bundled as variable fonts in `res/font` (about 380 KB), from github.com/google/fonts, SIL OFL 1.1 with texts in `licenses/` | The developer said yes to the download |
| 2026-12-18 | Tab bar is Home, Today, Meetings, Projects, Learn. Settings is the gear on Home; the full to-do list is "All to-dos" on Today. The design's Today-on-Home to-do card and "Next call" time are not built (no calendar link) | Keeps every existing screen reachable without a seven-tab bar |
| 2026-12-18 | Review card on the meeting page: while notes wait for review (pasted, from Gemini, from the phone's writer, or from the Mac) a banner says how many to-dos were found and "Approve all" saves the notes with every to-do still ticked. "Project facts" from the design are not separate: they are the decisions and open questions the notes already hold | Same save path as before; unticking happens on the Notes tab first |
| 2026-12-19 | Projects get a background text (about 3,000 characters) that is sent to the user's Mac and put in front of Claude when it writes notes for a meeting in that project; a project picker appears when a recording ends | The user asked for it; the text is the user's own, goes only to their Mac and only with "Send recordings to my Mac" on, and is marked in the prompt as not said in the meeting so it never becomes a decision or to-do |
| 2026-12-19 | The Mac worker moves from Tara to Oriserve Whisper-Hindi2Hinglish-Apex (Apache-2.0, 1.5 GB). On the three 18 Dec calls Apex had 22 and 9 chunks the model wrote as "nan" (its own marker for no speech, not an fp16 overflow: the same in fp32) and chunks stuck on one phrase (up to 209 repeats), because greedy decoding was unconstrained. Fix: `repetition_penalty` 1.05 with `no_repeat_ngram_size` 5, a stronger retry for stuck chunks, and a Hindi retry for "nan" chunks, dropping them if still "nan". Result: 0 nan lines, 0 stuck chunks, 14 s / 90 s / 112 s, 3.5 GB peak (Tara: 51 / 282 / 373 s, 2.8 GB, stuck chunks 5 / 4 / 18). Two chunks may have lost speech (57 min call at 48:32, 80 min call at 26:08). Output is Latin-script Hinglish, no Devanagari. Switch back: set `"speech_model": "tara"` in `~/.lekha-server/config.json`. Tara's files stay. |
