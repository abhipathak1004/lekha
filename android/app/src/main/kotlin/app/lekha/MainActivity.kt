package app.lekha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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

class MainActivity : ComponentActivity() {
    /** Where a notification asked the app to open, until the screen has used it. */
    private var requestedPage by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedPage = intent.getStringExtra(EXTRA_PAGE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedPage = intent.getStringExtra(EXTRA_PAGE)
        enableEdgeToEdge()
        if (savedInstanceState == null) Recordings.repair(this, RecordingService.status.value.file)
        setContent {
            val context = LocalContext.current
            val colors =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colorScheme = colors) {
                LekhaApp(requestedPage, onPageShown = { requestedPage = null })
            }
        }
    }
}

private enum class Page(val title: Int, val icon: Int) {
    RECORD(R.string.tab_record, R.drawable.ic_mic),
    TODAY(R.string.tab_today, R.drawable.ic_today),
    TASKS(R.string.tab_tasks, R.drawable.ic_check_box),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings)
}

@Composable
private fun LekhaApp(requestedPage: String?, onPageShown: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.RECORD) }
    LaunchedEffect(requestedPage) {
        if (requestedPage == "today") page = Page.TODAY
        if (requestedPage != null) onPageShown()
    }
    // The open meeting. Saved, because the user leaves the app to paste into an
    // assistant and it may be closed meanwhile.
    var openPath by rememberSaveable { mutableStateOf<String?>(null) }
    var openTab by rememberSaveable { mutableStateOf(MeetingTab.TRANSCRIPT) }

    val library: LibraryViewModel = viewModel()
    val notes: NotesViewModel = viewModel()
    val tasks: TasksViewModel = viewModel()
    val recording by RecordingService.status.collectAsStateWithLifecycle()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    KeepScreenOn(transcription.running)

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
                    onOpen = { file, tab ->
                        openTab = tab
                        openPath = file.path
                    }
                )

                page == Page.TODAY -> TodayScreen(tasks, snackbar)

                page == Page.TASKS -> TasksScreen(tasks)

                else -> SettingsScreen()
            }
        }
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
