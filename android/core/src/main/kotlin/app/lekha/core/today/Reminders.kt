package app.lekha.core.today

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The two daily nudges. `null` means off. */
data class DailyReminders(val morning: LocalTime?, val evening: LocalTime?)

/** When the phone should next wake the app: the earliest of the daily times and task reminders. */
fun nextAlarm(now: LocalDateTime, daily: DailyReminders, taskReminders: List<LocalDateTime>): LocalDateTime? {
    val dailyTimes = listOfNotNull(daily.morning, daily.evening).map { time ->
        now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) }
    }
    // A reminder that was missed fires straight away.
    val tasks = taskReminders.map { if (it.isAfter(now)) it else now.plusSeconds(5) }
    return (dailyTimes + tasks).minOrNull()
}

/**
 * Whether a daily nudge is due: its time has come, it has not been posted today, and
 * it is not stale (the phone may have been off at the time).
 */
fun dailyIsDue(now: LocalDateTime, time: LocalTime?, lastPosted: LocalDate?, graceHours: Long = 3): Boolean {
    if (time == null || lastPosted == now.toLocalDate()) return false
    val at = now.toLocalDate().atTime(time)
    return !now.isBefore(at) && now.isBefore(at.plusHours(graceHours))
}

/** The time after which a "tomorrow" snooze should fire: the next morning at [morning]. */
fun tomorrowAt(now: LocalDateTime, morning: LocalTime?): LocalDateTime =
    now.toLocalDate().plusDays(1).atTime(morning ?: LocalTime.of(9, 0))
