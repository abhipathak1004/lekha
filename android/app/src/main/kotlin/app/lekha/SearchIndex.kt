package app.lekha

import android.content.Context
import app.lekha.core.diary.Passage
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One searchable list of everything written: each line of each transcript, saved
 * notes, journal entries and tasks. It is rebuilt from the real data when something
 * has changed, so it can never be wrong for long.
 */
object SearchIndex {
    private val stale = AtomicBoolean(true)

    /** Call whenever a transcript, note, task or journal entry changes. */
    fun markStale() = stale.set(true)

    suspend fun refreshIfNeeded(context: Context) {
        if (stale.compareAndSet(true, false)) rebuild(context)
    }

    suspend fun rebuild(context: Context) = withContext(Dispatchers.IO) {
        val database = Database.get(context)
        val entries = mutableListOf<Passage>()
        for (file in Recordings.list(context, RecordingService.status.value.file)) {
            val transcript = Transcripts.text(context, file)
            if (!transcript.exists()) continue
            for (line in transcript.readLines().filter { it.isNotBlank() }) {
                val clock = line.substringAfter('[', "").substringBefore(']', "")
                val seconds = app.lekha.core.notes.parseClock(clock) ?: 0
                entries += Passage("transcript", "${file.nameWithoutExtension}|$seconds", line.substringAfter("] "))
            }
        }
        database.allNotes().forEach { (meeting, markdown) -> entries += Passage("notes", meeting, markdown) }
        database.journalDays().forEach { day -> entries += Passage("journal", day.toString(), database.journal(day)) }
        database.tasks().filter { !it.dropped }.forEach { entries += Passage("task", it.id.toString(), it.text) }
        database.replaceSearchIndex(entries)
    }
}
