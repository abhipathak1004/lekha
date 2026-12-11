package app.lekha.core.notes

import java.time.LocalDate

private const val MARKER = "lekha-notes v1"

private val MARKDOWN_HEADING = Regex("""^\s{0,3}#{1,6}\s*(.+?)\s*#*\s*$""")
private val TOP_HEADING = Regex("""^\s{0,3}#{1,2}(?!#)""")
private val BOLD_HEADING = Regex("""^\s*\*\*(.+?)\*\*\s*:?\s*$""")
private val PLAIN_HEADING =
    Regex("""^\s*(summary|decisions|action items|open questions)\s*:?\s*$""", RegexOption.IGNORE_CASE)
private val BULLET = Regex("""^\s*(?:[-*+•]|\d+[.)])\s+(.*)$""")
private val CHECKBOX = Regex("""^\[\s*([xX]?)\s*]\s*(.*)$""")
private val NOTHING = setOf("", "...", "…", "none", "n/a", "<task>")

/** Assistants often write a sentence where a list is empty. */
private const val SAID = "stated|mentioned|specified|identified|noted|recorded|found|assigned|raised|discussed|captured"
private const val LISTED = "action items?|actions|tasks?|decisions?|(?:open )?questions?"
private val SAYS_NOTHING = Regex(
    """^(?:(?:none|nothing)(?:\s+(?:$SAID)\b.*)?""" +
        """|(?:no|there (?:are|were) no)\s+(?:\w+\s+){0,2}(?:$LISTED)\b.*""" +
        """|not (?:stated|mentioned|specified|applicable)\b.*)$"""
)

private fun saysNothing(text: String): Boolean {
    val plain = text.lowercase().trim().trim('(', ')', '*', '_').trimEnd('.', '!').trim()
    return plain in NOTHING || SAYS_NOTHING.matches(plain)
}

private val NO_OWNER = setOf("", "unknown", "none", "n/a", "-", "<name, or me>")

private enum class Section { SUMMARY, DECISIONS, ACTIONS, QUESTIONS, OTHER }

private data class Heading(val section: Section, val title: String)

private val LEADING_BULLET = Regex("""^(\s*)[-*+]\s+""")

/** Lines as plain text: bullets become dots, blank edges go. */
private fun bodyText(lines: List<String>): String = lines
    .map { it.trimEnd().replace(LEADING_BULLET, "$1• ").replace("**", "") }
    .dropWhile { it.isBlank() }
    .dropLastWhile { it.isBlank() }
    .joinToString("\n")

/**
 * Reads a `LEKHA-NOTES v1` reply, pasted by the user or returned by the API, and
 * copes with replies that drift from the format. See `docs/copilot-format.md`.
 *
 * @param myNames the user's name and aliases; "Me" and "मैं" are always included.
 */
class NotesParser(myNames: Collection<String> = emptyList()) {
    private val mine = (myNames + listOf("me", "मैं")).map { it.trim().lowercase() }.toSet()

    fun parse(text: String, meetingDate: LocalDate): ParsedNotes {
        val lines = text.lines().filterNot { it.trimStart().startsWith("```") }
        val marker = lines.indexOfFirst { MARKER in it.lowercase() }
        if (marker >= 0) {
            val formatted = parseSections(lines.drop(marker + 1), meetingDate, text)
            if (formatted != null) return formatted
        }
        return parseLoosely(lines, meetingDate, text)
    }

    /**
     * The section a heading line starts, or `null` if the line does not change the
     * section. Unknown bold labels and sub-headings, such as "**For Asha:**"
     * inside the action items, are not new sections.
     */
    private fun heading(line: String): Heading? {
        val title = listOf(MARKDOWN_HEADING, BOLD_HEADING, PLAIN_HEADING)
            .firstNotNullOfOrNull { it.find(line) }
            ?.groupValues?.get(1)?.replace("**", "")?.trim()?.trimEnd(':')?.trim()
            ?: return null
        val lower = title.lowercase()
        val section = when {
            "action" in lower -> Section.ACTIONS
            "decision" in lower -> Section.DECISIONS
            "question" in lower -> Section.QUESTIONS
            "summary" in lower -> Section.SUMMARY
            TOP_HEADING.containsMatchIn(line) -> Section.OTHER
            else -> return null
        }
        return Heading(section, title)
    }

    /** `null` if the reply has no headings at all. */
    private fun parseSections(lines: List<String>, meetingDate: LocalDate, raw: String): ParsedNotes? {
        val bodies = Section.entries.associateWith { mutableListOf<String>() }
        val written = mutableListOf<Pair<Heading, MutableList<String>>>()
        for (line in lines) {
            val next = heading(line)
            if (next != null) {
                written.add(next to mutableListOf())
            } else if (written.isNotEmpty()) {
                val (current, own) = written.last()
                bodies.getValue(current.section).add(line)
                own.add(line)
            }
        }
        if (written.isEmpty()) return null

        val sections = written
            .filter { (heading, _) -> heading.section != Section.ACTIONS }
            .map { (heading, own) -> NotesSection(heading.title, bodyText(own)) }
            .filterNot { section -> section.body.lines().all { saysNothing(it.trim().removePrefix("•").trim()) } }
        return ParsedNotes(
            summary = bodies.getValue(Section.SUMMARY).joinToString("\n").trim(),
            decisions = bullets(bodies.getValue(Section.DECISIONS)),
            actionItems = bodies.getValue(Section.ACTIONS).mapNotNull { item(it, meetingDate) },
            openQuestions = bullets(bodies.getValue(Section.QUESTIONS)),
            sections = sections,
            quality = ParseQuality.FORMATTED,
            raw = raw
        )
    }

    private fun parseLoosely(lines: List<String>, meetingDate: LocalDate, raw: String): ParsedNotes {
        val start = lines.indexOfFirst { heading(it)?.section == Section.ACTIONS }
        val candidates = if (start >= 0) {
            lines.drop(start + 1).takeWhile { heading(it) == null }
        } else {
            lines.filter { line -> BULLET.find(line)?.groupValues?.get(1)?.let(CHECKBOX::matches) == true }
        }
        val items = candidates.mapNotNull { item(it, meetingDate) }
        return ParsedNotes(
            summary = "",
            decisions = emptyList(),
            actionItems = items,
            openQuestions = emptyList(),
            sections = emptyList(),
            quality = if (items.isEmpty()) ParseQuality.NONE else ParseQuality.LOOSE,
            raw = raw
        )
    }

    private fun bullets(lines: List<String>): List<String> = lines
        .mapNotNull { BULLET.find(it)?.groupValues?.get(1)?.trim() }
        .filterNot(::saysNothing)

    /** A bullet such as `- [ ] task | owner: Me | due: 2026-12-09`. */
    private fun item(line: String, meetingDate: LocalDate): ActionItem? {
        var body = BULLET.find(line)?.groupValues?.get(1) ?: return null
        var done = false
        CHECKBOX.find(body)?.let {
            done = it.groupValues[1].isNotEmpty()
            body = it.groupValues[2]
        }

        val parts = body.replace("**", "").split('|').map(String::trim)
        val task = parts.first()

        val fields = parts.drop(1).filter { ':' in it }.associate {
            it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim()
        }
        val owner = fields["owner"]?.takeUnless { it.lowercase().trimEnd('.') in NO_OWNER }
        val due = parseDue(fields["due"].orEmpty(), meetingDate)
        // A line with a real owner or date is a task, whatever its wording.
        if (task.lowercase().trimEnd('.') in NOTHING || (owner == null && due.date == null && saysNothing(task))) {
            return null
        }
        return ActionItem(
            task = task,
            owner = owner,
            isMine = owner?.lowercase() in mine,
            due = due.date,
            dueText = due.unparsed,
            done = done
        )
    }
}
