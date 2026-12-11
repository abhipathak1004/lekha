package app.lekha.core.notes

/** A position in a recording as `mm:ss`, or `h:mm:ss` from the first hour. */
fun formatClock(seconds: Long): String {
    val total = seconds.coerceAtLeast(0)
    val (hours, minutes, rest) = Triple(total / 3600, total / 60 % 60, total % 60)
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%02d:%02d".format(total / 60, rest)
}

/** Read the `[mm:ss]` that starts a transcript passage; minutes may exceed 59. */
fun parseClock(text: String): Long? {
    val (minutes, seconds) = text.trim().split(':').takeIf { it.size == 2 }?.map { it.toLongOrNull() ?: return null }
        ?: return null
    return minutes * 60 + seconds
}

/** Whether any mark falls within a passage that runs from [start] to [end] (open-ended if null). */
fun isMarked(start: Long, end: Long?, marks: List<Long>): Boolean =
    marks.any { it >= start && (end == null || it < end) }

/** Tells the assistant which moments the user marked as important. Empty if none. */
fun marksInstruction(marks: List<Long>): String {
    if (marks.isEmpty()) return ""
    val times = marks.sorted().joinToString(", ") { formatClock(it) }
    return "While listening, I marked these moments as important (time into the recording): $times. " +
        "The transcript's timestamps are in square brackets. Give extra attention to what is said around " +
        "those moments and make sure the notes cover them."
}
