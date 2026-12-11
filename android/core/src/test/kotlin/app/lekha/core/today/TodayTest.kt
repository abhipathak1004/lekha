package app.lekha.core.today

import app.lekha.core.notes.Task
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodayTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val now = today.atTime(10, 0)

    private fun task(
        id: Long,
        owner: String? = null,
        mine: Boolean = true,
        due: LocalDate? = null,
        plan: LocalDate? = null,
        done: Boolean = false,
        dropped: Boolean = false
    ) = Task(
        id, "m", "task $id", owner, mine, due,
        doneAt = if (done) now else null,
        planDate = plan,
        droppedAt = if (dropped) now else null
    )

    @Test
    fun picksAreTodaysPlannedTasks() {
        val plan = buildToday(listOf(task(1, plan = today), task(2, plan = today, done = true), task(3)), today)
        assertEquals(listOf(1L), plan.picks.map { it.id })
        assertTrue(plan.canPickMore)
        val full = buildToday((1L..3L).map { task(it, plan = today) }, today)
        assertFalse(full.canPickMore)
    }

    @Test
    fun overdueAndOldPlansNeedADecision() {
        val plan = buildToday(
            listOf(
                task(1, due = today.minusDays(2)),
                task(2, plan = today.minusDays(1)),
                task(3, due = today),
                task(4, due = today.minusDays(1), dropped = true)
            ),
            today
        )
        assertEquals(listOf(1L, 2L), plan.decisions.map { it.id })
        assertEquals(listOf(3L), plan.suggestions.map { it.id })
    }

    @Test
    fun suggestionsLeaveOutWhatIsPickedOrFarOffOrNotMine() {
        val plan = buildToday(
            listOf(
                task(1, plan = today),
                task(2),
                task(3, due = today.plusDays(5)),
                task(4, owner = "Priya", mine = false),
                task(5, due = today)
            ),
            today
        )
        assertEquals(listOf(5L, 2L), plan.suggestions.map { it.id })
        assertEquals(listOf(4L), plan.waiting.map { it.id })
    }

    @Test
    fun aTaskWithNoOwnerCountsAsMine() {
        assertTrue(task(1, owner = null, mine = false).mine)
        assertFalse(task(1, owner = "Priya", mine = false).mine)
    }

    @Test
    fun nudgesAreShortAndPolite() {
        assertEquals(
            "Hi Priya, just checking in on this: send the deck. Any update? No rush if it's already in hand.",
            nudgeMessage("Priya", "send the deck")
        )
        assertTrue(nudgeMessage(null, "x").startsWith("Hi, just checking"))
    }

    @Test
    fun theNextAlarmIsTheEarliest() {
        val daily = DailyReminders(LocalTime.of(9, 0), LocalTime.of(18, 0))
        assertEquals(today.atTime(18, 0), nextAlarm(now, daily, emptyList()))
        assertEquals(
            today.atTime(12, 30),
            nextAlarm(now, daily, listOf(today.atTime(12, 30), today.plusDays(1).atTime(8, 0)))
        )
        assertEquals(today.plusDays(1).atTime(9, 0), nextAlarm(today.atTime(19, 0), daily, emptyList()))
        assertNull(nextAlarm(now, DailyReminders(null, null), emptyList()))
    }

    @Test
    fun aMissedReminderFiresAtOnce() {
        val soon = nextAlarm(now, DailyReminders(null, null), listOf(today.atTime(8, 0)))
        assertEquals(now.plusSeconds(5), soon)
    }

    @Test
    fun aDailyNudgeIsDueOnceAndOnlyWhileFresh() {
        val nine = LocalTime.of(9, 0)
        assertTrue(dailyIsDue(today.atTime(9, 2), nine, null))
        assertFalse(dailyIsDue(today.atTime(9, 2), nine, today), "already posted today")
        assertFalse(dailyIsDue(today.atTime(8, 59), nine, null), "too early")
        assertFalse(dailyIsDue(today.atTime(13, 0), nine, null), "stale: the phone was off")
        assertFalse(dailyIsDue(today.atTime(9, 2), null, null), "switched off")
    }

    @Test
    fun tomorrowMeansTheNextMorning() {
        assertEquals(LocalDateTime.of(2026, 12, 12, 9, 0), tomorrowAt(now, null))
        assertEquals(LocalDateTime.of(2026, 12, 12, 7, 30), tomorrowAt(now, LocalTime.of(7, 30)))
    }
}
