package app.lekha.core.notes

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** The due date, and the text to show if it could not be turned into a date. */
data class Due(val date: LocalDate?, val unparsed: String?)

private val NO_DATE = setOf("", "none", "unknown", "n/a", "na", "tbd", "-", "<yyyy-mm-dd or none>")
private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
private val LEADING_WORDS = Regex("""^(?:(?:due|by|on|before|this|next(?!\s+week))\s+)+""")

private val WEEKDAYS: Map<String, DayOfWeek> =
    DayOfWeek.entries.flatMap { day ->
        val name = day.name.lowercase()
        listOf(name to day, name.take(3) to day)
    }.toMap() + mapOf("tues" to DayOfWeek.TUESDAY, "thurs" to DayOfWeek.THURSDAY)

/** Read a due date written as a date or a phrase, relative to the meeting. */
fun parseDue(text: String, meetingDate: LocalDate): Due {
    val cleaned = text.trim().trimEnd('.', ',', ';')
    val lower = cleaned.lowercase()
    if (lower in NO_DATE) return Due(null, null)

    ISO_DATE.find(lower)?.let {
        return try {
            Due(LocalDate.parse(it.value), null)
        } catch (_: DateTimeException) {
            Due(null, cleaned)
        }
    }

    val phrase = lower.replace(LEADING_WORDS, "")
    val date = when (phrase) {
        "today", "eod", "end of day" -> meetingDate
        "tomorrow" -> meetingDate.plusDays(1)
        "day after tomorrow" -> meetingDate.plusDays(2)
        "next week" -> meetingDate.plusWeeks(1)
        else -> WEEKDAYS[phrase]?.let { meetingDate.with(TemporalAdjusters.next(it)) }
    }
    return Due(date, if (date == null) cleaned else null)
}
