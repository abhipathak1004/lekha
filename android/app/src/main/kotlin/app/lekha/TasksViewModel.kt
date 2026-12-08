package app.lekha

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lekha.core.notes.Task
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

    fun setDone(task: Task, done: Boolean) = change { database.setDone(task.id, done) }

    fun delete(task: Task) = change { database.delete(task.id) }

    private fun change(block: () -> Unit) {
        viewModelScope.launch {
            tasks = withContext(Dispatchers.IO) {
                block()
                database.tasks()
            }
        }
    }
}
