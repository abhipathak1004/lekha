package app.lekha.core.diary

import app.lekha.core.notes.Task
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class WeeklyReview(
    val start: LocalDate,
    val end: LocalDate,
    val meetings: Int,
    val finished: List<Task>,
    val stillOpen: List<Task>,
    val letGo: Int
) {
    /** A plain-text summary that leads with what was achieved. */
    fun text(): String = buildString {
        appendLine("Week of $start to $end")
        appendLine()
        appendLine("Meetings: $meetings")
        appendLine("Finished: ${finished.size}")
        finished.forEach { appendLine("- ${it.text}") }
        if (stillOpen.isNotEmpty()) {
            appendLine()
            appendLine("Still open: ${stillOpen.size}")
            stillOpen.take(10).forEach { appendLine("- ${it.text}") }
        }
        if (letGo > 0) {
            appendLine()
            appendLine("Let go of on purpose: $letGo")
        }
    }.trim()
}

/** The Monday of [day]'s week. */
fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun weeklyReview(tasks: List<Task>, meetingDays: List<LocalDate>, week: LocalDate): WeeklyReview {
    val start = weekStart(week)
    val end = start.plusDays(6)
    fun inWeek(day: LocalDate?) = day != null && !day.isBefore(start) && !day.isAfter(end)
    return WeeklyReview(
        start = start,
        end = end,
        meetings = meetingDays.count(::inWeek),
        finished = tasks.filter { inWeek(it.doneAt?.toLocalDate()) }.sortedBy { it.doneAt },
        stillOpen = tasks.filter { !it.done && !it.dropped && it.mine }.sortedBy { it.id },
        letGo = tasks.count { inWeek(it.droppedAt?.toLocalDate()) }
    )
}
