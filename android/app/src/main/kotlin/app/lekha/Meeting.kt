package app.lekha

import app.lekha.core.Wav
import java.io.File
import java.time.DateTimeException
import java.time.LocalDate

/** What the notes screen needs to know about a recording. */
data class Meeting(val id: String, val date: LocalDate, val title: String, val minutes: Long) {
    companion object {
        /** Recordings are named `yyyy-MM-dd_HHmmss`. */
        fun of(recording: File): Meeting {
            val id = recording.nameWithoutExtension
            val date = try {
                LocalDate.parse(id.take(10))
            } catch (_: DateTimeException) {
                LocalDate.now()
            }
            val time = id.drop(11).take(4)
            val title = if (time.length == 4) "Meeting at ${time.take(2)}:${time.drop(2)}" else "Meeting"
            return Meeting(id, date, title, (Wav.durationSeconds(recording) + 30) / 60)
        }
    }
}
