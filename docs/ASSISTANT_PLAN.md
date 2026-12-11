# Lekha as a personal assistant — proposal

*11 Dec 2026. **Proposal, not yet agreed.** Nothing here is built. Items marked
"to verify" were not checked against the real thing.*

## 1. Requests
1. More providers for notes: Gemini and Claude (API keys), other services, and the
   Gemini and Claude **apps** already on the phone.
2. A local model (llama.cpp with Qwen) that summarises on the phone.
3. **Editable prompts**, and meetings with no action items: "just tell me what was
   discussed".
4. Act as a personal assistant for someone with ADHD.

## 2. Providers
One list in Settings. Each provider is on or off, and the default is chosen once.
A "Create notes" button always names where the text will go and asks first.

| Provider | How | Text leaves the phone? | Notes |
|---|---|---|---|
| Copy and paste | Today's flow | Only when you paste | Always available |
| **Gemini or Claude app** | Android "share" to the installed app, then paste the reply back | Yes, to that app | No key. App package names to verify on the phone (`com.google.android.apps.bard`, `com.anthropic.claude`); needs a `<queries>` entry in the manifest |
| Gemini API | Built (Interactions API, `store: false`) | Yes | Free tier may be used by Google for training |
| **Claude API** | Messages API: `https://api.anthropic.com/v1/messages`, key in `x-api-key`, version header | Yes | Cheapest current model per the API docs is `claude-haiku-5-5`; model name stays editable. Retention and training terms to read and show in the app |
| **OpenAI-compatible** | Base URL + key + model | Yes, to the host you enter | Covers OpenAI, OpenRouter, Groq and others. HTTPS only |
| **On the phone** | llama.cpp + Qwen (section 4) | **No** | Slower, smaller model |

Rules that stay: audio never leaves the phone; keys are encrypted with the Android
Keystore; every send is confirmed; nothing is logged.

**Needs your decision:** this widens "one kind of network request" in `CLAUDE.md`
to "transcript text, to a provider you set up, after you confirm". Say yes and I
will change that rule and the privacy note.

## 3. Prompts and "what was discussed"
- Prompts become **templates** stored on the phone, with `{title}`, `{date}`,
  `{minutes}`, `{my_name}` and `{transcript}`. Edit, duplicate, reset to default.
- Built-in presets:

| Preset | Gives |
|---|---|
| **What was discussed** (no tasks) | Short summary, topics with bullets, decisions, open questions |
| Action items | Summary, decisions, tasks with owner and date (today's format) |
| Stand-up | Done, doing, blocked |
| 1:1 | Topics, feedback, follow-ups |
| Client call | Asks, commitments, risks |
| Plain-language recap | A few sentences, no jargon, for reading quickly |
| Brain dump | Turns a messy spoken list into tasks |

- Each template says whether it **produces tasks**. A "discussion only" template
  skips the task review and never warns "no action items found".
- The parser learns the extra sections (Topics, Key points).
- Pick the template per meeting, or set a default (`Meeting at...` names can later
  map a recurring meeting to its template).

## 4. On-phone model with llama.cpp and Qwen
What the research supports (sources in the reply that accompanied this file):
- Qwen3 small models (0.6B to 4B) are Apache-2.0 and listed as multilingual.
  GGUF builds exist. Hindi quality at these sizes is the weak spot; community
  Hindi fine-tunes exist but are unvetted. **Test on your real transcripts first.**
- Speed on a Snapdragon 8 Gen 2 is only anecdotal: roughly 15 to 30 tokens a second
  to write with a 4B model at 4-bit. **Reading a long transcript is the slow part**,
  and a one-hour meeting will not fit in one go. Plan on summarising in pieces
  of about 4,000 tokens, then merging the pieces. My guess is several minutes for
  a short meeting and tens of minutes for an hour. This is an estimate to replace
  with a measurement.
- Same Android rules as transcription: the screen must stay on, and it will warm
  the phone.
- Your phone supports the Arm instructions llama.cpp uses to go faster (dot
  product, int8 matrix multiply), which is encouraging, not proof.
- Needs the Android NDK and CMake on the Mac (not installed; about 1 to 2 GB).
- The model is imported from a file, as with Whisper, never downloaded by the app.

**Plan:** a one-day spike that runs one Qwen model on your phone over USB against a
real transcript and records speed, memory, heat and a quality verdict. Only then
decide whether to integrate it.

## 5. The assistant: ideas, grouped by what they fix

ADHD varies a great deal between people, and I am not a clinician. These are
design ideas based on common difficulties (forgetting commitments, starting
tasks, losing track of time, feeling overwhelmed by long text). **Tell me which
ones are real for you and I will drop the rest.**

**Remembering what I committed to**
- **Commitments list**: "I said I would" separate from "waiting on others", each
  with the meeting it came from and a one-tap link to the transcript moment.
- **Nudge drafts** for the waiting-on list: a polite follow-up message to copy.
- **Ask my meetings**: "What did Priya ask me to do?" Searches the transcripts and
  answers with the quote it used.
- **Meeting prep**: before a meeting that repeats, show last time's recap and
  anything still open.

**Not drowning in text**
- **Recap first**: three lines, then more only if you open it. Optional read-aloud.
- **Bookmark during a meeting**: a big button, or a notification action, that marks
  "this matters". Marked moments come first in the recap.
- **I zoned out** (later experiment): press it, and get a summary of the last few
  minutes. Needs fast transcription of just that stretch, so it may be too slow.

**Starting things**
- **Today**: at most three priorities, chosen with you each morning, everything else
  hidden.
- **Focus mode**: one task, one tiny first step (the model suggests it), an optional
  10 or 25 minute timer. Buttons: Done, Not now, Too big (break it down).
- **Brain dump**: talk for a minute; it becomes tasks with dates.
- **Quick capture** from the lock screen, a home-screen widget, a quick-settings
  tile and Android's share sheet.

**Time and routine**
- **Reminders that can be acted on without opening the app**: Done, Snooze one
  hour, Tomorrow. A cap on how many a day.
- **Morning plan and end-of-day shutdown**: "Three things today", then "Anything
  unfinished? Move it, or drop it." No red walls of overdue items: overdue tasks
  become "needs a decision" with Do today, Reschedule, Drop.
- **Meeting start prompt** from the phone's calendar (read locally): "Client sync in
  5 minutes. Record?"
- **Weekly review** that leads with what you finished.

**Calm by default**
- Large touch targets, few options per screen, a calm theme, optional
  dyslexia-friendly font, no streak-shaming.

## 6. Suggested order
| Step | What | Effort | Why first |
|---|---|---|---|
| B1 | Editable templates, "What was discussed", Claude API, OpenAI-compatible, open Gemini or Claude app | Medium | Directly asked; small and testable |
| B2 | Today, reminders with actions, triage, bookmark button, quick capture | Medium | Most direct help with follow-through |
| B3 | Diary, search, ask my meetings, meeting prep, weekly review | Large | Needs B1 and stored history |
| B4 | Local model spike, then integration if it passes | Spike small, integration large | Privacy option; heaviest unknown |

## 7. Not planned
Group or live speaker names, any cloud account of ours, syncing to other devices,
anything that records without a visible notification.
