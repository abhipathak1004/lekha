package app.lekha

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.lekha.core.Wav
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PERMISSIONS = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
private const val PREFERENCES = "lekha"
private const val CONSENT_SEEN = "consent_seen"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) Recordings.repair(this, RecordingService.status.value.file)
        setContent {
            val context = LocalContext.current
            val colors =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) { LekhaApp() }
        }
    }
}

private enum class Page(val title: Int) {
    RECORD(R.string.tab_record),
    TASKS(R.string.tab_tasks),
    SETTINGS(R.string.tab_settings)
}

@Composable
private fun LekhaApp() {
    var tab by rememberSaveable { mutableStateOf(Page.RECORD) }
    // The recording whose notes are open. Saved, because the user leaves the app
    // to paste into an assistant and it may be closed meanwhile.
    var notesFor by rememberSaveable { mutableStateOf<String?>(null) }
    val notes: NotesViewModel = viewModel()
    val tasks: TasksViewModel = viewModel()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    KeepScreenOn(transcription.running)
    val recording = notesFor?.let(::File)?.takeIf { it.exists() }
    LaunchedEffect(recording) { recording?.let(notes::open) }
    BackHandler(enabled = recording != null) { notesFor = null }

    Scaffold(
        topBar = {
            PrimaryTabRow(selectedTabIndex = tab.ordinal, modifier = Modifier.statusBarsPadding()) {
                Page.entries.forEach {
                    Tab(
                        selected = tab == it,
                        onClick = {
                            tab = it
                            notesFor = null
                        },
                        text = { Text(stringResource(it.title)) }
                    )
                }
            }
        }
    ) { insets ->
        Box(modifier = Modifier.fillMaxSize().padding(insets).imePadding()) {
            when {
                recording != null -> NotesScreen(
                    model = notes,
                    recording = recording,
                    onBack = { notesFor = null },
                    onSaved = {
                        notesFor = null
                        tab = Page.TASKS
                    }
                )

                tab == Page.RECORD -> RecordScreen(onNotes = { notesFor = it.path })

                tab == Page.TASKS -> TasksScreen(tasks)

                else -> SettingsScreen()
            }
        }
    }
}

@Composable
private fun RecordScreen(onNotes: (File) -> Unit) {
    val context = LocalContext.current
    val status by RecordingService.status.collectAsStateWithLifecycle()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    val modelInstalled = remember(status.file, transcription.file) { SpeechModel.installed(context) }
    // Bumped to re-read the folder after a change.
    var revision by remember { mutableIntStateOf(0) }
    val recordings = remember(status.file, revision) { Recordings.list(context, status.file) }
    var askConsent by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val save = rememberSaveCopy()

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = !hasPermissions(context)
        if (!denied) RecordingService.start(context)
    }

    fun record() {
        if (hasPermissions(context)) {
            denied = false
            RecordingService.start(context)
        } else {
            permissions.launch(PERMISSIONS)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium) }
        item { Text(stringResource(R.string.hint), style = MaterialTheme.typography.bodyMedium) }
        item {
            if (status.recording) {
                Live(status)
            } else {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val seen = context.preferences().getBoolean(CONSENT_SEEN, false)
                        if (seen) record() else askConsent = true
                    }
                ) { Text(stringResource(R.string.record)) }
            }
        }
        if (denied) item { Warning(stringResource(R.string.permissions_needed)) }
        status.error?.let { item { Warning(stringResource(it)) } }
        item { Text(stringResource(R.string.recordings), style = MaterialTheme.typography.titleMedium) }
        if (recordings.isEmpty()) item { Text(stringResource(R.string.no_recordings)) }
        if (!modelInstalled) item { Text(stringResource(R.string.model_missing)) }
        if (transcription.failed) item { Warning(stringResource(R.string.transcription_failed)) }
        items(recordings, key = File::getName) { file ->
            RecordingRow(
                file = file,
                transcription = transcription,
                // Not while recording: capture comes first.
                canTranscribe = modelInstalled && !status.recording && !transcription.running,
                onSave = { save(file) },
                onNotes = { onNotes(file) },
                onDeleted = { revision++ }
            )
        }
    }

    if (askConsent) {
        Confirm(
            title = stringResource(R.string.consent_title),
            body = stringResource(R.string.consent_body),
            confirm = stringResource(R.string.consent_agree),
            onDismiss = { askConsent = false },
            onConfirm = {
                context.preferences().edit { putBoolean(CONSENT_SEEN, true) }
                askConsent = false
                record()
            }
        )
    }
}

/**
 * With the screen off, Android moves the app to the slow cores and transcription
 * takes many times longer, so hold the screen on while it runs and Lekha is open.
 */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * "Save a copy" through the system file picker. Held by the screen rather than a
 * list row, which may not exist when the picker returns.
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

@Composable
private fun Live(status: RecorderStatus) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status.startedAt) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val levelLabel = stringResource(R.string.level)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val seconds = ((now - status.startedAt) / 1000).coerceAtLeast(0)
        Text(
            "${stringResource(R.string.recording)}  ${DateUtils.formatElapsedTime(seconds)}",
            style = MaterialTheme.typography.titleLarge
        )
        LinearProgressIndicator(
            // -60 dBFS and below shows as empty.
            progress = { ((status.levelDbfs + 60f) / 60f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = levelLabel }
        )
        if (status.silenced) Warning(stringResource(R.string.silenced))
        Button(modifier = Modifier.fillMaxWidth(), onClick = { RecordingService.stop(context) }) {
            Text(stringResource(R.string.stop))
        }
    }
}

@Composable
private fun RecordingRow(
    file: File,
    transcription: TranscriptionStatus,
    canTranscribe: Boolean,
    onSave: () -> Unit,
    onNotes: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    var confirmDelete by rememberSaveable(file.name) { mutableStateOf(false) }
    var showTranscript by rememberSaveable(file.name) { mutableStateOf(false) }
    val busy = transcription.file == file
    val transcript = remember(file, transcription.file) { Transcripts.text(context, file).takeIf { it.exists() } }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(file.nameWithoutExtension.replace('_', ' '), style = MaterialTheme.typography.titleSmall)
            val length = DateUtils.formatElapsedTime(Wav.durationSeconds(file))
            Text("$length · ${Formatter.formatShortFileSize(context, file.length())}")
            if (busy) {
                Text(
                    stringResource(
                        R.string.transcribing_progress,
                        DateUtils.formatElapsedTime(transcription.secondsDone),
                        DateUtils.formatElapsedTime(transcription.secondsTotal)
                    )
                )
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.keep_open), style = MaterialTheme.typography.bodySmall)
            }
            FlowRow {
                if (transcript != null && !busy) {
                    TextButton(onClick = onNotes) { Text(stringResource(R.string.notes)) }
                }
                when {
                    busy -> TextButton(onClick = { TranscriptionService.cancel(context) }) {
                        Text(stringResource(R.string.cancel))
                    }

                    transcript != null -> TextButton(onClick = { showTranscript = true }) {
                        Text(stringResource(R.string.view_transcript))
                    }

                    else -> TextButton(enabled = canTranscribe, onClick = {
                        TranscriptionService.start(context, file)
                    }) {
                        Text(stringResource(R.string.transcribe))
                    }
                }
                TextButton(onClick = onSave) { Text(stringResource(R.string.save_copy)) }
                TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete)) }
            }
        }
    }

    if (showTranscript && transcript != null) {
        TranscriptDialog(
            text = transcript.readText(),
            stats = Transcripts.stats(context, file).takeIf { it.exists() }?.readText().orEmpty(),
            onDismiss = { showTranscript = false },
            onAgain = if (canTranscribe) {
                {
                    showTranscript = false
                    Transcripts.delete(context, file)
                    TranscriptionService.start(context, file)
                }
            } else {
                null
            }
        )
    }

    if (confirmDelete) {
        Confirm(
            title = stringResource(R.string.delete_title),
            body = stringResource(R.string.delete_body),
            confirm = stringResource(R.string.delete),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                if (busy) TranscriptionService.cancel(context)
                file.delete()
                Transcripts.delete(context, file)
                onDeleted()
            }
        )
    }
}

@Composable
private fun TranscriptDialog(text: String, stats: String, onDismiss: () -> Unit, onAgain: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.view_transcript)) },
        text = {
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text.ifEmpty { stringResource(R.string.empty_transcript) })
                    Text(stats, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            onAgain?.let { TextButton(onClick = it) { Text(stringResource(R.string.transcribe_again)) } }
        }
    )
}

private fun Context.preferences() = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

private fun hasPermissions(context: Context) =
    PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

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
