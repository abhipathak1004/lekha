package app.lekha.core.diary

import app.lekha.core.notes.Task
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiaryTest {
    @Test
    fun aMonthFillsWholeWeeks() {
        val december = monthGrid(YearMonth.of(2026, 12), DayOfWeek.MONDAY)
        assertTrue(december.all { it.size == 7 })
        assertEquals(LocalDate.of(2026, 12, 1), december.first()[1], "1 December 2026 is a Tuesday")
        assertNull(december.first()[0])
        assertEquals(LocalDate.of(2026, 12, 31), december.last().filterNotNull().last())
        val sundayFirst = monthGrid(YearMonth.of(2026, 12), DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 12, 1), sundayFirst.first()[2])
    }

    @Test
    fun searchWordsAreCleanedUp() {
        assertEquals("\"kal\"* \"तक\"* \"test\"*", allWords("kal, तक test!"))
        assertNull(allWords(" ?! "))
        assertEquals(
            listOf("release", "friday"),
            retrievalTerms("What did we decide about the release on Friday?").filter {
                it !=
                    "decide"
            }
        )
        assertEquals("\"a b\"* OR \"c\"*".replace("a b", "ab"), anyWord(listOf("ab", "c")))
    }

    @Test
    fun passagesAreRankedByHowManyTermsTheyHold() {
        val passages = listOf(
            Passage("t", "1", "we talked about lunch"),
            Passage("t", "2", "the release moves to friday"),
            Passage("t", "3", "release only")
        )
        assertEquals(listOf("2", "3"), rankPassages(passages, listOf("release", "friday"), 5).map { it.ref })
    }

    private fun task(id: Long, done: LocalDate? = null, dropped: LocalDate? = null) = Task(
        id,
        null,
        "task $id",
        null,
        true,
        null,
        done?.atTime(10, 0),
        droppedAt = dropped?.atTime(10, 0)
    )

    @Test
    fun theWeeklyReviewLeadsWithWhatWasFinished() {
        val monday = LocalDate.of(2026, 12, 7)
        val review = weeklyReview(
            listOf(
                task(1, done = monday.plusDays(2)),
                task(2, done = monday.minusDays(3)),
                task(3),
                task(4, dropped = monday)
            ),
            listOf(monday, monday.plusDays(4), monday.plusDays(9)),
            monday.plusDays(3)
        )
        assertEquals(monday, review.start)
        assertEquals(2, review.meetings)
        assertEquals(listOf(1L), review.finished.map { it.id })
        assertEquals(listOf(3L), review.stillOpen.map { it.id })
        assertEquals(1, review.letGo)
        assertTrue(review.text().indexOf("Finished: 1") < review.text().indexOf("Still open: 1"))
        assertEquals(LocalDateTime.of(2026, 12, 9, 10, 0), review.finished.single().doneAt)
    }

    @Test
    fun stepsComeOutOneToALine() {
        val reply = "Here you go:\n1. Open the file\n- **Write** one sentence\n* Save it\n\nGood luck!"
        assertEquals(listOf("Open the file", "Write one sentence", "Save it", "Good luck!"), parseSteps(reply))
        assertEquals(2, parseSteps("a step\nanother step\nthird step", limit = 2).size)
    }

    @Test
    fun wordFixesApplyToWholeWordsOnly() {
        val fixes = parseFixes("canview = Canvue\nbad line\n= nothing\nsarvinder=Sarvinder")
        assertEquals(listOf("canview" to "Canvue", "sarvinder" to "Sarvinder"), fixes)
        assertEquals(
            "Canvue and Sarvinder met, canviews stay",
            applyFixes("Canview and sarvinder met, canviews stay", fixes)
        )
    }
}
