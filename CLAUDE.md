# CLAUDE.md — Lekha

You are continuing an implementation that was planned in a previous Claude session. **Read `HANDOFF.md` first, then `docs/IMPLEMENTATION_PLAN.md`, then `docs/TASKS.md`.** Do not re-plan from scratch. Plan changes are allowed, but record them in `HANDOFF.md` under "Decision log".

## What Lekha is
A Windows 11 desktop app (Rust + Tauri 2 + Svelte) that records meetings (mic + WASAPI loopback), transcribes **locally** on an Intel Core Ultra 7 165U (NPU / iGPU / CPU via OpenVINO), supports **English, Hindi and Hinglish**, keeps a **diary** of meetings and a **to-do list** of action items, and hands transcripts to Microsoft 365 Copilot by copy and paste. No cloud, no telemetry, no network calls at runtime.

## Hard constraints (never violate)
1. **No network access at runtime.** No Ollama, no Hugging Face, no telemetry, no auto-update that phones home. Models are imported from zip packs.
2. **Rust core.** Python is allowed only in `tools/` (CI model conversion). It never ships.
3. **Peak RAM under 10 GB** (target 3–5 GB). Unload idle models. Destroy the WebView when the window is hidden.
4. **NPU/iGPU from day one**, with an automatic NPU → GPU → CPU fallback and a visible one-line notice.
5. **Never log transcript text.** Logs hold metadata only.
6. **Public repo hygiene:** no recordings, transcripts, company names, internal URLs or tenant details in git. Keep the pre-commit hook that blocks `*.wav`, `*.flac`, `Documents/` and `eval/private/`.
7. Each model pack must stay **under 2 GiB** (GitHub release asset limit). Files in git must stay under 100 MiB.

## Dev environment
- The developer works on a **Mac** and tests on a **Windows 11 ThinkPad** (Core Ultra 7 165U, 32 GB RAM). Windows-only code is behind `#[cfg(windows)]`. The Mac uses `FileSource` instead of WASAPI, and the OpenVINO CPU device.
- NPU, GPU and WASAPI can only be verified on the ThinkPad. Windows CI runners have no NPU or GPU. When you can't verify something, say so plainly, and write the test steps into `docs/hardware-results.md` for the developer to run.
- Don't claim a hardware path works until a spike has actually run it on the ThinkPad.

## Working style
- Work phase by phase from `docs/TASKS.md`. Tick boxes as you finish. Commit in small steps.
- Run `cargo fmt`, `cargo clippy -- -D warnings` and `cargo test` before each commit.
- Prefer boring, well-tested crates. Pin OpenVINO and crate versions together.
- Many claims in the plan are **unverified assumptions** (see `HANDOFF.md` §5). Verify them in Phase 0 instead of building on them.
- Ask the developer when a decision changes scope, licensing or privacy. Otherwise pick the sensible default and note it in the decision log.

## Commit attribution
End commit messages with the attribution lines your harness provides.

## Definition of done (v1)
On a clean Windows 11 machine with no network: install Lekha, record a Teams call (headset), see a live Me/Others transcript in English, Hindi or Hinglish, copy it to Copilot, paste the notes back, and tick off the resulting to-dos in the diary.
