package app.lekha

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lekha.core.diary.applyFixes
import app.lekha.core.diary.parseFixes
import app.lekha.core.lang.romanize
import app.lekha.core.notes.formatClock
import app.lekha.core.notes.isMarked
import app.lekha.core.notes.parseClock
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MeetingTab(val title: Int) {
    TRANSCRIPT(R.string.view_transcript),
    NOTES(R.string.notes),
    TASKS(R.string.tasks)
}

private enum class Ask { NOTHING, RENAME, DELETE, PROJECT, NEW_PROJECT }

/** One meeting: its transcript, notes and tasks. Rarer actions sit in the menu. */
@Composable
fun MeetingScreen(
    meeting: MeetingSummary,
    tab: MeetingTab,
    onTab: (MeetingTab) -> Unit,
    library: LibraryViewModel,
    notes: NotesViewModel,
    tasks: TasksViewModel,
    projects: ProjectsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val recording by RecordingService.status.collectAsStateWithLifecycle()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    val busy = transcription.file == meeting.file
    val canTranscribe = !recording.recording && !transcription.running && SpeechModel.installed(context)
    var menu by remember { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(Ask.NOTHING) }
    val saveCopy = rememberSaveCopy()
    LaunchedEffect(Unit) { projects.reload() }
    val meetingId = meeting.file.nameWithoutExtension
    val projectId = projects.filing[meetingId]
    val projectName = projects.projects.firstOrNull { it.id == projectId }?.name

    fun transcribe() {
        Transcripts.delete(context, meeting.file)
        TranscriptionService.start(context, meeting.file)
        onTab(MeetingTab.TRANSCRIPT)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
            }
            Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(meeting.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull(
                        meeting.date,
                        DateUtils.formatElapsedTime(meeting.seconds),
                        projectName
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                fun choose(action: () -> Unit): () -> Unit = {
                    menu = false
                    action()
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename)) },
                    onClick = choose { ask = Ask.RENAME }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.file_under)) },
                    onClick = choose { ask = Ask.PROJECT }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.save_copy)) },
                    onClick = choose { saveCopy(meeting.file) }
                )
                if (meeting.hasTranscript) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.transcribe_again)) },
                        enabled = canTranscribe,
                        onClick = choose(::transcribe)
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = choose { ask = Ask.DELETE }
                )
            }
        }

        ReviewBanner(
            model = notes,
            onSaved = {
                library.reload(recording.file)
                projects.reload()
                onTab(MeetingTab.TASKS)
            }
        )

        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            MeetingTab.entries.forEach {
                Tab(selected = tab == it, onClick = { onTab(it) }, text = { Text(stringResource(it.title)) })
            }
        }

        when (tab) {
            MeetingTab.TRANSCRIPT -> TranscriptTab(
                meeting = meeting,
                transcription = transcription.takeIf { busy },
                canTranscribe = canTranscribe,
                onTranscribe = ::transcribe,
                onCancel = { TranscriptionService.cancel(context) },
                onGetNotes = { onTab(MeetingTab.NOTES) }
            )

            MeetingTab.NOTES -> if (meeting.hasTranscript) {
                NotesTab(
                    model = notes,
                    recording = meeting.file,
                    onSaved = {
                        library.reload(recording.file)
                        onTab(MeetingTab.TASKS)
                    }
                )
            } else {
                Column(Modifier.padding(horizontal = 24.dp)) {
                    EmptyState(
                        stringResource(R.string.no_transcript),
                        stringResource(R.string.no_transcript_notes_hint)
                    )
                }
            }

            MeetingTab.TASKS -> MeetingTasks(meeting, tasks, onChanged = { library.reload(recording.file) })
        }
    }

    when (ask) {
        Ask.NOTHING -> Unit

        Ask.RENAME -> RenameDialog(
            current = meeting.title,
            onDismiss = { ask = Ask.NOTHING },
            onRename = {
                ask = Ask.NOTHING
                library.rename(meeting.file, it, recording.file)
            }
        )

        Ask.PROJECT -> ProjectPicker(
            projects = projects.projects,
            current = projectId,
            onPick = {
                ask = Ask.NOTHING
                projects.file(meetingId, it)
            },
            onNew = { ask = Ask.NEW_PROJECT },
            onDismiss = { ask = Ask.NOTHING }
        )

        Ask.NEW_PROJECT -> NameDialog(
            title = stringResource(R.string.new_project),
            onDismiss = { ask = Ask.NOTHING },
            onDone = { name ->
                ask = Ask.NOTHING
                projects.addProject(name) { id -> if (id != null) projects.file(meetingId, id) }
            }
        )

        Ask.DELETE -> Confirm(
            title = stringResource(R.string.delete_title),
            body = stringResource(R.string.delete_body),
            confirm = stringResource(R.string.delete),
            onDismiss = { ask = Ask.NOTHING },
            onConfirm = {
                ask = Ask.NOTHING
                if (busy) TranscriptionService.cancel(context)
                library.delete(meeting.file, recording.file)
                onBack()
            }
        )
    }
}

@Composable
private fun TranscriptTab(
    meeting: MeetingSummary,
    transcription: TranscriptionStatus?,
    canTranscribe: Boolean,
    onTranscribe: () -> Unit,
    onCancel: () -> Unit,
    onGetNotes: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var roman by remember { mutableStateOf(settings.roman) }
    var text by remember(meeting.file) { mutableStateOf<String?>(null) }
    var stats by remember(meeting.file) { mutableStateOf("") }
    var marks by remember(meeting.file) { mutableStateOf(emptyList<Long>()) }
    LaunchedEffect(meeting.file, meeting.hasTranscript, transcription == null) {
        withContext(Dispatchers.IO) {
            text = Transcripts.text(context, meeting.file).takeIf { it.exists() }?.readText()
            stats = Transcripts.stats(context, meeting.file).takeIf { it.exists() }?.readText().orEmpty()
            marks = Database.get(context).bookmarks(meeting.file.nameWithoutExtension)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        val shown = text
        when {
            transcription != null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        R.string.transcribing_progress,
                        DateUtils.formatElapsedTime(transcription.secondsDone),
                        DateUtils.formatElapsedTime(transcription.secondsTotal)
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.keep_open), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }

            shown == null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EmptyState(stringResource(R.string.no_transcript), stringResource(R.string.no_transcript_hint))
                Button(enabled = canTranscribe, onClick = onTranscribe, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.transcribe))
                }
            }

            else -> {
                SelectionContainer(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (shown.isEmpty()) Text(stringResource(R.string.empty_transcript))
                        if (marks.isNotEmpty()) {
                            Text(
                                stringResource(R.string.marked_at, marks.joinToString(", ") { formatClock(it) }),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        val hasHindi = shown.any { it in '\u0900'..'\u097F' }
                        if (hasHindi) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                androidx.compose.material3.Switch(
                                    checked = roman,
                                    onCheckedChange = {
                                        roman = it
                                        settings.roman = it
                                    }
                                )
                                Text(
                                    stringResource(R.string.roman_letters),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        val fixed = applyFixes(shown, parseFixes(settings.wordFixes))
                        val readable = if (roman && hasHindi) romanize(fixed) else fixed
                        val passages = readable.lines().filter { it.isNotBlank() }
                        val starts = passages.map { line ->
                            parseClock(line.substringAfter('[', "").substringBefore(']', ""))
                        }
                        passages.forEachIndexed { index, line ->
                            val start = starts[index]
                            Passage(line, start != null && isMarked(start, starts.getOrNull(index + 1), marks))
                        }
                        Text(stats, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Button(onClick = onGetNotes, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text(stringResource(if (meeting.hasNotes) R.string.view_notes else R.string.get_notes))
                }
            }
        }
    }
}

/** One stretch of the transcript, stored as `[mm:ss] text`. */
@Composable
private fun Passage(line: String, marked: Boolean) {
    val time = line.substringAfter('[', "").substringBefore(']', "")
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (time.isNotEmpty()) {
            Text(
                time,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (marked) {
            Text(
                stringResource(R.string.marked),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(line.substringAfter("] "), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun MeetingTasks(meeting: MeetingSummary, model: TasksViewModel, onChanged: () -> Unit) {
    LaunchedEffect(meeting.file) { model.reload() }
    val own = model.tasks.filter { it.meetingId == meeting.file.nameWithoutExtension }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (own.isEmpty()) {
            item {
                EmptyState(stringResource(R.string.no_meeting_tasks), stringResource(R.string.no_meeting_tasks_hint))
            }
        }
        items(own, key = { it.id }) { task ->
            TaskRow(
                task = task,
                showMeeting = false,
                onDone = {
                    model.setDone(task, it)
                    onChanged()
                },
                onDelete = {
                    model.delete(task)
                    onChanged()
                }
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.meeting_name)) },
                singleLine = true
            )
        },
        confirmButton = { TextButton(onClick = { onRename(name) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/**
 * "Save audio copy" through the system file picker. Held by the screen rather
 * than the menu, which is gone by the time the picker returns.
 */
@Composable
private fun rememberSaveCopy(): (File) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { target ->
        val file = source?.let(::File)
        source = null
        if (target == null || file == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = if (copy(context, file, target)) R.string.saved else R.string.save_failed
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    return { file ->
        source = file.absolutePath
        picker.launch(file.name)
    }
}

/** Copy a recording to the place the user chose. */
private suspend fun copy(context: Context, file: File, target: Uri): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(target)?.use { output ->
            file.inputStream().use { it.copyTo(output) }
            true
        } ?: false
    } catch (_: IOException) {
        false
    }
}

/**
 * Shown while notes wait for review: how many to-dos were found, and one button to save the
 * notes with every to-do that is still ticked. Untick the wrong ones on the Notes tab first.
 */
@Composable
private fun ReviewBanner(model: NotesViewModel, onSaved: () -> Unit) {
    val draft = model.draft
    val mac = model.macJob?.takeIf { it.status == "ready" && it.notes.isNotBlank() }
    if (draft == null && mac == null) return
    val count = draft?.items?.count { it.include && it.task.isNotBlank() } ?: 0
    val text = when {
        draft == null -> stringResource(R.string.review_banner_mac)
        count == 0 -> stringResource(R.string.review_banner_notes)
        else -> pluralStringResource(R.plurals.review_banner_todos, count, count)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF1C1C33),
        border = BorderStroke(1.dp, Color(0xFF3B3F7A))
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE0E7FF)
                )
                Button(onClick = { model.approveAll(onSaved) }) { Text(stringResource(R.string.approve_all)) }
            }
            model.error?.let {
                Text(
                    stringResource(it.message) + if (it.detail.isNotEmpty()) " ${it.detail}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
