package app.lekha.core.projects

import app.lekha.core.notes.Task
import java.time.LocalDate

/** What the saved notes of one meeting said, kept apart from the notes text. */
data class MeetingFacts(
    val meetingId: String,
    val date: LocalDate,
    val decisions: List<String>,
    val openQuestions: List<String>
)

enum class BriefKind { DECIDED, OPEN, WAITING, RAISE }

data class BriefLine(val kind: BriefKind, val text: String)

/** The three numbers on a project's card. */
data class ProjectNumbers(
    /** Your own to-dos from this project's meetings that are not done or dropped. */
    val openTodos: Int,
    /** Decisions in meetings of the last [RECENT_DAYS] days. */
    val decidedRecently: Int,
    val meetings: Int,
    val lastMeeting: LocalDate?
)

const val RECENT_DAYS = 7L

/** At most this many lines in a prep. */
const val BRIEF_LINES = 5

private const val MAX_DECIDED = 2
private const val MAX_WAITING = 2

fun projectNumbers(facts: List<MeetingFacts>, tasks: List<Task>, today: LocalDate): ProjectNumbers {
    val since = today.minusDays(RECENT_DAYS)
    return ProjectNumbers(
        openTodos = tasks.count { it.mine && !it.done && !it.dropped },
        decidedRecently = facts.filter { it.date > since }.sumOf { it.decisions.size },
        meetings = facts.size,
        lastMeeting = facts.maxOfOrNull { it.date }
    )
}

/**
 * A few lines to read before the next call, taken from what the notes of this project's
 * meetings already say: what was decided, what is still open, what others owe, and the
 * questions nobody answered. Nothing is invented; with no notes the list is empty.
 */
fun prepBrief(facts: List<MeetingFacts>, tasks: List<Task>): List<BriefLine> {
    val newestFirst = facts.sortedByDescending { it.date }
    val decided = newestFirst.flatMap { it.decisions }.distinct().take(MAX_DECIDED)
    val questions = newestFirst.flatMap { it.openQuestions }.distinct()
    val waiting = tasks
        .filter { !it.mine && !it.done && !it.dropped }
        .sortedBy { it.due ?: LocalDate.MAX }
        .take(MAX_WAITING)
        .map { "${it.owner}: ${it.text}" }
    val mineOpen = tasks.filter { it.mine && !it.done && !it.dropped }.sortedBy { it.due ?: LocalDate.MAX }

    val lines = buildList {
        decided.forEach { add(BriefLine(BriefKind.DECIDED, it)) }
        mineOpen.firstOrNull()?.let { add(BriefLine(BriefKind.OPEN, it.text)) }
        waiting.forEach { add(BriefLine(BriefKind.WAITING, it)) }
        questions.forEach { add(BriefLine(BriefKind.RAISE, it)) }
    }
    return lines.take(BRIEF_LINES)
}
