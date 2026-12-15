# CLAUDE.md — Lekha

**Read `HANDOFF.md` first, then `docs/ANDROID_PLAN.md`, then `docs/TASKS.md`.** Plan changes are allowed, but record them in `HANDOFF.md` under "Decision log".

## What Lekha is
An Android app (for a OnePlus 11, 16 GB) that records meetings played through laptop speakers, together with the user's voice, transcribes them **on the phone** in English, Hindi and Hinglish, keeps a **diary** and a **to-do list**, and gets notes either from the Gemini API or by copy and paste.

The earlier Windows app (`crates/`, `app/`, `spikes/`) is **paused**, not deleted. Don't extend it without being asked. Don't ask the developer to run anything from this repo on the work laptop.

## Hard constraints (never violate)
1. **Audio stays on the phone, with one exception the developer chose on 15 Dec 2026:** if he turns on "Send recordings to my Mac" in Settings, audio may go to his own Mac over his private Tailscale network, and nowhere else. The setting is off by default, names the host when turned on, and the server listens only on the Tailscale address with a token. On-phone transcription stays as the fallback.
2. **Transcript text leaves the phone only when the user asks, and only to** a service they set up with their own key (Gemini, Claude, or an OpenAI-compatible HTTPS address they enter), or to an app they pick (the Claude or Gemini buttons, or Android's share sheet). If the Mac option is on, the Mac server may send the transcript to Claude through the developer's own Claude login on that Mac. Each API send is confirmed on screen and names the host. No telemetry, analytics, crash reporting, model downloads or update checks.
3. **API keys** are stored with the Android Keystore, never logged, never committed.
4. **Never log transcript text.** Logs hold metadata only.
5. **Public repo hygiene:** no recordings, transcripts, company names, internal URLs or keys in git. Keep the pre-commit hook.
6. Files in git stay under 100 MiB. Models are never committed.
7. Recording is always visible (notification), and the app reminds the user about participants' consent.

## Dev environment
- The developer works on a **Mac** and tests on the **OnePlus 11**.
- Don't claim anything works on the phone until it has run there. Write test steps into `docs/hardware-results.md`.
- **Kotlin and Jetpack Compose** throughout. The Android project lives in `android/`.

## Working style
- Work phase by phase from `docs/TASKS.md`. Tick boxes as you finish. Commit in small steps.
- Format, lint and test before each commit: in `android/`, `./gradlew spotlessApply` then `./gradlew spotlessCheck :core:test :app:lintDebug :app:assembleDebug` (with `JAVA_HOME=/opt/homebrew/opt/openjdk@21`; run `python3 tools/fetch_android_libs.py` once first).
- Prefer boring, well-tested libraries. Pin versions.
- Verify unverified claims in the plan before building on them.
- Ask the developer when a decision changes scope, licensing or privacy. Otherwise pick the sensible default and note it in the decision log.

## Commit attribution
End commit messages with the attribution lines your harness provides.

## Definition of done (v1)
With the phone beside the laptop: record a meeting, get a transcript on the phone, get notes through Gemini or copy and paste, review them, and tick off the resulting to-dos in the diary.
