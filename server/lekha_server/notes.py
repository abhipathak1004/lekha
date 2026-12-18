"""Notes from a transcript, written by `claude -p` with no tools, in the format the app already reads."""
import json
import subprocess

SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string"},
        "decisions": {"type": "array", "items": {"type": "string"}},
        "actions": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "task": {"type": "string"},
                    "owner": {"type": "string", "description": "A name, or 'unknown'"},
                    "due": {"type": "string", "description": "YYYY-MM-DD, or 'none'"},
                },
                "required": ["task", "owner", "due"],
            },
        },
        "open_questions": {"type": "array", "items": {"type": "string"}},
    },
    "required": ["summary", "decisions", "actions", "open_questions"],
}

INSTRUCTIONS = """You write meeting notes from a transcript.
The transcript comes from one microphone with no speaker labels. It may mix English, Hindi
(in Devanagari) and Hinglish, and may have recognition mistakes. Write the notes in English.
Name an owner only if the transcript makes it clear; otherwise use "unknown". Use a due date
only if one is stated or clearly implied (give it as YYYY-MM-DD, today is {today}); otherwise "none".
Never invent facts. If a list has nothing, return an empty list.
The meeting was on {date}.
{background}
--- TRANSCRIPT ---
{transcript}
--- END ---"""


BACKGROUND = """
The meeting belongs to the project "{project}". The user wrote this background about the project. Use
it to understand names, terms and goals and to spell them correctly. It is not part of the meeting:
never turn it into a decision, an action item or a fact that was said.

--- PROJECT BACKGROUND ---
{context}
--- END OF BACKGROUND ---
"""


def prompt(transcript: str, date: str, today: str, project: str = "", context: str = "") -> str:
    background = BACKGROUND.format(project=project or "unnamed", context=context) if context.strip() else ""
    return INSTRUCTIONS.format(transcript=transcript, date=date, today=today, background=background)


def render(notes: dict) -> str:
    """The app's LEKHA-NOTES v1 text, so its existing review screen can read it."""
    lines = ["LEKHA-NOTES v1", "## Summary", notes.get("summary", "").strip() or "none", "## Decisions"]
    lines += [f"- {d}" for d in notes.get("decisions", [])] or ["- none"]
    lines.append("## Action Items")
    for a in notes.get("actions", []):
        lines.append(f"- [ ] {a['task']} | owner: {a.get('owner') or 'unknown'} | due: {a.get('due') or 'none'}")
    if not notes.get("actions"):
        lines.append("- none")
    lines.append("## Open Questions")
    lines += [f"- {q}" for q in notes.get("open_questions", [])] or ["- none"]
    return "\n".join(lines)


def parse_reply(stdout: str) -> dict:
    """Read `claude -p --output-format json`. The structured answer is in `structured_output` when a
    schema is given, otherwise the text is in `result`."""
    reply = json.loads(stdout)
    if reply.get("is_error"):
        raise RuntimeError("claude reported an error")
    found = reply.get("structured_output")
    if found is None:
        text = reply.get("result", "")
        start, end = text.find("{"), text.rfind("}")
        found = json.loads(text[start:end + 1])
    for key in ("summary", "decisions", "actions", "open_questions"):
        if key not in found:
            raise RuntimeError(f"notes are missing {key}")
    return found


def write(transcript: str, date: str, today: str, model: str = "", timeout: int = 600,
          project: str = "", context: str = "") -> dict:
    command = ["claude", "-p", "--output-format", "json", "--tools", "", "--no-session-persistence",
               "--json-schema", json.dumps(SCHEMA)]
    if model:
        command += ["--model", model]
    done = subprocess.run(command, input=prompt(transcript, date, today, project, context), capture_output=True, text=True,
                          timeout=timeout)
    if done.returncode != 0:
        # The reply may hold transcript text, so only the exit code is kept.
        raise RuntimeError(f"claude exited with {done.returncode}")
    return parse_reply(done.stdout)
