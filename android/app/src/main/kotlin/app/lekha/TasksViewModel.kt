package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.notes.Task
import app.lekha.core.today.MAX_PICKS
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TasksViewModel(application: Application) : AndroidViewModel(application) {
    private val database = Database.get(application)

    var tasks by mutableStateOf(emptyList<Task>())
        private set

    fun reload() = change {}

    fun add(text: String) {
        if (text.isNotBlank()) change { database.add(text) }
    }

    /** Add a task and pick it for today, if there is room. */
    fun addForToday(text: String) {
        if (text.isBlank()) return
        val room = picksToday() < MAX_PICKS
        change { database.add(text, plan = LocalDate.now().takeIf { room }) }
    }

    fun setDone(task: Task, done: Boolean) = change { database.setDone(task.id, done) }

    fun delete(task: Task) = change { database.delete(task.id) }

    /** Choose a task as one of today's few. Returns false if three are already chosen. */
    fun pick(task: Task): Boolean {
        if (picksToday() >= MAX_PICKS) return false
        change { database.setPlan(task.id, LocalDate.now()) }
        return true
    }

    fun unpick(task: Task) = change { database.setPlan(task.id, null) }

    /** "Do today" for a task that needs a decision: due today, and picked if there is room. */
    fun doToday(task: Task) {
        val room = picksToday() < MAX_PICKS
        change {
            database.setDue(task.id, LocalDate.now())
            database.setPlan(task.id, LocalDate.now().takeIf { room })
        }
    }

    fun tomorrow(task: Task) = change {
        database.setDue(task.id, LocalDate.now().plusDays(1))
        database.setPlan(task.id, null)
    }

    fun drop(task: Task) = change { database.setDropped(task.id, true) }

    fun restore(task: Task) = change { database.setDropped(task.id, false) }

    /** A reminder after [minutes], which is also how a focus period ends. */
    fun remindIn(task: Task, minutes: Long) =
        change { database.setRemind(task.id, LocalDateTime.now().plusMinutes(minutes)) }

    private fun picksToday(): Int = tasks.count { it.planDate == LocalDate.now() && !it.done && !it.dropped }

    private fun change(block: () -> Unit) {
        viewModelScope.launch {
            tasks = withContext(Dispatchers.IO) {
                block()
                Reminders.reschedule(getApplication())
                SearchIndex.markStale()
                Widgets.update(getApplication())
                database.tasks()
            }
        }
    }
}
