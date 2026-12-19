# Lekha Mac server

Receives a recording from the phone, transcribes it on this Mac, and writes notes with `claude -p`
(no tools). The phone then fetches the notes. **Audio goes only from the phone to this Mac, over
Tailscale, and only if the developer turns on "Send recordings to my Mac" in the app.**

- `lekha_server/app.py`: FastAPI. `PUT /v1/recordings/{id}` (raw WAV body, retry-safe),
  `GET /v1/recordings/{id}`, `GET /v1/results?since=`, `GET /v1/health`. Bearer token on all of them.
- `lekha_server/worker.py`: one process under launchd. When recordings are queued it starts
  `lekha_server.batch` (the speech model lives only in that short process, so all its memory is
  returned when it exits), then writes notes with `claude -p --tools "" --json-schema`.
- `lekha_server/speech.py`: the `Transcriber` interface. Two models: `apex` (Oriserve
  Whisper-Hindi2Hinglish-Apex, live since 19 Dec 2026) and `tara`. Switch with one line in
  `~/.lekha-server/config.json`: `"speech_model": "tara"` or `"apex"` (the model folder follows it),
  then `launchctl kickstart -k gui/$(id -u)/in.lekha.worker`. Apex writes Hindi in Latin letters, tries a
  chunk it calls "nan" again as Hindi and drops it if it stays "nan" (silence), and retries a chunk that
  repeats one phrase with a stronger repeat penalty.
- Notes come back as `LEKHA-NOTES v1` text, which the app's review screen already reads.

## Run it by hand (loopback only)
```bash
cd server
~/Developer/lekha-asr-test/.venv/bin/python -m lekha_server          # web side
~/Developer/lekha-asr-test/.venv/bin/python -m lekha_server.worker   # worker
```
The first run creates `~/.lekha-server/config.json` (mode 600) with a random token. It listens on
127.0.0.1:8787 until `bind` is set to the Mac's Tailscale address.

## Reaching it from the phone
Set `"bind": "0.0.0.0"` in the config to serve the home network and Tailscale. Only loopback,
home-network (10/8, 172.16/12, 192.168/16) and Tailscale (100.64/10, fd7a:115c:a1e0::/48) clients
get an answer; any other address gets a 403 (`allowed_networks`). The phone tries the home address
first, then the Tailscale name, and uses one only after it answers `GET /v1/hello?nonce=` with an
HMAC of the nonce under the token, so the token and audio never go to a stranger who has the same
home IP on another network.

## Starting at login
Done on 16 Dec 2026 with the developer's yes: filled copies of the two files in `launchd/` are in
`~/Library/LaunchAgents/` (replace `__HOME__` and `__REPO__`, then
`launchctl bootstrap gui/$(id -u) <file>`). They are user agents: they start when the developer
logs in to the Mac and are restarted if they stop. After a restart with nobody logged in
(for example FileVault waiting for a password) nothing runs until someone logs in.
To stop them: `launchctl bootout gui/$(id -u)/in.lekha.server` and `.../in.lekha.worker`.

`claude -p` already works from a launchd job with the developer's existing Claude login, so
`claude setup-token` was not needed. It would only help if that login expires.

## Tests
`~/Developer/lekha-asr-test/.venv/bin/python -m pytest -q server/tests`
