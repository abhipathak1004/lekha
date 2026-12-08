# Lekha for Android — plan (v1)

*8 Dec 2026. Replaces the Windows plan, which is paused (`IMPLEMENTATION_PLAN.md`,
`TASKS_WINDOWS.md`). Its diary, to-do and notes-format design still applies.*

## 1. What changed and why
Running the Windows spikes raised a security concern on the work laptop, so
nothing new runs there. Meetings stay on the laptop; a phone listens to them.

## 2. How it is used
- Phone: **OnePlus 11, 16 GB RAM**, placed near the laptop.
- The laptop plays the meeting **through its speakers**. With a headset, the
  phone hears only you.
- One microphone channel: **no Me / Others labels** in v1.
- A call on the phone itself is out of scope: Android is expected to silence or
  block other apps' recording during calls (not verified).

## 3. Scope
| In v1 | Later or out |
|---|---|
| Record with the screen off | Capturing call audio inside the phone |
| On-device transcription: English, Hindi, Hinglish | Speaker separation |
| Diary of meetings, search | Live transcript view |
| To-do list from notes | Sync between devices |
| Notes by Gemini API **or** by copy and paste | On-device LLM |

## 4. Notes and to-dos
Both routes produce the same `LEKHA-NOTES v1` text (`copilot-format.md`), parsed
by one parser, and both end in the **Review dialog** before anything is saved.

- **Copy and paste (default).** Copy the prompt and transcript, use any assistant,
  paste the reply back.
- **Gemini API.** Settings holds an **API key** and a **model name** (free text).
  Off until a key is entered. Each meeting is sent only when you tap
  "Generate notes".

The prompt drops the "Me / Others" line and asks for owners only when a name is
actually said.

Rules for the key and the network call:
- The key is stored encrypted with the Android Keystore, excluded from backups,
  never logged and never in git.
- The only network traffic is this request, over HTTPS, to
  `generativelanguage.googleapis.com`. Audio is never sent.
- Settings states the data terms next to the key field: on **unpaid** quota,
  Google may use submitted text to improve its products and people may review it;
  on a **billing-enabled** project it does not use it for that
  ([terms](https://ai.google.dev/gemini-api/terms), read 8 Dec 2026).
- Request format: the **Interactions API** (Google now calls `generateContent`
  legacy), with `store: false` because it otherwise keeps requests and replies.
  Checked in the docs on 8 Dec 2026; not yet tried with a real key.
- Every send is confirmed on screen. Redirects are not followed.

## 5. Speech
- Runtime: **sherpa-onnx** (Apache-2.0), with a prebuilt Android AAR (2.0.3).
  OpenVINO is for Intel hardware and is not used.
- Model: **Whisper large-v3-turbo INT8** (`sherpa-onnx-whisper-turbo`, 564 MB
  download, about 1 GB unpacked). It read clearly better than Nemotron on the
  first phone recording (`hardware-results.md`); Nemotron wrote English in
  Devanagari in automatic mode.
- Transcribed **after** recording, in pieces of up to 28 s cut at pauses, with
  silent pieces skipped and runaway repeats collapsed.
- Language is detected automatically. No forced-Hindi setting: it made the model
  loop.
- Open: mainly-Hindi and Hinglish quality, and whether Whisper drops Hindi
  phrases inside English speech.
- Models are **imported from a file**, never downloaded by the app.
- Start on the phone's CPU. The release list also has Qualcomm (QNN) builds; look
  at them only if the CPU is too slow or drains the battery.
- **Unverified:** speed, memory, heat and accuracy on the OnePlus 11. On a Mac
  CPU under OpenVINO the model peaked near 4 GB; ONNX Runtime will differ.

## 6. Recording
- Foreground service of type `microphone`, started while the app is on screen,
  with a permanent notification.
- Audio source `VOICE_RECOGNITION`. Avoid
  `VOICE_COMMUNICATION`: its echo cancellation could remove the laptop's sound.
- Audio is written to private storage as it arrives, so a crash loses little. It
  is transcribed during or after the meeting, then **deleted** unless you choose
  to keep it.
- To test: whether OxygenOS battery management stops a long recording, and what
  happens when a phone call arrives.

## 7. Storage
SQLite from `schema.sql` (drop `device` and `channel` assumptions where they no
longer fit), kept in app-private storage, with Markdown export.

## 8. Stack
**Kotlin throughout, with Jetpack Compose** (decided 8 Dec 2026). Recording,
storage, the notes parser and the Gemini request are Kotlin; speech runs in
sherpa-onnx. The Rust crates belong to the paused Windows app and are not used.

## 9. Phases
| Phase | Done when |
|---|---|
| **A0. Audio check** | Phone recordings of laptop-speaker meetings are good enough to transcribe |
| A1. Record and transcribe | A 60-minute recording with the screen off gives a complete transcript; speed, memory and battery measured |
| A2. Notes and to-dos | Both routes produce reviewed to-dos you can tick |
| A3. Diary and search | A week of real use |
| A4. Hinglish and polish | Roman output, custom vocabulary, backups |

### A0 uses the app's recorder
The first build of the app records 16 kHz WAV through the same path later
transcription will use. Steps are in `hardware-results.md`. The clips are scored
on the Mac with the existing `lekha-cli eval` and the OpenVINO copy of Nemotron,
so this judges the **audio**, not sherpa-onnx.

## 10. Tools
JDK 21, the Android command-line SDK and Gradle (wrapper committed). Android
Studio is not required. Versions are pinned in `android/gradle/libs.versions.toml`.
