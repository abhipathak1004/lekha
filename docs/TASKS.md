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
- [ ] 📱 "Send to an app…" (Android share sheet) for the Gemini and Claude apps
  - Built; the three providers and the share sheet have not been tried with real keys or apps.
- [ ] Then B3 (diary, ask my meetings); B4 local model spike. See `ASSISTANT_PLAN.md`.

## B2: Today and reminders
- [ ] 📱 Today tab: up to three picks, "needs a decision" list (do today, tomorrow, let go with undo), waiting-on-others with a copyable nudge
- [ ] 📱 Reminders: morning plan and evening check (times in Settings), per-task reminders, Done / In 1 hour / Tomorrow on the notification, restored after a restart
- [ ] 📱 Focus for 25 minutes (a reminder when it ends)
- [ ] 📱 Mark this moment while recording (button and notification action); marks shown in the transcript and passed to the assistant
- [ ] 📱 Launcher shortcuts (Record, Add a task) and sharing text from any app to make a task
  - All built and passing tests for the logic; nothing here has run on the phone yet.
- [ ] Not built: home-screen widget and quick-settings tile for recording; AI-suggested first step for a task

## Interface
- [ ] 📱 "Recorder first" layout: record button and recent meetings, full-screen meeting page, bottom navigation, meeting names
  - Reviewed from screenshots on the phone. Fixed: Notes tab order and button weights, transcript spacing, to-do entry and dates.
  - Notes and transcript tabs not yet seen after the fix.

## A3: Diary and search
- [ ] Storage from `schema.sql`, full-text search, Markdown export
- [ ] Calendar, day page, meeting page, journal

## A4: Hinglish and polish
- [ ] Devanagari to Roman, dictionary, custom vocabulary
- [ ] Backups, consent reminder, third-party notices
