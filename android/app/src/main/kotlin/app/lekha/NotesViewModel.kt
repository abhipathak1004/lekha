package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.gemini.GeminiFailure
import app.lekha.core.gemini.GeminiResult
import app.lekha.core.notes.ActionItem
import app.lekha.core.notes.NotesParser
import app.lekha.core.notes.ParseQuality
import app.lekha.core.notes.notesPrompts
import app.lekha.core.notes.parseDue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One action item while the user is checking it. */
class DraftItem(task: String, owner: String, due: String, mine: Boolean, val done: Boolean) {
    var include by mutableStateOf(true)
    var task by mutableStateOf(task)
    var owner by mutableStateOf(owner)
    var due by mutableStateOf(due)
    var mine by mutableStateOf(mine)
}

/** Notes waiting for review. Nothing is saved until the user confirms. */
class Draft(val raw: String, val source: String, val quality: ParseQuality, items: List<DraftItem>) {
    val items = mutableStateListOf<DraftItem>().apply { addAll(items) }
}

/** Why the last step failed, as a string resource plus Google's wording if any. */
data class NotesError(val message: Int, val detail: String = "")

/** Survives rotation, so a reply or a review is not lost. */
class NotesViewModel(application: Application) : AndroidViewModel(application) {
    private val database = Database.get(application)
    private val settings = Settings(application)
    private var request: Job? = null

    var meeting by mutableStateOf<Meeting?>(null)
        private set
    var prompts by mutableStateOf(emptyList<String>())
        private set
    var saved by mutableStateOf<String?>(null)
        private set
    var draft by mutableStateOf<Draft?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<NotesError?>(null)
        private set

    /**
     * Show a meeting's notes. Re-reads the transcript every time, since it may have
     * been made again; an unsaved review of the same meeting is kept.
     */
    fun open(recording: File) {
        val plain = Meeting.of(recording)
        val next = plain.copy(title = database.titles()[plain.id] ?: plain.title)
        if (next.id != meeting?.id) {
            request?.cancel()
            draft = null
            error = null
            busy = false
            prompts = emptyList()
            saved = null
        }
        meeting = next
        viewModelScope.launch {
            val (transcript, notes) = withContext(Dispatchers.IO) {
                val text = Transcripts.text(getApplication(), recording)
                (if (text.exists()) text.readText() else "") to database.notes(next.id)
            }
            if (meeting?.id != next.id) return@launch
            saved = notes
            prompts = notesPrompts(next.title, next.date, next.minutes, transcript)
        }
    }

    /** Read a reply pasted from an assistant. */
    fun paste(text: String) {
        error = when {
            text.isBlank() -> NotesError(R.string.clipboard_empty)
            "--- TRANSCRIPT ---" in text -> NotesError(R.string.clipboard_is_prompt)
            else -> null
        }
        if (error == null) review(text, "pasted")
    }

    /** Send the transcript to Gemini. Only ever called from the user's confirmation. */
    fun generate(transcript: File) {
        val current = meeting ?: return
        if (busy) return
        val key = settings.apiKey() ?: return
        val model = settings.model
        busy = true
        error = null
        request = viewModelScope.launch {
            // One request, however long: the paste limit does not apply to the API.
            val prompt = withContext(Dispatchers.IO) {
                notesPrompts(current.title, current.date, current.minutes, transcript.readText(), Int.MAX_VALUE)
            }.single()
            val result = requestNotes(key, model, prompt)
            if (meeting?.id != current.id) return@launch
            busy = false
            when (result) {
                is GeminiResult.Success -> review(result.text, "gemini")
                is GeminiResult.Failure -> error = NotesError(message(result.reason), result.detail)
            }
        }
    }

    private fun review(text: String, source: String) {
        val current = meeting ?: return
        val notes = NotesParser(settings.myNameList()).parse(text, current.date)
        val items = notes.actionItems.map {
            DraftItem(it.task, it.owner.orEmpty(), it.due?.toString() ?: it.dueText.orEmpty(), it.isMine, it.done)
        }
        draft = Draft(notes.raw, source, notes.quality, items)
    }

    fun addItem() {
        draft?.items?.add(DraftItem("", "", "", mine = true, done = false))
    }

    fun discard() {
        draft = null
        error = null
    }

    fun save(onSaved: () -> Unit) {
        val current = meeting ?: return
        val review = draft ?: return
        val items = review.items.filter { it.include && it.task.isNotBlank() }.map {
            val due = parseDue(it.due, current.date)
            if (due.unparsed != null) {
                error = NotesError(R.string.bad_date, due.unparsed.orEmpty())
                return
            }
            ActionItem(it.task, it.owner.trim().ifEmpty { null }, it.mine, due.date, null, it.done)
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { database.save(current.id, review.raw, review.source, items) }
            saved = review.raw
            draft = null
            error = null
            onSaved()
        }
    }

    private fun message(reason: GeminiFailure) = when (reason) {
        GeminiFailure.BAD_KEY -> R.string.gemini_bad_key
        GeminiFailure.BAD_REQUEST -> R.string.gemini_bad_request
        GeminiFailure.UNKNOWN_MODEL -> R.string.gemini_unknown_model
        GeminiFailure.RATE_LIMITED -> R.string.gemini_rate_limited
        GeminiFailure.SERVER -> R.string.gemini_server
        GeminiFailure.NETWORK -> R.string.gemini_network
        GeminiFailure.NO_TEXT -> R.string.gemini_no_text
    }
}
