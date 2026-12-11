package app.lekha.core.diary

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** The weeks of a month for a calendar grid. Days outside the month are `null`. */
fun monthGrid(month: YearMonth, firstDay: DayOfWeek): List<List<LocalDate?>> {
    val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val cells: List<LocalDate?> = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
}
