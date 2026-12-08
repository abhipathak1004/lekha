# Privacy

This describes the Android app, which is still being built.

- **Audio stays on your phone** and is never uploaded. For now recordings are
  kept until you delete them.
- **Transcription runs on the phone.**
- **One optional network use:** if you enter your own Gemini API key, the
  transcript text of a meeting is sent to Google when you ask for notes and
  confirm. Lekha asks Google not to store the request. Google's
  terms for your key apply; on unpaid quota Google may use that text to improve
  its products, and people may review it.
- **Without a key** Lekha sends nothing. Text leaves only when you copy it and
  paste it somewhere yourself.
- **Copy and paste** puts the transcript on the clipboard, marked as sensitive.
- The API key is encrypted with the Android Keystore. Nothing is backed up.
- No telemetry, analytics or crash reporting.
- **Logs hold metadata only**, never transcript text.

## Recording other people
You are responsible for telling participants and for following the law and your
employer's policy before recording a meeting.
