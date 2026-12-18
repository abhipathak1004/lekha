package app.lekha.core.projects

import app.lekha.core.notes.Task
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectsTest {
    private val today = LocalDate.of(2026, 12, 18)

    private fun facts(
        id: String,
        date: LocalDate,
        decisions: List<String> = emptyList(),
        questions: List<String> = emptyList()
    ) = MeetingFacts(id, date, decisions, questions)

    private fun task(
        text: String,
        owner: String? = null,
        mine: Boolean = true,
        done: Boolean = false,
        dropped: Boolean = false
    ) = Task(
        id = text.hashCode().toLong(),
        meetingId = "m",
        text = text,
        owner = owner,
        isMine = mine,
        due = null,
        doneAt = if (done) LocalDateTime.of(2026, 12, 17, 9, 0) else null,
        droppedAt = if (dropped) LocalDateTime.of(2026, 12, 17, 9, 0) else null
    )

    @Test
    fun `numbers count open own to-dos, recent decisions and meetings`() {
        val list = listOf(
            facts("a", today, decisions = listOf("one", "two")),
            facts("b", today.minusDays(3), decisions = listOf("three")),
            facts("c", today.minusDays(30), decisions = listOf("old"))
        )
        val tasks = listOf(
            task("mine open"),
            task("mine done", done = true),
            task("mine dropped", dropped = true),
            task("theirs", owner = "Ravi", mine = false)
        )
        val numbers = projectNumbers(list, tasks, today)
        assertEquals(1, numbers.openTodos)
        assertEquals(3, numbers.decidedRecently)
        assertEquals(3, numbers.meetings)
        assertEquals(today, numbers.lastMeeting)
    }

    @Test
    fun `no meetings gives zeros and no last date`() {
        val numbers = projectNumbers(emptyList(), emptyList(), today)
        assertEquals(ProjectNumbers(0, 0, 0, null), numbers)
    }

    @Test
    fun `brief puts newest decisions first and keeps to five lines`() {
        val list = listOf(
            facts("old", today.minusDays(9), decisions = listOf("old call")),
            facts("new", today, decisions = listOf("new call", "other call"), questions = listOf("q1", "q2", "q3"))
        )
        val tasks = listOf(task("write it up"), task("send sample", owner = "Ravi", mine = false))
        val brief = prepBrief(list, tasks)
        assertEquals(BRIEF_LINES, brief.size)
        assertEquals(
            listOf(BriefKind.DECIDED, BriefKind.DECIDED, BriefKind.OPEN, BriefKind.WAITING, BriefKind.RAISE),
            brief.map { it.kind }
        )
        assertEquals("new call", brief.first().text)
        assertEquals("Ravi: send sample", brief[3].text)
        assertEquals("q1", brief.last().text)
    }

    @Test
    fun `brief skips done and dropped work and repeated lines`() {
        val list = listOf(
            facts("a", today, decisions = listOf("same")),
            facts("b", today.minusDays(1), decisions = listOf("same"), questions = listOf("open one"))
        )
        val tasks = listOf(task("gone", done = true), task("let go", dropped = true))
        val brief = prepBrief(list, tasks)
        assertEquals(listOf(BriefKind.DECIDED, BriefKind.RAISE), brief.map { it.kind })
    }

    @Test
    fun `brief is empty without notes`() {
        assertTrue(prepBrief(emptyList(), emptyList()).isEmpty())
    }
}
