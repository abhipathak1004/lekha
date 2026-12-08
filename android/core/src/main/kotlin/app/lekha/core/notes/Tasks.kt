package app.lekha.core.notes

import java.time.LocalDate
import java.time.LocalDateTime

/** A saved to-do item. */
data class Task(
    val id: Long,
    /** The recording it came from, or `null` if added by hand. */
    val meetingId: String?,
    val text: String,
    val owner: String?,
    val isMine: Boolean,
    val due: LocalDate?,
    val doneAt: LocalDateTime?
) {
    val done get() = doneAt != null
}

/** What saving one reviewed item should do. */
sealed interface Change {
    data class Insert(val item: ActionItem) : Change

    /** The task is already there: refresh its details, keep whether it is done. */
    data class Update(val id: Long, val item: ActionItem) : Change
}

/**
 * Match reviewed items against what the meeting already has, so that pasting the
 * same notes twice does not duplicate tasks. Existing tasks that are missing from
 * [reviewed] are left alone.
 */
fun mergeReviewed(existing: List<Task>, reviewed: List<ActionItem>): List<Change> {
    val known = existing.associateBy { normalizeTask(it.text) }
    return reviewed
        .filter { it.task.isNotBlank() }
        .distinctBy { normalizeTask(it.task) }
        .map { item ->
            known[normalizeTask(item.task)]?.let { Change.Update(it.id, item) } ?: Change.Insert(item)
        }
}

enum class TaskGroup { OVERDUE, TODAY, UPCOMING, NO_DATE, DONE }

/** Tasks in display order. Empty groups are left out. */
fun groupTasks(tasks: List<Task>, today: LocalDate): Map<TaskGroup, List<Task>> {
    val grouped = tasks.groupBy { task ->
        val due = task.due
        when {
            task.done -> TaskGroup.DONE
            due == null -> TaskGroup.NO_DATE
            due < today -> TaskGroup.OVERDUE
            due == today -> TaskGroup.TODAY
            else -> TaskGroup.UPCOMING
        }
    }
    return TaskGroup.entries.mapNotNull { group ->
        val items = grouped[group] ?: return@mapNotNull null
        group to if (group == TaskGroup.DONE) {
            items.sortedByDescending { it.doneAt }
        } else {
            items.sortedWith(compareBy({ it.due ?: LocalDate.MAX }, { it.id }))
        }
    }.toMap()
}
