package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.Wav
import java.io.File
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

/** What the list and the meeting page show about one recording. */
data class MeetingSummary(
    val file: File,
    val title: String,
    val date: String,
    val day: java.time.LocalDate,
    val seconds: Long,
    val hasTranscript: Boolean,
    val hasNotes: Boolean,
    val openTasks: Int,
    val totalTasks: Int
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = Database.get(application)
    private var loading: Job? = null

    var meetings by mutableStateOf(emptyList<MeetingSummary>())
        private set

    /** Re-read the folder and database. [active] is the file being recorded. */
    fun reload(active: File?) = change(active) {}

    fun rename(file: File, title: String, active: File?) =
        change(active) { database.rename(file.nameWithoutExtension, title) }

    /** Removes the audio and transcript. Notes and tasks are kept. */
    fun delete(file: File, active: File?) = change(active) {
        file.delete()
        Transcripts.delete(getApplication(), file)
    }

    private fun change(active: File?, block: () -> Unit) {
        val earlier = loading
        loading = viewModelScope.launch {
            earlier?.join()
            meetings = withContext(Dispatchers.IO) {
                block()
                load(active)
            }
        }
    }

    private fun load(active: File?): List<MeetingSummary> {
        val context = getApplication<Application>()
        val titles = database.titles()
        val noted = database.meetingsWithNotes()
        val tasks = database.tasks().groupBy { it.meetingId }
        return Recordings.list(context, active).map { file ->
            val meeting = Meeting.of(file)
            val own = tasks[meeting.id].orEmpty()
            MeetingSummary(
                file = file,
                title = titles[meeting.id] ?: meeting.title,
                date = meeting.date.format(DAY),
                day = meeting.date,
                seconds = Wav.durationSeconds(file),
                hasTranscript = Transcripts.text(context, file).exists(),
                hasNotes = meeting.id in noted,
                openTasks = own.count { !it.done },
                totalTasks = own.size
            )
        }
    }
}
