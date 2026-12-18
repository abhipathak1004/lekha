package app.lekha

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.lekha.core.ai.AiResult
import app.lekha.core.diary.parseSteps
import app.lekha.core.diary.stepsPrompt
import app.lekha.core.notes.Task
import app.lekha.core.today.buildToday
import app.lekha.core.today.nudgeMessage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val HEADING = DateTimeFormatter.ofPattern("EEEE d MMMM")
private val DUE = DateTimeFormatter.ofPattern("d MMM")
private const val SHOWN_DECISIONS = 3
private const val FOCUS_MINUTES = 25L

/**
 * Today: a few chosen tasks and nothing else competing for attention. Old tasks that
 * were never done wait in a calm "needs a decision" list instead of piling up in red.
 */
@Composable
fun TodayScreen(model: TasksViewModel, snackbar: SnackbarHostState, onAllTodos: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { model.reload() }
    val today = LocalDate.now()
    val plan = buildToday(model.tasks, today)
    var entry by rememberSaveable { mutableStateOf("") }
    var showAllDecisions by rememberSaveable { mutableStateOf(false) }
    var breaking by remember { mutableStateOf<Task?>(null) }

    fun say(message: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, action, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
    val enough = stringResource(R.string.that_is_enough)
    val dropped = stringResource(R.string.dropped)
    val undo = stringResource(R.string.undo)
    val focusStarted = stringResource(R.string.focus_started)
    val hourSet = stringResource(R.string.reminder_set_hour)
    val nudgeCopied = stringResource(R.string.nudge_copied)
    val addedSteps = stringResource(R.string.steps_added)

    fun pick(task: Task) {
        if (!model.pick(task)) say(enough)
    }

    breaking?.let { task ->
        BreakDownDialog(
            task = task,
            onClose = { breaking = null },
            onAdd = { steps ->
                steps.forEach(model::add)
                breaking = null
                say(addedSteps)
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.tab_today), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        today.format(HEADING),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onAllTodos) { Text(stringResource(R.string.all_todos)) }
            }
        }
        item { NotificationPermission() }
        item {
            fun add() {
                model.addForToday(entry)
                entry = ""
            }
            OutlinedTextField(
                value = entry,
                onValueChange = { entry = it },
                label = { Text(stringResource(R.string.something_for_today)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = {
                    TextButton(enabled = entry.isNotBlank(), onClick = ::add) { Text(stringResource(R.string.add)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Your few.
        item { Heading(stringResource(R.string.your_picks)) }
        if (plan.picks.isEmpty()) {
            item { Secondary(stringResource(R.string.no_picks)) }
        }
        items(plan.picks, key = { "pick-${it.id}" }) { task ->
            PickRow(
                task = task,
                onDone = { model.setDone(task, it) },
                onFocus = {
                    model.remindIn(task, FOCUS_MINUTES)
                    say(focusStarted)
                },
                onHour = {
                    model.remindIn(task, 60)
                    say(hourSet)
                },
                onBreakDown = { breaking = task },
                onNotToday = { model.unpick(task) },
                onTomorrow = { model.tomorrow(task) },
                onDrop = {
                    model.drop(task)
                    say(dropped, undo) { model.restore(task) }
                }
            )
        }
        if (!plan.canPickMore) {
            item { Secondary(enough) }
        } else if (plan.suggestions.isNotEmpty()) {
            item { Heading(stringResource(R.string.pick_from)) }
            items(plan.suggestions, key = { "suggest-${it.id}" }) { task ->
                SuggestionRow(task, onPick = { pick(task) })
            }
        }

        // What piled up.
        if (plan.decisions.isNotEmpty()) {
            item { HorizontalDivider(Modifier.padding(top = 8.dp)) }
            item {
                Heading(pluralStringResource(R.plurals.need_decision, plan.decisions.size, plan.decisions.size))
                Secondary(stringResource(R.string.decision_hint))
            }
            val shown = if (showAllDecisions) plan.decisions else plan.decisions.take(SHOWN_DECISIONS)
            items(shown, key = { "decide-${it.id}" }) { task ->
                DecisionRow(
                    task = task,
                    onToday = { model.doToday(task) },
                    onTomorrow = { model.tomorrow(task) },
                    onDrop = {
                        model.drop(task)
                        say(dropped, undo) { model.restore(task) }
                    }
                )
            }
            if (plan.decisions.size > SHOWN_DECISIONS && !showAllDecisions) {
                item {
                    TextButton(onClick = { showAllDecisions = true }) {
                        Text(stringResource(R.string.show_more))
                    }
                }
            }
        }

        // Waiting on others.
        if (plan.waiting.isNotEmpty()) {
            item { HorizontalDivider(Modifier.padding(top = 8.dp)) }
            item { Heading(stringResource(R.string.waiting_on)) }
            items(plan.waiting, key = { "wait-${it.id}" }) { task ->
                WaitingRow(
                    task = task,
                    onNudge = {
                        copyText(context, nudgeMessage(task.owner, task.text))
                        say(nudgeCopied)
                    },
                    onGotIt = { model.setDone(task, true) }
                )
            }
        }
    }
}

/** Small first steps for one task. Only the task's own words are sent, after you say yes. */
@Composable
private fun BreakDownDialog(task: Task, onAdd: (List<String>) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val provider = remember { settings.defaultProvider() }
    val scope = rememberCoroutineScope()
    var steps by remember { mutableStateOf<List<String>?>(null) }
    val chosen = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val take = { reply: String ->
        val found = parseSteps(reply)
        steps = found
        chosen.clear()
        chosen.addAll(found)
        failed = found.isEmpty()
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.break_down)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.text, style = MaterialTheme.typography.bodyLarge)
                val list = steps
                when {
                    provider == null && list == null -> {
                        Text(stringResource(R.string.break_down_app_hint))
                        AppHandoff(
                            prompt = stepsPrompt(task.text),
                            accept = { reply -> parseSteps(reply).isNotEmpty() },
                            onReply = take,
                            prominent = true
                        )
                    }

                    busy -> LinearProgressIndicator(Modifier.fillMaxWidth())

                    list != null -> list.forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = step in chosen,
                                onCheckedChange = { if (it) chosen.add(step) else chosen.remove(step) }
                            )
                            Text(step, modifier = Modifier.weight(1f))
                        }
                    }

                    else -> {
                        if (provider != null) {
                            Text(stringResource(R.string.break_down_hint, settings.host(provider)))
                        }
                        Text(stringResource(R.string.break_down_app_hint))
                        AppHandoff(
                            prompt = stepsPrompt(task.text),
                            accept = { reply -> parseSteps(reply).isNotEmpty() },
                            onReply = take,
                            prominent = false
                        )
                    }
                }
                if (failed) Warning(stringResource(R.string.ask_failed))
            }
        },
        confirmButton = {
            val list = steps
            if (provider != null && list == null) {
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            failed = false
                            when (val result = Assistant.steps(settings, provider, task.text)) {
                                is AiResult.Success -> parseSteps(result.text).also {
                                    steps = it
                                    chosen.addAll(it)
                                    failed = it.isEmpty()
                                }

                                is AiResult.Failure -> failed = true
                            }
                            busy = false
                        }
                    }
                ) { Text(stringResource(R.string.send)) }
            } else if (list != null) {
                Button(enabled = chosen.isNotEmpty(), onClick = { onAdd(list.filter { it in chosen }) }) {
                    Text(stringResource(R.string.add_steps))
                }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Secondary(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PickRow(
    task: Task,
    onDone: (Boolean) -> Unit,
    onFocus: () -> Unit,
    onHour: () -> Unit,
    onNotToday: () -> Unit,
    onTomorrow: () -> Unit,
    onBreakDown: () -> Unit,
    onDrop: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = task.done, onCheckedChange = onDone)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                task.text,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (task.done) TextDecoration.LineThrough else null
            )
            task.remindAt?.let {
                Secondary(stringResource(R.string.reminder_at, it.toLocalTime().withSecond(0).withNano(0).toString()))
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun item(label: Int, action: () -> Unit) = DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        menu = false
                        action()
                    }
                )
                item(R.string.break_down, onBreakDown)
                item(R.string.focus_25, onFocus)
                item(R.string.remind_hour, onHour)
                item(R.string.not_today, onNotToday)
                item(R.string.tomorrow, onTomorrow)
                item(R.string.drop, onDrop)
            }
        }
    }
}

@Composable
private fun SuggestionRow(task: Task, onPick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(task.text)
            task.due?.let { Secondary(stringResource(R.string.due_on, it.format(DUE))) }
        }
        OutlinedButton(onClick = onPick) { Text(stringResource(R.string.pick)) }
    }
}

@Composable
private fun DecisionRow(task: Task, onToday: () -> Unit, onTomorrow: () -> Unit, onDrop: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(task.text)
        val since = task.due ?: task.planDate
        if (since != null) Secondary(stringResource(R.string.since, since.format(DUE)))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onToday) { Text(stringResource(R.string.do_today)) }
            TextButton(onClick = onTomorrow) { Text(stringResource(R.string.tomorrow)) }
            TextButton(onClick = onDrop) { Text(stringResource(R.string.drop)) }
        }
    }
}

@Composable
private fun WaitingRow(task: Task, onNudge: () -> Unit, onGotIt: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(task.text)
        Secondary(task.owner.orEmpty())
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onNudge) { Text(stringResource(R.string.copy_nudge)) }
            TextButton(onClick = onGotIt) { Text(stringResource(R.string.got_it)) }
        }
    }
}

/** Reminders only work with notifications allowed, so ask once, plainly. */
@Composable
private fun NotificationPermission() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val wanted = settings.morningOn || settings.eveningOn
    var granted by remember { mutableStateOf(notificationsAllowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = notificationsAllowed(context)
        Reminders.reschedule(context)
    }
    if (wanted && !granted) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.allow_notifications), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.allow))
            }
        }
    }
}

private fun notificationsAllowed(context: Context) =
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Sherpa", text))
}
