package app.lekha.core.notes

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TasksTest {
    private val today = LocalDate.of(2026, 12, 8)

    private fun task(id: Long, text: String = "t$id", due: LocalDate? = null, doneAt: LocalDateTime? = null) =
        Task(id, "m", text, null, false, due, doneAt)

    private fun item(text: String) = ActionItem(text, null, false, null, null, false)

    @Test
    fun savingTheSameNotesAgainUpdatesRatherThanDuplicates() {
        val changes = mergeReviewed(
            listOf(task(7, "Send the deck.")),
            listOf(item("send the  deck"), item("Book a room"), item("book a room"), item(" "))
        )
        assertEquals(listOf(Change.Update(7, item("send the  deck")), Change.Insert(item("Book a room"))), changes)
    }

    @Test
    fun groupsByDueDate() {
        val done = LocalDateTime.of(2026, 12, 8, 10, 0)
        val groups = groupTasks(
            listOf(
                task(1),
                task(2, due = today.plusDays(3)),
                task(3, due = today.minusDays(1)),
                task(4, due = today),
                task(5, due = today.plusDays(1)),
                task(6, doneAt = done),
                task(7, doneAt = done.plusHours(1))
            ),
            today
        )
        assertEquals(TaskGroup.entries, groups.keys.toList())
        assertEquals(listOf(5L, 2L), groups.getValue(TaskGroup.UPCOMING).map { it.id })
        assertEquals(listOf(7L, 6L), groups.getValue(TaskGroup.DONE).map { it.id })
        assertEquals(emptyMap(), groupTasks(emptyList(), today))
    }
}
