package app.lekha

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.lekha.core.notes.Task
import app.lekha.core.notes.TaskGroup
import app.lekha.core.notes.groupTasks
import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun TasksScreen(model: TasksViewModel) {
    var entry by rememberSaveable { mutableStateOf("") }
    var onlyMine by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Task?>(null) }
    LaunchedEffect(Unit) { model.reload() }
    val shown = model.tasks.filter { !onlyMine || it.isMine }
    val groups = groupTasks(shown, LocalDate.now())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Text(stringResource(R.string.tab_tasks), style = MaterialTheme.typography.headlineMedium) }
        item {
            fun add() {
                model.add(entry)
                entry = ""
            }
            OutlinedTextField(
                value = entry,
                onValueChange = { entry = it },
                label = { Text(stringResource(R.string.new_task)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = {
                    TextButton(enabled = entry.isNotBlank(), onClick = ::add) { Text(stringResource(R.string.add)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            FilterChip(
                selected = onlyMine,
                onClick = { onlyMine = !onlyMine },
                label = { Text(stringResource(R.string.only_mine)) }
            )
        }
        if (shown.isEmpty()) {
            item { EmptyState(stringResource(R.string.no_tasks), stringResource(R.string.no_tasks_hint)) }
        }
        groups.forEach { (group, tasks) ->
            item(key = group.name) {
                Text(stringResource(title(group)), style = MaterialTheme.typography.titleMedium)
            }
            items(tasks, key = Task::id) { task ->
                TaskRow(
                    task = task,
                    showMeeting = true,
                    onDone = { model.setDone(task, it) },
                    onDelete = { deleting = task }
                )
            }
        }
    }

    deleting?.let { task ->
        Confirm(
            title = stringResource(R.string.delete_task_title),
            body = task.text,
            confirm = stringResource(R.string.delete),
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                model.delete(task)
            }
        )
    }
}

@Composable
fun TaskRow(task: Task, showMeeting: Boolean, onDone: (Boolean) -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = task.done, onCheckedChange = onDone)
        Column(modifier = Modifier.weight(1f)) {
            Text(task.text, textDecoration = if (task.done) TextDecoration.LineThrough else null)
            val details = listOfNotNull(
                task.owner,
                task.due?.let { stringResource(R.string.due_on, it.format(DAY)) },
                task.meetingId?.takeIf { showMeeting }?.let { stringResource(R.string.from_meeting, day(it.take(10))) }
            )
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = {
                        menu = false
                        onDelete()
                    }
                )
            }
        }
    }
}

private val DAY = DateTimeFormatter.ofPattern("d MMM")

/** "2026-12-08" as "8 Dec"; anything else unchanged. */
private fun day(iso: String): String = try {
    LocalDate.parse(iso).format(DAY)
} catch (_: DateTimeException) {
    iso
}

private fun title(group: TaskGroup) = when (group) {
    TaskGroup.OVERDUE -> R.string.group_overdue
    TaskGroup.TODAY -> R.string.group_today
    TaskGroup.UPCOMING -> R.string.group_upcoming
    TaskGroup.NO_DATE -> R.string.group_no_date
    TaskGroup.DONE -> R.string.group_done
}
