package app.lekha

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lekha.core.ai.AiResult
import app.lekha.core.diary.Passage
import app.lekha.core.diary.allWords
import app.lekha.core.diary.monthGrid
import app.lekha.core.diary.weeklyReview
import app.lekha.core.notes.formatClock
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MONTH_TITLE = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_TITLE = DateTimeFormatter.ofPattern("EEEE d MMMM")

/** The diary: a calendar of meetings, a journal for each day, search, and questions about your meetings. */
@Composable
fun DiaryScreen(
    library: LibraryViewModel,
    tasks: TasksViewModel,
    onOpen: (File, MeetingTab) -> Unit,
    onToday: () -> Unit
) {
    val context = LocalContext.current
    val database = remember { Database.get(context) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selected by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Passage>()) }
    var journalDays by remember { mutableStateOf(emptySet<LocalDate>()) }
    var showReview by rememberSaveable { mutableStateOf(false) }
    var showAsk by rememberSaveable { mutableStateOf(false) }
    val shownMonth = YearMonth.parse(month)
    val day = LocalDate.parse(selected)

    LaunchedEffect(Unit) {
        tasks.reload()
        journalDays = withContext(Dispatchers.IO) { database.journalDays() }
    }
    LaunchedEffect(query) {
        val words = allWords(query)
        if (words == null || query.trim().length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        results = withContext(Dispatchers.IO) {
            SearchIndex.refreshIfNeeded(context)
            database.search(words, 40)
        }
    }

    fun open(passage: Passage) {
        val id = passage.ref.substringBefore('|')
        when (passage.kind) {
            "transcript" -> library.meetings.firstOrNull {
                it.file.nameWithoutExtension == id
            }?.let { onOpen(it.file, MeetingTab.TRANSCRIPT) }

            "notes" -> library.meetings.firstOrNull {
                it.file.nameWithoutExtension == id
            }?.let { onOpen(it.file, MeetingTab.NOTES) }

            "journal" -> {
                query = ""
                selected = passage.ref
                month = YearMonth.from(LocalDate.parse(passage.ref)).toString()
            }

            else -> onToday()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Text(stringResource(R.string.tab_diary), style = MaterialTheme.typography.headlineMedium) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search_everything)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showAsk = true }) { Text(stringResource(R.string.ask_meetings)) }
                OutlinedButton(onClick = { showReview = true }) { Text(stringResource(R.string.weekly_review)) }
            }
        }

        if (query.isNotBlank()) {
            if (results.isEmpty()) {
                item {
                    Text(stringResource(R.string.nothing_found), style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(results) { hit ->
                Column(modifier = Modifier.fillMaxWidth().clickable { open(hit) }.padding(vertical = 8.dp)) {
                    Text(
                        kindLabel(hit),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(hit.text, style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
            }
            return@LazyColumn
        }

        item {
            MonthHeader(
                title = shownMonth.format(MONTH_TITLE),
                onPrevious = { month = shownMonth.minusMonths(1).toString() },
                onNext = { month = shownMonth.plusMonths(1).toString() }
            )
        }
        item {
            val marked = library.meetings.map { it.day }.toSet() + journalDays
            Calendar(shownMonth, day, marked, onPick = { selected = it.toString() })
        }
        item { HorizontalDivider(Modifier.padding(top = 8.dp)) }
        item { Text(day.format(DAY_TITLE), style = MaterialTheme.typography.titleMedium) }

        val meetings = library.meetings.filter { it.day == day }
        if (meetings.isEmpty()) {
            item {
                Text(stringResource(R.string.no_meetings_day), style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(meetings, key = { it.file.name }) { meeting ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    onOpen(meeting.file, MeetingTab.TRANSCRIPT)
                }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(meeting.title)
                    Text(
                        DateUtils.formatElapsedTime(meeting.seconds),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val done = tasks.tasks.filter { it.doneAt?.toLocalDate() == day }
        if (done.isNotEmpty()) {
            item { Text(stringResource(R.string.finished_that_day), style = MaterialTheme.typography.titleSmall) }
            items(done, key = {
                "done-${it.id}"
            }) { Text("✓  ${it.text}", style = MaterialTheme.typography.bodyMedium) }
        }
        item { Journal(day, database) { journalDays = journalDays + day } }
    }

    if (showReview) {
        val review = remember(tasks.tasks, library.meetings) {
            weeklyReview(tasks.tasks, library.meetings.map { it.day }, LocalDate.now())
        }
        AlertDialog(
            onDismissRequest = { showReview = false },
            title = { Text(stringResource(R.string.weekly_review)) },
            text = { Text(review.text(), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(
                    onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Sherpa", review.text()))
                        showReview = false
                    }
                ) { Text(stringResource(R.string.copy_summary)) }
            },
            dismissButton = { TextButton(onClick = { showReview = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (showAsk) AskDialog(onClose = { showAsk = false })
}

@Composable
private fun kindLabel(hit: Passage): String {
    val date = runCatching {
        LocalDate.parse(hit.ref.take(10)).format(DateTimeFormatter.ofPattern("d MMM"))
    }.getOrDefault("")
    return when (hit.kind) {
        "transcript" -> stringResource(
            R.string.hit_transcript,
            date,
            formatClock(hit.ref.substringAfter('|').toLongOrNull() ?: 0)
        )

        "notes" -> stringResource(R.string.hit_notes, date)

        "journal" -> stringResource(R.string.hit_journal, date)

        else -> stringResource(R.string.hit_task)
    }
}

@Composable
private fun MonthHeader(title: String, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious) {
            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.previous_month))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onNext) {
            Icon(painterResource(R.drawable.ic_arrow_forward), stringResource(R.string.next_month))
        }
    }
}

@Composable
private fun Calendar(month: YearMonth, selected: LocalDate, marked: Set<LocalDate>, onPick: (LocalDate) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val first = WeekFields.of(locale).firstDayOfWeek
    val today = LocalDate.now()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            (0..6).map { first.plus(it.toLong()) }.forEach { weekday ->
                Text(
                    weekday.getDisplayName(TextStyle.NARROW, locale),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        monthGrid(month, first).forEach { week ->
            Row {
                week.forEach { date ->
                    Box(
                        modifier = Modifier.weight(1f).aspectRatio(1f).padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (date != null) {
                            val isSelected = date == selected
                            val colors = MaterialTheme.colorScheme
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(if (isSelected) colors.primaryContainer else colors.surface)
                                    .border(
                                        if (date ==
                                            today
                                        ) {
                                            BorderStroke(1.dp, colors.primary)
                                        } else {
                                            BorderStroke(0.dp, colors.surface)
                                        },
                                        CircleShape
                                    )
                                    .clickable { onPick(date) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium)
                                Box(
                                    Modifier.size(5.dp).clip(CircleShape)
                                        .background(if (date in marked) colors.primary else colors.surface)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A free-form note for the day, saved as you type. */
@Composable
private fun Journal(day: LocalDate, database: Database, onSaved: () -> Unit) {
    var text by remember(day) { mutableStateOf("") }
    var loaded by remember(day) { mutableStateOf(false) }
    LaunchedEffect(day) {
        text = withContext(Dispatchers.IO) { database.journal(day) }
        loaded = true
    }
    LaunchedEffect(text, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(600)
        withContext(Dispatchers.IO) { database.saveJournal(day, text) }
        SearchIndex.markStale()
        if (text.isNotBlank()) onSaved()
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.journal)) },
        supportingText = { Text(stringResource(R.string.journal_hint)) },
        minLines = 4,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Ask a question about your meetings. The excerpts that match are sent only after you confirm. */
@Composable
private fun AskDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val provider = remember { settings.defaultProvider() }
    val scope = rememberCoroutineScope()
    var question by rememberSaveable { mutableStateOf("") }
    var excerpts by remember { mutableStateOf<List<Excerpt>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<AiResult?>(null) }
    var confirm by remember { mutableStateOf(false) }
    // With no key, the question goes to the Claude or Gemini app instead.
    var handoff by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.ask_meetings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                run {
                    OutlinedTextField(
                        value = question,
                        onValueChange = {
                            question = it
                            excerpts = null
                            answer = null
                            handoff = null
                        },
                        label = { Text(stringResource(R.string.your_question)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.ask_hint), style = MaterialTheme.typography.bodySmall)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    when (val result = answer) {
                        is AiResult.Success -> {
                            Text(result.text, style = MaterialTheme.typography.bodyMedium)
                            excerpts?.forEachIndexed { index, e ->
                                Text(
                                    "[${index + 1}] ${e.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        is AiResult.Failure -> Warning(stringResource(R.string.ask_failed))

                        null -> excerpts?.takeIf { it.isEmpty() }?.let { Text(stringResource(R.string.nothing_found)) }
                    }
                    handoff?.takeIf { answer == null }?.let {
                        AppHandoff(
                            prompt = it,
                            accept = { reply -> reply.isNotBlank() },
                            onReply = { reply -> answer = AiResult.Success(reply.trim()) },
                            prominent = true
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = question.isNotBlank() && !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        val found = Assistant.excerpts(context, question)
                        excerpts = found
                        busy = false
                        if (found.isNotEmpty()) {
                            if (provider != null) confirm = true else handoff = Assistant.answerPrompt(question, found)
                        }
                    }
                }
            ) { Text(stringResource(R.string.ask)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )

    if (confirm && provider != null) {
        val found = excerpts.orEmpty()
        Confirm(
            title = stringResource(R.string.send_title),
            body = pluralStringResource(
                R.plurals.ask_send_body,
                found.size,
                found.size,
                settings.host(provider),
                settings.model(provider)
            ),
            confirm = stringResource(R.string.send),
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                scope.launch {
                    busy = true
                    answer = Assistant.ask(settings, provider, question, found)
                    busy = false
                }
            }
        )
    }
}
