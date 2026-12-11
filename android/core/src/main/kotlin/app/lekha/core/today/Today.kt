package app.lekha.core.today

import app.lekha.core.notes.Task
import java.time.LocalDate

const val MAX_PICKS = 3
private const val MAX_SUGGESTIONS = 8

/** What the Today screen shows. Everything else stays out of sight. */
data class TodayPlan(
    /** The few things chosen for today. */
    val picks: List<Task>,
    /** Overdue or planned for an earlier day: each needs a decision, not a scolding. */
    val decisions: List<Task>,
    /** Tasks that belong to someone else. */
    val waiting: List<Task>,
    /** Candidates to pick from. */
    val suggestions: List<Task>
) {
    val canPickMore get() = picks.size < MAX_PICKS
}

fun buildToday(tasks: List<Task>, today: LocalDate): TodayPlan {
    val open = tasks.filter { !it.done && !it.dropped }
    val picks = open.filter { it.planDate == today }.sortedBy { it.id }
    val rest = open - picks.toSet()

    val decisions = rest
        .filter { task -> task.due?.isBefore(today) == true || task.planDate?.isBefore(today) == true }
        .sortedWith(compareBy({ it.due ?: it.planDate ?: LocalDate.MAX }, { it.id }))
    val undecided = rest - decisions.toSet()

    return TodayPlan(
        picks = picks,
        decisions = decisions,
        waiting = undecided.filter { !it.mine },
        suggestions = undecided
            .filter { it.mine && (it.due == null || it.due == today) }
            .sortedWith(compareBy({ if (it.due == today) 0 else 1 }, { it.id }))
            .take(MAX_SUGGESTIONS)
    )
}

/** A polite message to copy when waiting on someone. */
fun nudgeMessage(owner: String?, task: String): String {
    val name = owner?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
    return "Hi$name, just checking in on this: $task. Any update? No rush if it's already in hand."
}
