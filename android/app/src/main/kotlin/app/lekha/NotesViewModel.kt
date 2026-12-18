package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.ai.AiFailure
import app.lekha.core.ai.AiResult
import app.lekha.core.diary.applyFixes
import app.lekha.core.diary.parseFixes
import app.lekha.core.notes.ActionItem
import app.lekha.core.notes.NotesParser
import app.lekha.core.notes.ParseQuality
import app.lekha.core.notes.PromptPresets
import app.lekha.core.notes.PromptStyle
import app.lekha.core.notes.PromptValues
import app.lekha.core.notes.marksInstruction
import app.lekha.core.notes.notesPrompts
import app.lekha.core.notes.parseDue
import app.lekha.core.notes.renderInstructions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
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
    var styles by mutableStateOf(PromptPresets.all)
        private set
    var style by mutableStateOf(PromptPresets.byId(null))
        private set
    private var transcript = ""
    private var marks = emptyList<Long>()

    /** The text to copy, in parts if the transcript is long. */
    var prompts by mutableStateOf(emptyList<String>())
        private set
    var saved by mutableStateOf<String?>(null)
        private set
    var draft by mutableStateOf<Draft?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    /** What the phone knows about this recording on the developer's Mac, if it was sent there. */
    var macJob by mutableStateOf<MacJob?>(null)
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
            macJob = null
        }
        meeting = next
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val text = Transcripts.text(getApplication(), recording)
                Triple(if (text.exists()) text.readText() else "", database.notes(next.id), database.styles())
            }
            marks = withContext(Dispatchers.IO) { database.bookmarks(next.id) }
            if (meeting?.id != next.id) return@launch
            // A job started before the screen was closed may still be running, or have finished.
            if (!busy && LocalSummaryService.status.value.meetingId == next.id) attachLocal(next)
            LocalSummaryService.takeResult(next.id)?.let { finishLocal(next, it) }
            transcript = applyFixes(loaded.first, parseFixes(settings.wordFixes))
            saved = loaded.second
            macJob = withContext(Dispatchers.IO) { database.macJob(next.id) }
            styles = loaded.third
            style =
                styles.firstOrNull { it.id == settings.styleId } ?: styles.first { it.id == PromptPresets.DEFAULT_ID }
            rebuildPrompts()
        }
    }

    fun selectStyle(chosen: PromptStyle) {
        style = chosen
        settings.styleId = chosen.id
        rebuildPrompts()
    }

    private fun instructions(current: Meeting): String {
        val values =
            PromptValues(current.title, current.date, current.minutes, settings.myNameList().firstOrNull().orEmpty())
        return listOf(renderInstructions(style.instructions, values), marksInstruction(marks))
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }

    private fun rebuildPrompts() {
        val current = meeting ?: return
        prompts = notesPrompts(instructions(current), transcript)
    }

    /** The whole prompt in one piece, for sharing to another app. */
    fun wholePrompt(): String {
        val current = meeting ?: return ""
        return notesPrompts(instructions(current), transcript, Int.MAX_VALUE).single()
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

    /** Send the transcript to a provider. Only ever called from the user's confirmation. */
    fun generate(provider: Provider) {
        val current = meeting ?: return
        if (busy || !settings.isReady(provider)) return
        busy = true
        error = null
        request = viewModelScope.launch {
            // One request, however long: the paste limit does not apply to the API.
            val result = requestNotes(settings, provider, wholePrompt())
            if (meeting?.id != current.id) return@launch
            busy = false
            when (result) {
                is AiResult.Success -> review(result.text, provider.id)
                is AiResult.Failure -> error = NotesError(message(result.reason), result.detail)
            }
        }
    }

    /** Write the notes with the model on this phone. No confirmation: nothing leaves the phone. */
    fun generateLocal() {
        val current = meeting ?: return
        if (busy || !LocalModel.installed(getApplication())) return
        LocalSummaryService.start(getApplication(), LocalJob(current.id, instructions(current), transcript))
        attachLocal(current)
    }

    fun cancelLocal() = LocalSummaryService.cancel(getApplication())

    private fun attachLocal(current: Meeting) {
        busy = true
        error = null
        request?.cancel()
        request = viewModelScope.launch {
            LocalSummaryService.finished.first { it?.meetingId == current.id }
            LocalSummaryService.takeResult(current.id)?.let { finishLocal(current, it) }
        }
    }

    private fun finishLocal(current: Meeting, result: LocalResult) {
        if (meeting?.id != current.id) return
        busy = false
        val text = result.text
        when {
            text != null -> review(text, "local")
            result.reason != "cancelled" -> error = NotesError(R.string.local_failed, result.reason)
        }
    }

    private fun review(text: String, source: String) {
        val current = meeting ?: return
        val notes = NotesParser(settings.myNameList()).parse(text, current.date)
        if (!style.producesTasks) {
            // Nothing to check: there are no tasks to add.
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    database.save(current.id, notes.raw, source, emptyList())
                    markMacReviewed(current.id)
                }
                SearchIndex.markStale()
                showMacReviewed()
                saved = notes.raw
                draft = null
                error = null
            }
            return
        }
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

    /** Open the notes the Mac wrote for review, like pasted ones. */
    fun reviewMac() {
        val job = macJob ?: return
        if (job.status != "ready" || job.notes.isBlank()) return
        review(job.notes, "mac")
    }

    /** The notes are in the diary now, so the copy kept for review can go. Call off the main thread. */
    private fun markMacReviewed(id: String) {
        if (database.macJob(id)?.status == "ready") database.setMacJob(id, "reviewed")
    }

    private fun showMacReviewed() {
        if (macJob?.status == "ready") macJob = MacJob("reviewed", "", "")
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
            withContext(Dispatchers.IO) {
                database.save(current.id, review.raw, review.source, items)
                markMacReviewed(current.id)
            }
            SearchIndex.markStale()
            showMacReviewed()
            saved = review.raw
            draft = null
            error = null
            onSaved()
        }
    }

    /**
     * Saves the notes and every to-do that is still ticked, in one step. If the notes are the
     * Mac's and have not been opened yet, they are opened first.
     */
    fun approveAll(onSaved: () -> Unit) {
        if (draft == null) reviewMac()
        if (draft != null) save(onSaved) else onSaved()
    }

    private fun message(reason: AiFailure) = when (reason) {
        AiFailure.BAD_KEY -> R.string.ai_bad_key
        AiFailure.BAD_REQUEST -> R.string.ai_bad_request
        AiFailure.UNKNOWN_MODEL -> R.string.ai_unknown_model
        AiFailure.RATE_LIMITED -> R.string.ai_rate_limited
        AiFailure.SERVER -> R.string.ai_server
        AiFailure.NETWORK -> R.string.ai_network
        AiFailure.NO_TEXT -> R.string.ai_no_text
        AiFailure.REFUSED -> R.string.ai_refused
        AiFailure.BAD_ADDRESS -> R.string.ai_bad_address
    }
}
