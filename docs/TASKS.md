# TASKS — Lekha for Android

Plan: `ANDROID_PLAN.md`. Windows tasks are paused in `TASKS_WINDOWS.md`.
Items marked 📱 can only be verified on the OnePlus 11.

## A0: Audio check
- [ ] 📱 Record, with the Lekha app, 3 to 5 non-confidential test clips from laptop speakers plus your voice, with `.txt` references
- [ ] Score them with `lekha-cli eval`; record the result in `hardware-results.md`
- [x] Decide the stack (plan §8): all Kotlin

## A1: Record and transcribe
- [ ] Android project, `.gitignore` entries (`local.properties`, `*.apk`, keystores), CI build
  - Project builds and passes tests and lint on the Mac. `android.yml` not yet run.
- [ ] 📱 Foreground recording service, audio written as it arrives
  - Short recording with clear playback on the OnePlus 11. Screen-off, long, call and kill tests pending.
- [ ] Model import from file with SHA-256 check
  - For now `tools/push_model.sh` copies it into the debug build over USB.
- [x] Compare Nemotron 3.5 and Whisper turbo on phone audio: Whisper turbo chosen
- [x] 📱 sherpa-onnx transcription with Whisper turbo
  - RTF 0.59 and 2.4 GB peak with the screen on (5 minutes of audio). Quality "okay" (developer). Long recordings and heat untested.
- [ ] 📱 60 minutes with the screen off: complete transcript; speed, memory, battery, heat
- [ ] 📱 Incoming phone call and OxygenOS battery management

## A2: Notes and to-dos
- [x] `LEKHA-NOTES v1` parser with loose fallback and tests
- [ ] 📱 Review screen
- [ ] 📱 Copy-for-assistant and paste-back
- [ ] 📱 Settings: Gemini API key (Keystore) and model name, with the data terms shown
- [ ] 📱 Gemini request (Interactions API, `store: false`); not yet tried with a real key
- [ ] 📱 To-do list with tick and undo
  - The five items above are built and the app launches on the phone; the flows have not been used yet.
- [ ] Reminders

## B1: Styles and providers
- [ ] 📱 Editable note styles, with built-in presets including "What was discussed" (no tasks)
- [ ] 📱 Claude API and OpenAI-compatible providers, a main service, a confirmation naming the host
- [ ] 📱 "Send to Claude" / "Send to Gemini" buttons (installed apps) and the share sheet; the copied reply is picked up on return
  - Built; the three providers and the share sheet have not been tried with real keys or apps.

## B2: Today and reminders
- [ ] 📱 Today tab: up to three picks, "needs a decision" list (do today, tomorrow, let go with undo), waiting-on-others with a copyable nudge
- [ ] 📱 Reminders: morning plan and evening check (times in Settings), per-task reminders, Done / In 1 hour / Tomorrow on the notification, restored after a restart
- [ ] 📱 Focus for 25 minutes (a reminder when it ends)
- [ ] 📱 Mark this moment while recording (button and notification action); marks shown in the transcript and passed to the assistant
- [ ] 📱 Launcher shortcuts (Record, Add a task) and sharing text from any app to make a task
  - All built and passing tests for the logic; nothing here has run on the phone yet.
- [ ] 📱 Home-screen widget (record, next task, Today) and a quick-settings Record tile
- [ ] 📱 "Break it down": AI first steps for a task (needs a key; asks first)
  - Built; the widget, tile and break-down have not run on the phone.

## B3: Diary, search and the assistant
- [ ] 📱 Diary tab: month calendar, day page, journal entry, search across meetings, notes and tasks
- [ ] 📱 Weekly review (done, still open, carried over)
- [ ] 📱 Ask my meetings: sends only the best-matching excerpts, after a confirmation naming the host
- [ ] 📱 Read notes aloud (phone's own voice); last-meeting "Still open from…" card; brain-dump style
- [ ] 📱 Speech-model import from a folder, checked against SHA-256
- [ ] 📱 Backup and restore (database and transcripts only; never keys or audio)

## B4: Notes on the phone
- [ ] Mac: llama.cpp + Qwen3 4B Q4_K_M reads a sample transcript and keeps the notes format (done; see `hardware-results.md`)
- [ ] 📱 On-phone writer: import the GGUF (checked against SHA-256), write notes in parts, progress, cancel
  - Built and compiled for arm64; speed, memory and quality on the OnePlus 11 are unmeasured.

## B5: Mac server (audio to the developer's own Mac over Tailscale)
- [x] Mac: FastAPI + SQLite queue + worker; the speech model lives in a short-lived process; notes by `claude -p` with no tools; tested on the 54 s recording over loopback (`server/`)
- [x] Mac: Tailscale installed, server on `0.0.0.0` with an allow-list, the two launchd agents loaded (start at login); `claude -p` works from launchd without `claude setup-token`
- [ ] 📱 Settings: address, token (Keystore), switch with a confirmation naming the host; upload after each recording with retries; status on the notes screen; fetch every 15 minutes and on opening; review the notes like pasted ones
  - Built and compiled; not installed on the phone yet. Steps are in `hardware-results.md`.
- [ ] Compare Tara, Whisper large-v3-turbo and IndicConformer on the developer's own recordings and pick one (the server's `Transcriber` makes a change one line)

## Interface
- [ ] 📱 "Recorder first" layout: record button and recent meetings, full-screen meeting page, bottom navigation, meeting names
  - Reviewed from screenshots on the phone. Fixed: Notes tab order and button weights, transcript spacing, to-do entry and dates.
  - Notes and transcript tabs not yet seen after the fix.

## B6: Look and recording controls (16 Dec 2026)
- [x] Dark theme, floating tab bar, Home record card with tiles (compiled; not seen on the phone)
- [x] Project background (edit on the project card, sent to the Mac for notes) and a project picker when a recording ends (compiled; not yet seen on the phone)
- [x] Recording modes Online call / Room / Just me, remembered, changeable while recording (core logic tested; microphone behaviour not yet heard on the phone)
- [x] Mac: loudness and silence clean-up before the speech model, original kept (`server/lekha_server/audio.py`, tested)
- [x] Quiet recording setting
- [x] Double-press volume down through an accessibility service (core tested; start from the background needs the phone test)
- [ ] 📱 Test all of the above on the phone (steps in `hardware-results.md`)
- [x] Bundle Space Grotesk and DM Sans (variable fonts from Google Fonts, SIL OFL; downloaded with the developer's yes on 18 Dec; not seen on the phone)
- [x] Pause while recording; review card with Approve all; Projects (filing, numbers, prep) and Learn (this week from your notes) tabs (compiled; not seen on the phone)
- [ ] Learn coaching (talk share, filler words, phrase to try, Coach tab): needs speaker labels in the transcript

## A3: Diary and search
- [ ] Storage from `schema.sql`, full-text search, Markdown export
- [ ] Calendar, day page, meeting page, journal

## A4: Hinglish and polish
- [ ] 📱 Devanagari to Roman letters, word fixes (built; unproven on real transcripts)
- [ ] Consent reminder, third-party notices
