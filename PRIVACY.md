# Privacy

This describes the Android app, which is still being built.

- **Audio stays on your phone**, except that you may turn on "Send recordings to my Mac"
  to send it to your own Mac over your private Tailscale network. It is off by default and
  goes nowhere else. Recordings are kept on the phone until you delete them.
- **Transcription runs on the phone**, or on your own Mac if you turn that on. The Mac keeps
  a recording only until it is transcribed, and may send the transcript to Claude through
  your own login there to write the notes.
- **Notes can also be written on the phone** with a model you copy there yourself
  (Qwen3 4B). Nothing is sent anywhere, so there is no confirmation step.
- **Read aloud** uses the phone's own voice. **Backups** you save are zip files of
  the database and transcripts only; they never contain keys or recordings.
- **Ask my meetings** and **Break it down** send only the text they need (the best-matching
  excerpts, or one task) to your chosen service, after a confirmation that names the host.
- **Optional network use:** if you enter your own key for Gemini, Claude or an
  OpenAI-compatible service, the transcript text of a meeting is sent to that
  service when you ask for notes and confirm. Each time, Lekha names the host that
  will receive it. Lekha asks Gemini not to store the request. For the others, the
  service's own terms apply: read them before sending anything confidential.
- **Sending to an app** (the Claude or Gemini button, or any chat app in Android's share
  sheet) hands the text to the app you tap. After you return, Lekha reads the clipboard once
  to pick up the reply, and only then. What it does with it is up to that app. Google's
  terms for your key apply; on unpaid quota Google may use that text to improve
  its products, and people may review it.
- **The volume button option** is an Android accessibility service you switch on yourself. It
  sees presses of the volume-down button so that two quick presses can start or stop
  recording. It does not read the screen or any other app, and it stores and sends nothing.
- **Reminders and notifications are made on the phone.** Nothing is sent anywhere to
  schedule them.
- **Text shared to Lekha** from another app is only ever offered as a task for you
  to confirm.
- **Without a key** Lekha sends nothing by itself. Text leaves only when you copy it and
  paste it somewhere yourself.
- **Copy and paste** puts the transcript on the clipboard, marked as sensitive.
- The API key is encrypted with the Android Keystore. Nothing is backed up.
- No telemetry, analytics or crash reporting.
- **Logs hold metadata only**, never transcript text.

## Recording other people
You are responsible for telling participants and for following the law and your
employer's policy before recording a meeting.
