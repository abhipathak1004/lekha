# Lekha — handoff package

**Lekha** (लेखा) is a private, on-device Windows meeting diary: local transcription in English, Hindi and Hinglish on the Intel NPU/iGPU, a diary of meetings, and a to-do list of action items. It uses Rust + Tauri 2 + OpenVINO.

This folder is the starting package for Claude Code. **Nothing has been built yet.** It contains the research, decisions and plan.

## Read in this order
1. `CLAUDE.md`: project rules for Claude Code (hard constraints, dev environment, working style)
2. `HANDOFF.md`: context, decisions, research findings with links, **unverified assumptions**, first steps, decision log
3. `docs/IMPLEMENTATION_PLAN.md`: full plan (architecture, engines, languages, diary/to-do, repo layout, packaging, phases, risks)
4. `docs/TASKS.md`: phase checklist to tick off
5. `docs/phase0-spikes.md`: the hardware spikes to run on the ThinkPad first
6. `docs/copilot-format.md`: copy-for-Copilot prompt and the notes parser spec
7. `docs/schema.sql`: SQLite schema for the diary and to-do list

## Using it
```bash
mkdir lekha && cd lekha && git init
cp -r /path/to/lekha-handoff/* .      # CLAUDE.md, HANDOFF.md, README.md, docs/
claude                                 # start Claude Code in this folder
```
Suggested first prompt:

> Read CLAUDE.md, HANDOFF.md, docs/IMPLEMENTATION_PLAN.md and docs/TASKS.md. Start Phase 0: scaffold the Cargo workspace, Tauri shell, CI and the spike binaries from docs/phase0-spikes.md. Stop when the spike zip is ready for me to run on my ThinkPad.

Rename this README to `docs/HANDOFF_README.md` once the real project README exists.
