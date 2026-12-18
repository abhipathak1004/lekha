package app.lekha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
        // Dark bars with light icons, to match the dark look.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (savedInstanceState == null) Recordings.repair(this, RecordingService.status.value.file)
        if (savedInstanceState == null) {
            MacSync.schedule(this)
            MacSync.fetchNow(this)
        }
        setContent {
            LekhaTheme {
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

/** [inBar] pages have a tab. The others are reached from a button on Home or Today. */
private enum class Page(val title: Int, val icon: Int, val inBar: Boolean = true) {
    RECORD(R.string.tab_home, R.drawable.ic_home),
    TODAY(R.string.tab_today, R.drawable.ic_today),
    DIARY(R.string.tab_diary, R.drawable.ic_book),
    PROJECTS(R.string.tab_projects, R.drawable.ic_folder),
    LEARN(R.string.tab_learn, R.drawable.ic_learn),
    TASKS(R.string.tab_tasks, R.drawable.ic_check_box, inBar = false),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings, inBar = false)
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
    val projects: ProjectsViewModel = viewModel()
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
    // Settings and the full to-do list are reached from Home and Today; Back goes to Home.
    BackHandler(enabled = openPath == null && !page.inBar) { page = Page.RECORD }
    // Opens a meeting from a list that only knows its id.
    val openById: (String) -> Unit = { id ->
        library.meetings.firstOrNull { it.file.nameWithoutExtension == id }?.let {
            openTab = MeetingTab.NOTES
            openPath = it.file.path
        }
    }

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
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (meeting == null) FloatingBar(page) { page = it } }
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
                    projects = projects,
                    onBack = { openPath = null }
                )

                page == Page.RECORD -> RecordScreen(
                    meetings = library.meetings,
                    projects = projects,
                    onSettings = { page = Page.SETTINGS },
                    autoStart = autoStart,
                    onAutoStartHandled = { autoStart = false },
                    onOpen = { file, tab ->
                        openTab = tab
                        openPath = file.path
                    }
                )

                page == Page.TODAY -> TodayScreen(tasks, snackbar, onAllTodos = { page = Page.TASKS })

                page == Page.PROJECTS -> ProjectsScreen(projects)

                page == Page.LEARN -> LearnScreen(
                    model = projects,
                    minutesByMeeting = library.meetings.associate {
                        it.file.nameWithoutExtension to
                            (it.seconds + 30) / 60
                    },
                    onOpenMeeting = openById
                )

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

/** The tab bar: a rounded bar that floats above the content. Every target is at least 44 dp. */
@Composable
private fun FloatingBar(selected: Page, onSelect: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            .height(68.dp),
        shape = RoundedCornerShape(26.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            Page.entries.filter { it.inBar }.forEach { page ->
                val on = page == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (on) colors.surfaceContainerHighest else Color.Transparent)
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(page) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painterResource(page.icon),
                        contentDescription = null,
                        tint = if (on) colors.primary else colors.outline
                    )
                    Text(
                        stringResource(page.title),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (on) colors.onSurface else colors.outline,
                        maxLines = 1
                    )
                }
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
