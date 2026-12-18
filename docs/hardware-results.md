# Hardware results

**ThinkPad (Core Ultra 7 165U): no results.** Running the spikes raised a security
concern there, and the Windows work is paused (see `ANDROID_PLAN.md`). Nothing
about the NPU, the iGPU or WASAPI capture is verified. **Do not follow the
ThinkPad steps below without clearing it with IT.**

**OnePlus 11 (CPH2447, Android 16), 8 Dec 2026:**
- The debug build installs and launches.
- A first short test: laptop-speaker audio and the developer's voice were both
  clear on playback (developer's report).
- Not yet reported: screen-off recording, long recording, incoming call, process
  killed during recording.

First transcription of phone audio (one 54 s clip, Nemotron 3.5 INT8 on the Mac
under OpenVINO, no reference text, so no error rate):
- Levels were healthy: peak -1.4 dBFS, no clipping.
- **Auto language mode wrote the English speech in Devanagari.**
- With English forced, most of the English was readable; names and some phrases
  were wrong, and the Hindi parts came out garbled.

Same clip, Whisper large-v3-turbo INT8 on the Mac (OpenVINO, CPU):
- Auto and English gave the same text, clearly better than Nemotron: names,
  short phrases and punctuation. Based on reading it, not a measured error rate.
- It may drop or smooth over the Hindi phrases that Nemotron picked up.
- **Forced Hindi failed completely**, repeating one word until the end.
- RTF 0.10, peak memory about 5 GB (includes loading twice). Says nothing about
  speed or memory on the phone.
- Not yet tested: a mainly Hindi or Hinglish clip, or sherpa-onnx on the phone.

## Qwen3 4B on the development Mac (11 Dec 2026)
The same C++ engine the phone uses (`tools/llm/`), CPU only, 8 threads, Qwen3-4B-Q4_K_M.
A 380-token Hinglish test transcript gave notes in the exact `LEKHA-NOTES v1` format in
4 seconds, with correct owners and dates, but it missed one task ("share the test plan")
and the budget item. Per-part summaries were accurate but terse. Expect a 4B model to be
less thorough than Gemini or Claude. The phone is slower than this Mac; not measured yet.

## First on-phone run of Lekha's later features (11 Dec 2026)
Debug build installed over USB; models copied with `adb` and checked by SHA-256
(the in-app import screens are still untested). Driven through UI dumps, not by hand.

| Check | Result |
|---|---|
| Install over the earlier build | Worked; the Whisper model and recordings survived |
| Notes on the phone, 5-minute meeting (2.3 KB transcript, one part) | Worked. About 3 minutes from tap to draft (includes loading 2.5 GB). Format exact, three tasks, one with a wrong-looking owner "Abhishek" on a noisy transcript |
| Notes on the phone, 55-minute meeting (43 KB, 5 parts + final) | Worked. About 17 minutes, roughly 4 per part. Draft had 5 tasks, two near-duplicates; "Decisions" empty; summary generic. Much less thorough than the saved Gemini notes |
| Memory | Peak resident 5.4 GB; about 3.5 GB while running. Phone was short of RAM (swap 7 GB in use, other apps open) |
| CPU | Four threads at 100 %; ran fine with Lekha in the background (foreground service held) |
| Search for "Walmart" | Found passages in the 55-minute meeting with the word marked |
| Today: pick a task | Moves under "Picked for today" |
| Diary, To-do, Today tabs open | No crash in the crash log |

Not yet tested: widget, tile, reminders, recording with marks, in-app model import,
backup, Roman letters, read aloud, break-it-down, Ask my meetings, Claude/OpenAI calls.

### Speed investigation (11 Dec 2026)
Measured with the same engine built as a command-line tool (`tools/llm/`) and run on the phone.

| Test | Result |
|---|---|
| Prefill, 863 tokens, Q4_K_M, 4 threads | 30 s (about 28 tokens/s) |
| Same with 5 threads | 37 s: slower, a slow core joins in |
| Same pinned to the fast cores (`taskset`) | 30 to 33 s: no gain |
| One fast core only | 88 s: four threads give about 3x, so the CPU is the limit |
| Generation | about 7 tokens/s |
| One full part (3,300 tokens), reply capped at 450 | about 200 s, almost all of it reading |
| Same prompt, Q4_0 copy of the model | 20 s instead of 30 s (1.5x faster reading), 44 s against 58 s with 200 tokens written |

So a one-hour meeting costs roughly 13 minutes with the capped part replies (was 17); there
is no cheap gain left in threads or part size. Q4_0 (about 2.4 GB, needs a new download) or
a smaller model (Qwen3 1.7B) would cut it further at some cost in quality; not adopted yet.

## Whisper turbo on the OnePlus 11 (8 Dec 2026)
sherpa-onnx 2.0.3, INT8, CPU, 4 threads, debug build, one run:

| Audio | Model load | Transcription | Real-time factor | Peak memory |
|---|---|---|---|---|
| 305.6 s | 2.9 s | 368.3 s | **1.21** (slower than real time) | 2.4 GB |

At this rate an hour-long meeting takes about 73 minutes. No crash. Not recorded:
whether the screen was on, phone temperature, battery use. Text quality not yet
reported.

### Screen off slows transcription drastically
Debug benchmark, two pieces of 23 s average, Whisper turbo, CPU:

| Threads | Screen | Seconds per piece | Note |
|---|---|---|---|
| 4 | off, only just | 13.3, 13.9 | RTF 0.60 |
| 5 | off, then on | 373.0, 13.1 | |
| 3 | off, then on | 648.9, 46.7 | |

After the screen had been off for a while the app was in Android's `restricted`
CPU set. The 1.21 real-time factor above was probably affected too. The app now
keeps the screen on while it transcribes. Thread counts have **not** been compared
fairly yet. To check: whether letting Lekha run in the background in the phone's
battery settings avoids the slowdown.

### With the screen kept on
The same 305.6 s recording, 4 threads: **179.5 s, real-time factor 0.59**, 2.4 GB
peak, load 2.9 s, no crash. About 35 minutes for an hour-long meeting if it does
not slow with heat (battery was 37.7 °C afterwards). The text was the same length
as in the first run.

## Screenshot review (8 Dec 2026)
- Home, meeting tabs, To-do and Settings render correctly in dark theme.
- A Gemini request reached Google and came back as "high demand" for the chosen
  model, so the key and request were accepted as far as the service.
- A sentence saying there were no action items had been saved as a task; fixed in
  the parser (tasks already saved are not changed).
- In one recording some pieces came out in English after Hindi ones. The developer
  confirmed the audio itself switched to English, so Whisper was not translating.
  Still untested: a single piece that mixes both languages.
- Light theme and large font size not checked.

## Test steps for the OnePlus 11
### Layout
| Step | Expected | Result |
|---|---|---|
| Open the app | Large record button, recent meetings below, bottom bar | |
| Tap a meeting | Full-screen Transcript, Notes and Tasks tabs; Back returns | |
| Menu: Rename | New name shows in the list and survives reopening | |
| Check light and dark theme, and large system font | Nothing clipped or unreadable | |

Notes are now reached from a meeting's **Notes** tab.

### Today and reminders
| Step | Expected | Result |
|---|---|---|
| Today tab with some tasks | Up to three picks; the rest hidden; suggestions below | |
| Pick a fourth | Message that three is enough | |
| An old overdue task | Appears under "needs a decision", not in red; Do today / Tomorrow / Let go; Undo works | |
| Task menu: Focus for 25 minutes | A notification when the time is up (set the system clock forward or wait) | |
| Notification buttons: Done, In 1 hour, Tomorrow | Each does what it says and clears the notification | |
| Settings: set the morning time two minutes ahead | A "Plan your day" notification arrives, only if there are tasks | |
| Restart the phone | Reminders still arrive | |
| While recording: tap Mark this moment, and use the notification action | Count goes up; vibrates; marks listed on the transcript with a "Marked" label | |
| Get notes after marking | The reply pays extra attention near the marks | |
| Long-press the app icon | Record and Add a task shortcuts | |
| Share text from another app to Lekha | A dialog offers it as a task; nothing is added until you confirm | |

### Widget and tile
| Step | Expected | Result |
|---|---|---|
| Long-press the home screen, Widgets, Lekha | Widget with a record button, next task and Today link; follows light/dark | |
| Tap record on the widget | Opens Lekha ready to record; recording needs the screen, so it never starts blind | |
| Quick settings, edit, add the Lekha tile; tap it | Same as above | |
| Settings: Add widget / Add tile buttons | The system asks to confirm; both appear | |
| Add or tick a task | Widget updates within a few seconds | |

### Speech-model import
| Step | Expected | Result |
|---|---|---|
| Settings, Speech model, choose a folder with the three Whisper files (or its parent) | Progress, then "installed" | |
| Choose a folder with a file missing, or an altered file | A clear message naming the file; nothing half-installed | |
| Record and transcribe after importing | Works without the USB copy script | |

### Diary, search and ask
| Step | Expected | Result |
|---|---|---|
| Diary tab | Month grid with dots on days that have meetings or entries; today marked | |
| Tap a day, write a journal line, leave and come back | Saved | |
| Search a word from a transcript and from a task | Both found, with the matching line; works for Hindi words | |
| Weekly review | Lists done, still open and carried-over tasks | |
| Ask my meetings (needs a key) | Confirmation names the host and says how many excerpts; answer cites meetings | |
| Meeting menu: Read aloud on saved notes | The phone speaks; Stop works | |
| Today pick menu: Break it down | Confirmation, then up to five steps; chosen steps become tasks | |
| After a meeting with open tasks, open Record | "Still open from <meeting>" card | |

### Hinglish and backup
| Step | Expected | Result |
|---|---|---|
| Transcript tab with Hindi text: Roman letters switch | Readable Roman spelling; switch off restores Devanagari | |
| Settings, Word fixes: `old = new` lines | Applied in transcript and in prompts | |
| Settings, Backup: save, then restore on the same phone | Meetings, notes, tasks, journal return; a confirmation comes first | |
| Open the saved zip on a computer | Only the database and transcripts; no keys, no audio | |

### Notes on the phone
| Step | Expected | Result |
|---|---|---|
| Settings, On-phone writer: choose Qwen3-4B-Q4_K_M.gguf | Progress, then "installed"; a different file is refused | |
| Meeting, Notes: "Write notes on this phone" (5-minute meeting) | Loading, then progress; screen stays on; no confirmation because nothing leaves the phone | |
| Same for a 30-60 minute meeting | Several parts, then notes in the usual format, ready to review | |
| Note the time and whether the phone gets hot or Lekha is killed | Record below | |
| Cancel in the middle | Stops quickly; no error shown | |
| Notes quality: owners, dates, decisions | Compare with Gemini on the same meeting | |

### Claude and Gemini apps (no keys)
| Step | Expected | Result |
|---|---|---|
| Today, task menu, Break it down | "Send to Claude" and "Send to Gemini" buttons | Seen 11 Dec |
| Tap Send to Claude | Claude opens a new chat with the prompt typed in, not sent | Worked 11 Dec |
| Tap Send to Gemini | Gemini opens with the prompt typed in, not sent | Worked 11 Dec |
| Copy some text in the app, return to Lekha | The text appears as the reply (steps or notes) with no paste tap | Worked 11 Dec with sample text typed in Gemini; not yet with a real reply |
| Meeting, Notes: send a real transcript to Claude, send it, copy the reply, return | Draft to review appears by itself | |
| Same with Gemini | Same | |
| Diary, Ask your meetings, with no key saved | Excerpts are found, then the app buttons appear; copied reply shows as the answer | |
| Uninstall or disable one app | Its button disappears | |

### Styles and providers
| Step | Expected | Result |
|---|---|---|
| Settings: open "Notes styles", edit one, save, then Reset | Edit kept; Reset restores the original | |
| Settings: New style, write instructions, save | Appears in the style list on a meeting's Notes tab | |
| Notes tab, style "What was discussed", paste a reply | Saved straight away, shown as sections, no review step, no tasks | |
| Settings: add a Claude key and model, then "Create notes with Claude" | Confirmation names api.anthropic.com; notes appear | |
| Settings: add an OpenAI-compatible address, key and model | Confirmation names your host; an `http://` address is refused | |
| With two services ready, set the main one | The main one gets the filled button | |
| "Send to an app…" then pick the Gemini or Claude app | The prompt arrives in a new chat; copy its reply, "Paste the reply" | |

### Notes and to-dos
| Step | Expected | Result |
|---|---|---|
| Settings: enter your name and nicknames | Kept after closing the app | |
| A transcribed recording: **Notes → Copy for an assistant**, paste into one, copy the reply, **Paste the reply** | Review screen with editable items | |
| **Save** | To-do tab lists them, grouped by date; yours marked by name | |
| Tick one, then untick it | Moves to Done and back; survives closing the app | |
| Paste the same reply again and save | No duplicates | |
| Settings: save an API key and model name, then **Create notes with …** | Confirmation first, then the review screen | |
| Enter a wrong key | A clear message, no crash | |

### Speech model (development builds)
Download and unpack `sherpa-onnx-whisper-turbo.tar.bz2` from the sherpa-onnx
`asr-models` release, then with the phone connected:

```bash
ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb tools/push_model.sh path/to/sherpa-onnx-whisper-turbo
```

Tap **Transcribe** on a recording. The figures under the transcript are audio,
load and transcription seconds, real-time factor and peak memory.
### Install
1. On the phone: **Settings → About device → Version**, tap **Build number** seven
   times; then in **Developer options** turn on **USB debugging**.
2. Connect it to the Mac, accept the prompt, and from the repository folder run:

   ```bash
   cd android && JAVA_HOME=/opt/homebrew/opt/openjdk@21 ./gradlew :app:installDebug
   ```

### Check the recorder
| Step | Expected | Result |
|---|---|---|
| Tap **Start recording** the first time | Consent reminder, then microphone and notification prompts | |
| Speak, then play audio on the laptop speakers | Level bar moves for both | |
| Lock the screen for 10 minutes, then stop | Length is about 10 minutes; notification showed throughout | |
| Receive a phone call while recording | Warning about silence; recording continues afterwards | |
| Swipe the app away while recording | Note whether recording continues | |
| Force-stop during a recording, reopen | The file is listed and plays | |
| Record 60 minutes, screen off | Complete; note battery used | |

### A0: audio check
1. Keep the phone where you normally would, laptop on speakers.
2. Record 3 to 5 clips of 30 to 60 s: a **non-confidential** video or test call
   with you speaking too, covering English, Hindi and Hinglish.
3. For each, **Save a copy**, move it to `eval/private/` on the Mac, and write what
   was said into a `.txt` file with the same name. Git ignores that folder.

## What has run: development Mac, CPU only (8 Dec 2026)
Apple M4 Pro, OpenVINO GenAI 2026.5.0. Audio was synthetic speech (macOS `say`),
so the text quality says little about real meetings, and the speeds say nothing
about the ThinkPad.

| Check | Result |
|---|---|
| Nemotron 3.5 INT8, 14 s English clip | Words all correct, one full stop missed; RTF 0.04; slowest 1.12 s chunk took 0.05 s |
| Nemotron 3.5 INT8, 4 s Hindi clip | Devanagari correct except the first two words (see below) |
| Whisper tiny INT8, English | One word wrong; RTF 0.01; 5 timestamped chunks |
| `lekha-cli eval`, both clips | Nemotron WER 7.4 % / CER 2.0 %; Whisper tiny WER 24.1 % / CER 23.8 % |
| Rust log-mel vs the preprocessor graph | Mean difference about 0.03 to 0.04 (log units), largest 1.66. Probably reduced precision in the graph; compare with the x86 figure |
| Nemotron peak memory | **3.7 to 4.0 GB**, against the plan's estimate of 1 to 1.5 GB (NPU may differ) |

Observations to follow up:
- The Hindi clip begins with speech at the first sample. The opening words came
  out wrong until 300 ms of silence was put in front.
- The memory figure is the one to watch: a Whisper refine pass must not be loaded
  at the same time as Nemotron without measuring.

## What has run: Windows CI runner, CPU only (8 Dec 2026)
The `spikes` workflow passed at commit b2aceee. With the packaged DLLs,
`spike-devices` ran, and `spike-whisper` (small INT8) and `spike-nemotron` (INT8)
transcribed a short synthetic clip on the CPU without errors. Speeds, text and
memory figures from that run have not been reviewed. Turbo, the NPU model and
Nemotron FP16 were packaged but not run.

## Test steps for the ThinkPad

### Before you start
1. Update the Intel NPU and graphics drivers if your company allows it, and note
   both versions (Device Manager). OpenVINO 2026.5 may need a recent NPU driver.
2. Push the repository to GitHub. Under **Actions**, check that `ci` passes, then
   run the **spikes** workflow.
3. Download the artifacts `lekha-spikes` and `lekha-spike-models` (you need to be
   signed in to GitHub; each download is a zip containing zips). Artifacts are
   served from a different host than github.com. If the work laptop blocks it,
   download on the Mac and move the files through Google Drive.

### Run
Follow `README.txt` inside `lekha-spikes.zip`.

### Record here
| Spike | Pass criteria | Result |
|---|---|---|
| 0.1 devices | CPU, GPU, NPU listed with versions | |
| 0.2 Whisper, GPU, turbo INT8 | RTF < 0.5, text correct | |
| 0.2 Whisper, NPU, turbo INT4 | Compiles; RTF; with and without `STATIC_PIPELINE` | |
| 0.2 Whisper, CPU, small INT8 | Baseline | |
| 0.3 Nemotron, NPU (INT8 / FP16) | Compiles; RTF < 0.5; text not empty | |
| 0.3 Nemotron, NPU encoder + CPU decoder | Faster or slower than all-NPU? | |
| 0.3 Nemotron, GPU | RTF, text | |
| 0.4 loopback | Both files clear; 0 discontinuities; headset replug survived | |
| 0.5 eval | WER/CER table on ~10 private clips | |
| 0.6 portable run | Not blocked by antivirus or SmartScreen | |

For each row also note load time (first and cached) and peak memory from the
printed table. If a model fails to compile, the JSON holds the full error.

## Decision gate (from `phase0-spikes.md`)
- An engine that fails on the NPU defaults to the GPU; its NPU work moves to Phase 6.
- If neither NPU nor GPU is faster than real time, use Whisper small on the GPU
  live and a larger refine pass afterwards.


## Mac server (15–16 Dec 2026)

### Measured on the Mac (24 GB MacBook Pro, loopback only, 54 s recording `eval/private/2026-12-08_200406.wav`)
| Run | Load | 54 s of audio | Peak memory | Notes |
|---|---|---|---|---|
| Tara, PyTorch, Metal (MPS), fp16 | 2.4–3.2 s | 4.0–4.6 s (real-time factor 0.08) | 6.6 GB resident (4.7 GB footprint) | Hinglish: English in Roman, Hindi in Devanagari |
| Tara, Rust (candle 0.9.2), Metal, fp16 | 0.4–1.2 s | 11.2 s and 8.4 s for the two 28 s parts (about 3.4x slower) | 5.8 GB resident (7.7 GB footprint) | Same words as the PyTorch run on this clip. Needed a two-line dtype patch to candle-transformers, kept in `~/Developer/lekha-asr-test/candle-tara/`. Not adopted. |
| Server worker, full pass (transcribe, free, notes by `claude -p`) | | 12 s in all | The child process held 6.6 GB and exited; the worker itself stays at 0.02 GB | Memory returns to the Mac the moment the batch ends |

Finding: Rust did not reduce memory (candle's weights are f16 either way) and was slower, so the saving comes from loading only while there is work and exiting the process afterwards. whisper.cpp/GGML conversion of Tara was not tried. Tara's accuracy was judged by reading one clip, with no reference transcript, so no error rate yet.

### To try on the phone (not done; nothing is installed)
1. On the Mac, with the developer's yes: install Tailscale on Mac and phone, note the Mac's `*.ts.net` name, set `bind` in `~/.lekha-server/config.json` to the Mac's Tailscale address, start the server and worker, read the token from that file.
2. In Lekha, Settings, "Send recordings to my Mac": enter the name and token, tap Test (expect "The Mac answered"), turn the switch on and read the confirmation.
3. Record 1 minute, stop. The notes screen should say "Sending…", then "With your Mac…". Turn the phone's data off before stopping, and check the upload goes once it is back.
4. After about a minute the notification "Notes are ready" appears; the transcript is on the Transcript tab; "Review the notes" opens the usual review; saving adds the to-dos.
5. Wrong token: Test says the Mac refused it. Mac off: status stays "Sending" and retries; after the retries it says the Mac did not finish and the recording can be transcribed on the phone.


## Recording modes, quiet recording and the volume button (16 Dec 2026)

Nothing here has run on the phone. Install the new build first (a debug-key update keeps your data).

### Recording modes (Home, under the record button)
1. Online call: play a meeting on the laptop speakers, phone about 30 cm from them, record 1 minute while you say a sentence. Expect both the laptop voices and yours in the transcript. Compare with the same clip recorded in Just me: the laptop voices should be clearly better in Online call. If they are not, tell the developer which phone input it opened (the first line of `adb logcat -s AudioRecord` shows the source).
2. Room: lay the phone in the middle of a table, two people talking at normal volume 2 m away. Expect both voices, with more hiss than Online call.
3. Just me: speak close to the phone with the laptop playing. Expect mostly your voice.
4. Change mode while recording: the mode label and tip change at once; the recording carries on in the same file with at most a short gap.
5. Quit and reopen Lekha: the last mode is still selected.

### Mac clean-up
Send a recording to the Mac as before. The transcript should be at least as good as before; check that quiet laptop voices are no longer missing. The original file stays on the Mac until transcription is done, then both files are deleted.

### Quiet recording (Settings, on by default)
Start a recording: no sound, no vibration from Lekha, no pop-up. Android's own notification and the microphone dot still show. Mark a moment: no buzz. When notes come back from the Mac, "Notes are ready" arrives without a sound or banner. Switch Quiet off: the Mark button buzzes and the "Notes are ready" banner appears.

### Double-press volume down
1. Settings, "Double-press volume down", "Open accessibility settings", Lekha volume button, switch on. If Android says the setting is restricted: Settings, Apps, Lekha, three dots, "Allow restricted settings", then try again.
2. With Lekha open and the first recording already started once from the app (so the consent reminder has been seen): press volume down twice quickly. Expect one short buzz and a recording. Press twice again: two buzzes and it stops.
3. Lock the phone, or open another app, and do it again. This is the part that may not work: Android does not let an accessibility service start a microphone service from the background. Three quick buzzes mean it did not start. Record what happens in each case (screen on in another app, screen off).
4. While recording, press twice from any screen: it should always stop, with two buzzes.


## Pause, Projects, Learn and Approve all (18 Dec 2026)

Nothing here has run on the phone.

### Pause
1. Start a recording. Tap Pause on Home (or in the notification): the label says Paused, the timer stops, the level bars go flat, and the phone's microphone dot goes out.
2. Wait 20 seconds, tap Resume. The timer carries on from where it stopped and the dot comes back.
3. Mark a moment after a pause, stop, transcribe: the marked time should line up with the audio.
4. Pause, then double-press volume down: it should still stop.

### Projects
1. Projects tab, New project, make "Test". On Home, tap the line under the title, pick Test, record a short clip. The meeting page should show "Test" after the date.
2. Save notes for that meeting. Projects, Test: the three counts match the notes, and "Prep for next call" lists decisions, your open to-do, what others owe you, and open questions. It should say nothing that is not in the notes.
3. Meeting menu, "File this meeting under": move it to another project or none. Remove project: the meeting and its notes stay.

### Learn
Learn lists this week's decisions and open questions from saved notes and four counts. Tapping a line opens the meeting. "Start, 15 min" shows an open question; the button turns green and goes back to "Start" the next day.

### Approve all
Get notes for a meeting (paste, Gemini, or from the Mac) but do not save. A banner on the meeting page says how many to-dos were found. Untick one on the Notes tab, tap Approve all: the notes save, the unticked one is not added, and the To-dos tab opens. With notes from the Mac waiting, Approve all opens and saves them in one step.

### Project background and the picker after recording (19 Dec 2026)
Needs the Mac server restarted so it has the new `PUT /v1/recordings/<id>/context` endpoint (`launchctl kickstart -k gui/$(id -u)/in.lekha.server`, and the same for `in.lekha.worker`).
1. Projects tab: on a project card tap "Add background", write two lines (what it is, a name or term), Save. The card shows the text; "Edit background" changes it.
2. Home: pick that project under the title, record about 20 seconds with Send recordings to my Mac on, stop. No picker appears (already filed). Open Learn or the meeting page: the meeting shows the project.
3. Home: choose no project, record again, stop. A picker "Which project was this?" appears; tap a project, then open the meeting page: it shows that project. "Not now" leaves it unfiled. With no projects at all, nothing appears.
4. Meeting page, menu "File this meeting under": pick another project; the subtitle changes.
5. On the Mac, the notes for a recording filed under a project with background should use its names and terms; the background itself must never show up as a decision or to-do.

