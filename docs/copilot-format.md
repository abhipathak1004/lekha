# Copilot round-trip format

Lekha copies a prompt to the clipboard and parses the reply. The user pastes both ways by hand, because there is no Copilot API.

## Prompt template (editable in Settings)

```
You are my meeting-notes assistant. Meeting: "{title}" on {date}, {duration}.
Speakers: "Me" = {my_name}; "Others" = other participants. The transcript may be in
Hindi, English or Hinglish. Write the notes in English.

Reply EXACTLY in this format:
LEKHA-NOTES v1
## Summary
(5 lines max)
## Decisions
- ...
## Action Items
- [ ] <task> | owner: <name, or Me> | due: <YYYY-MM-DD or none>
## Open Questions
- ...
Do not invent facts. If an owner or date isn't stated, write "unknown" / "none".
--- TRANSCRIPT ---
{transcript}
--- END ---
```

Also provide templates for stand-up, client call, 1:1 and interview, each with its own sections but the same `## Action Items` line format.

## Long meetings
Split the transcript into numbered parts and wrap each in "Part i/n". Parts 1..n-1 end with "Reply only OK, more parts follow". The last part says "That was the last part. Now write the notes in the format above for the whole meeting." The split size is a setting, defaulting to a conservative size and tuned after trying the user's tenant.

## Parser rules (`lekha-diary`)
1. Find the line `LEKHA-NOTES v1`. If it isn't there, use the loose fallback (rule 6).
2. Split on `## ` headings: Summary, Decisions, Action Items, Open Questions.
3. Action item line regex (tolerant of spaces, `*` or `-` bullets, and `[ ]`/`[x]`):
   `^\s*[-*]\s*\[( |x|X)\]\s*(?P<task>.+?)\s*\|\s*owner:\s*(?P<owner>[^|]+?)\s*(\|\s*due:\s*(?P<due>.+))?$`
4. Owner is mine when it equals "Me", the user's name, or one of their aliases (case-insensitive, Devanagari variants like "मैं" included). `unknown` leaves the owner empty.
5. Due date: accept `YYYY-MM-DD`, and also natural phrases ("tomorrow", "Fri", "next week") resolved from the meeting date. `none` or `unknown` means no date.
6. **Loose fallback:** if the marker is missing, find any heading containing "action" and parse bullets beneath it. If there's no such heading, parse every `- [ ]` line in the text. If nothing parses, store the whole text as notes and let the user add items by hand.
7. Never save parsed items directly. Show the **Review dialog**: each row editable (text, owner, due, "this is mine"), then confirm.
8. Store the raw pasted text in `notes.md` so nothing is lost if parsing was imperfect.

## Tests to write
- Well-formed reply, with and without due dates and owners
- Hindi/Devanagari owner names and aliases
- Extra commentary before or after the block
- Missing marker, missing heading, and empty action items
- Duplicate paste of the same meeting (update notes, don't duplicate items: match on normalised task text)
