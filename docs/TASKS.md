# TASKS — Lekha for Android

Plan: `ANDROID_PLAN.md`. Windows tasks are paused in `TASKS_WINDOWS.md`.
Items marked 📱 can only be verified on the OnePlus 11.

## A0: Audio check
- [ ] 📱 Record 3 to 5 non-confidential test clips from laptop speakers plus your voice, with `.txt` references
- [ ] Score them with `lekha-cli eval`; record the result in `hardware-results.md`
- [x] Decide the stack (plan §8): all Kotlin

## A1: Record and transcribe
- [ ] Android project, `.gitignore` entries (`local.properties`, `*.apk`, keystores), CI build
- [ ] Foreground recording service, audio written as it arrives
- [ ] Model import from file with SHA-256 check
- [ ] sherpa-onnx transcription (Nemotron 3.5; compare Whisper turbo)
- [ ] 📱 60 minutes with the screen off: complete transcript; speed, memory, battery, heat
- [ ] 📱 Incoming phone call and OxygenOS battery management

## A2: Notes and to-dos
- [ ] `LEKHA-NOTES v1` parser with loose fallback and tests
- [ ] Review dialog
- [ ] Copy-for-assistant and paste-back
- [ ] Settings: Gemini API key (Keystore) and model name, with the data terms shown
- [ ] Gemini request (check the current API format first)
- [ ] To-do lists, tick and undo, reminders

## A3: Diary and search
- [ ] Storage from `schema.sql`, full-text search, Markdown export
- [ ] Calendar, day page, meeting page, journal

## A4: Hinglish and polish
- [ ] Devanagari to Roman, dictionary, custom vocabulary
- [ ] Backups, consent reminder, third-party notices
