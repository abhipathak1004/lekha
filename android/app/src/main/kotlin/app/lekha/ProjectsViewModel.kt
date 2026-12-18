package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.notes.NotesParser
import app.lekha.core.projects.BriefLine
import app.lekha.core.projects.MeetingFacts
import app.lekha.core.projects.ProjectNumbers
import app.lekha.core.projects.prepBrief
import app.lekha.core.projects.projectNumbers
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One project's card: its numbers and the lines to read before the next call. */
data class ProjectCard(val project: Project, val numbers: ProjectNumbers, val brief: List<BriefLine>)

/** A decision or an open question from this week, with the meeting it came from. */
data class WeekItem(val meetingId: String, val date: LocalDate, val text: String, val isQuestion: Boolean)

/** What the Learn tab shows. Everything here is counted or quoted from the user's own notes. */
data class LearnState(
    val meetings: Int = 0,
    val minutes: Long = 0,
    val todosDone: Int = 0,
    val marked: Int = 0,
    val items: List<WeekItem> = emptyList(),
    /** The open question to think through today, if any. */
    val focus: WeekItem? = null
)

class ProjectsViewModel(application: Application) : AndroidViewModel(application) {
    private val database = Database.get(application)
    private val settings = Settings(application)

    var cards by mutableStateOf(emptyList<ProjectCard>())
        private set
    var projects by mutableStateOf(emptyList<Project>())
        private set

    /** Meeting id to project id. */
    var filing by mutableStateOf(emptyMap<String, Long>())
        private set
    var learn by mutableStateOf(LearnState())
        private set
    var learnDoneToday by mutableStateOf(settings.learnDoneDay == LocalDate.now().toString())
        private set

    fun reload(minutesByMeeting: Map<String, Long> = emptyMap()) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { load(minutesByMeeting) }
            projects = loaded.first
            filing = loaded.second
            cards = loaded.third
            learn = loaded.fourth
            learnDoneToday = settings.learnDoneDay == LocalDate.now().toString()
        }
    }

    fun addProject(name: String, then: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { database.addProject(name) }
            reload()
            then(id)
        }
    }

    fun deleteProject(id: Long) {
        if (settings.currentProject == id) settings.currentProject = -1L
        viewModelScope.launch {
            withContext(Dispatchers.IO) { database.deleteProject(id) }
            reload()
        }
    }

    fun file(meetingId: String, projectId: Long?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                database.setProject(meetingId, projectId)
                sendContextIfPending(meetingId)
            }
            reload()
        }
    }

    /** Saves what the user wrote about a project, and passes it on for recordings the Mac has not finished. */
    fun setContext(projectId: Long, text: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                database.setProjectContext(projectId, text)
                database.meetingsOf(projectId).forEach { sendContextIfPending(it) }
            }
            reload()
        }
    }

    /** Only recordings still on their way to the Mac or being worked on there can use the background. */
    private fun sendContextIfPending(meetingId: String) {
        val status = database.macJob(meetingId)?.status
        if (status == "sending" || status == "on_mac") MacSync.sendContext(getApplication(), meetingId)
    }

    fun markLearnDone(done: Boolean) {
        settings.learnDoneDay = if (done) LocalDate.now().toString() else ""
        learnDoneToday = done
    }

    private data class Loaded<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun facts(notes: List<Pair<String, String>>): Map<String, MeetingFacts> {
        val parser = NotesParser(settings.myNameList())
        return notes.mapNotNull { (id, markdown) ->
            val date = try {
                LocalDate.parse(id.take(DATE_CHARS))
            } catch (_: DateTimeException) {
                return@mapNotNull null
            }
            val parsed = parser.parse(markdown, date)
            id to MeetingFacts(id, date, parsed.decisions, parsed.openQuestions)
        }.toMap()
    }

    private fun load(
        minutesByMeeting: Map<String, Long>
    ): Loaded<List<Project>, Map<String, Long>, List<ProjectCard>, LearnState> {
        val today = LocalDate.now()
        val projects = database.projects()
        val filing = database.projectOfMeetings()
        val facts = facts(database.allNotes())
        val tasks = database.tasks()
        val cards = projects.map { project ->
            val ids = filing.filterValues { it == project.id }.keys
            val own = facts.filterKeys { it in ids }.values.toList()
            val ownTasks = tasks.filter { it.meetingId in ids }
            ProjectCard(
                project,
                projectNumbers(own, ownTasks, today).copy(
                    // Count recordings too, not only the ones that have notes.
                    meetings = maxOf(ids.size, own.size)
                ),
                prepBrief(own, ownTasks)
            )
        }
        val weekStart = today.minusDays(WEEK_DAYS)
        val thisWeek = facts.values.filter { it.date > weekStart }.sortedByDescending { it.date }
        val items = thisWeek.flatMap { fact ->
            fact.decisions.map { WeekItem(fact.meetingId, fact.date, it, false) } +
                fact.openQuestions.map { WeekItem(fact.meetingId, fact.date, it, true) }
        }
        val recent = minutesByMeeting.filterKeys { id ->
            runCatching { LocalDate.parse(id.take(DATE_CHARS)) > weekStart }.getOrDefault(false)
        }
        val since = LocalDateTime.now().minusDays(WEEK_DAYS)
        val learn = LearnState(
            meetings = recent.size,
            minutes = recent.values.sum(),
            todosDone = tasks.count { it.doneAt != null && it.doneAt!! > since },
            marked = database.bookmarkCountSince(since),
            items = items.take(MAX_WEEK_ITEMS),
            focus = items.firstOrNull { it.isQuestion }
        )
        return Loaded(projects, filing, cards, learn)
    }

    private companion object {
        const val DATE_CHARS = 10
        const val WEEK_DAYS = 7L
        const val MAX_WEEK_ITEMS = 8
    }
}
