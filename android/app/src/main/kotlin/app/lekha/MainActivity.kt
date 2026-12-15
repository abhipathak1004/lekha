package app.lekha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File

/** What the app was asked to do when it was opened, until the screen has done it. */
data class Launch(
    val page: String? = null,
    val record: Boolean = false,
    /** Text another app shared with Lekha. Only ever offered as a task for the user to confirm. */
    val sharedText: String? = null
)

class MainActivity : ComponentActivity() {
    private var launch by mutableStateOf(Launch())

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        launch = launchFrom(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A rotation or a return from the background must not repeat the request.
        if (savedInstanceState == null) launch = launchFrom(intent)
        enableEdgeToEdge()
        if (savedInstanceState == null) Recordings.repair(this, RecordingService.status.value.file)
        if (savedInstanceState == null) {
            MacSync.schedule(this)
            MacSync.fetchNow(this)
        }
        setContent {
            val context = LocalContext.current
            val colors =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) {
                LekhaApp(launch, onHandled = { launch = Launch() })
            }
        }
    }

    private fun launchFrom(intent: Intent): Launch = when (intent.action) {
        ACTION_RECORD -> Launch(page = "record", record = true)

        ACTION_ADD_TASK -> Launch(page = "today")

        Intent.ACTION_SEND -> Launch(
            page = "today",
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.take(MAX_SHARED)?.takeIf { it.isNotEmpty() }
        )

        else -> Launch(page = intent.getStringExtra(EXTRA_PAGE))
    }

    private companion object {
        const val ACTION_RECORD = "app.lekha.RECORD"
        const val ACTION_ADD_TASK = "app.lekha.ADD_TASK"
        const val MAX_SHARED = 500
    }
}

private enum class Page(val title: Int, val icon: Int) {
    RECORD(R.string.tab_record, R.drawable.ic_mic),
    TODAY(R.string.tab_today, R.drawable.ic_today),
    DIARY(R.string.tab_diary, R.drawable.ic_book),
    TASKS(R.string.tab_tasks, R.drawable.ic_check_box),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings)
}

@Composable
private fun LekhaApp(launch: Launch, onHandled: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.RECORD) }
    var autoStart by remember { mutableStateOf(false) }
    // The open meeting. Saved, because the user leaves the app to paste into an
    // assistant and it may be closed meanwhile.
    var openPath by rememberSaveable { mutableStateOf<String?>(null) }
    var shared by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(launch) {
        when (launch.page) {
            "today" -> page = Page.TODAY
            "record" -> page = Page.RECORD
        }
        // Whatever was open gives way to what was asked for.
        if (launch.page != null) openPath = null
        if (launch.record) autoStart = true
        launch.sharedText?.let { shared = it }
        onHandled()
    }
    var openTab by rememberSaveable { mutableStateOf(MeetingTab.TRANSCRIPT) }

    val library: LibraryViewModel = viewModel()
    val notes: NotesViewModel = viewModel()
    val tasks: TasksViewModel = viewModel()
    val recording by RecordingService.status.collectAsStateWithLifecycle()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    val summarising by LocalSummaryService.status.collectAsStateWithLifecycle()
    KeepScreenOn(transcription.running || summarising.running)
    val context = LocalContext.current
    LaunchedEffect(Unit) { Widgets.update(context) }

    // Recordings and transcripts appear and change as the services finish.
    LaunchedEffect(recording.file, transcription.file, openPath, page) { library.reload(recording.file) }

    val meeting = library.meetings.firstOrNull { it.file.path == openPath }
    val meetingFile = openPath?.let(::File)?.takeIf { it.exists() }
    // Read again if the transcript or name changes while the meeting is open.
    LaunchedEffect(meetingFile, meeting?.hasTranscript, meeting?.title, transcription.file) {
        meetingFile?.let(notes::open)
    }
    BackHandler(enabled = openPath != null) { openPath = null }

    val snackbar = remember { SnackbarHostState() }
    shared?.let { text ->
        SharedTaskDialog(
            initial = text,
            onDismiss = { shared = null },
            onAdd = { task, today ->
                if (today) tasks.addForToday(task) else tasks.add(task)
                shared = null
            }
        )
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (meeting == null) {
                NavigationBar {
                    Page.entries.forEach {
                        NavigationBarItem(
                            selected = page == it,
                            onClick = { page = it },
                            icon = { Icon(painterResource(it.icon), contentDescription = null) },
                            label = { Text(stringResource(it.title)) }
                        )
                    }
                }
            }
        }
    ) { insets ->
        Box(modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()) {
            when {
                meeting != null -> MeetingScreen(
                    meeting = meeting,
                    tab = openTab,
                    onTab = { openTab = it },
                    library = library,
                    notes = notes,
                    tasks = tasks,
                    onBack = { openPath = null }
                )

                page == Page.RECORD -> RecordScreen(
                    meetings = library.meetings,
                    autoStart = autoStart,
                    onAutoStartHandled = { autoStart = false },
                    onOpen = { file, tab ->
                        openTab = tab
                        openPath = file.path
                    }
                )

                page == Page.TODAY -> TodayScreen(tasks, snackbar)

                page == Page.DIARY -> DiaryScreen(
                    library = library,
                    tasks = tasks,
                    onOpen = { file, tab ->
                        openTab = tab
                        openPath = file.path
                    },
                    onToday = { page = Page.TODAY }
                )

                page == Page.TASKS -> TasksScreen(tasks)

                else -> SettingsScreen()
            }
        }
    }
}

/** Text from another app, offered as a task. Nothing is added until the user says so. */
@Composable
private fun SharedTaskDialog(initial: String, onAdd: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_shared_title)) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.new_task)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = text.isNotBlank(), onClick = { onAdd(text, true) }) {
                Text(stringResource(R.string.add_to_today))
            }
        },
        dismissButton = {
            Row {
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                androidx.compose.material3.TextButton(enabled = text.isNotBlank(), onClick = { onAdd(text, false) }) {
                    Text(stringResource(R.string.add_to_list))
                }
            }
        }
    )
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
