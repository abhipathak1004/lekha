package app.lekha

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lekha.core.MeetingStep
import app.lekha.core.meetingStep
import java.io.File
import kotlinx.coroutines.delay

private val PERMISSIONS = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
private const val PREFERENCES = "lekha"
private const val CONSENT_SEEN = "consent_seen"

/** The home screen: one large record button, then recent meetings. */
@Composable
fun RecordScreen(
    meetings: List<MeetingSummary>,
    autoStart: Boolean,
    onAutoStartHandled: () -> Unit,
    onOpen: (File, MeetingTab) -> Unit
) {
    val context = LocalContext.current
    val status by RecordingService.status.collectAsStateWithLifecycle()
    val transcription by TranscriptionService.status.collectAsStateWithLifecycle()
    val modelInstalled = remember(status.file, transcription.file) { SpeechModel.installed(context) }
    var askConsent by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }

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

    // Opened from the launcher's "Record" shortcut: start as if the button were tapped.
    LaunchedEffect(autoStart) {
        if (autoStart) {
            onAutoStartHandled()
            if (!status.recording) {
                if (context.preferences().getBoolean(CONSENT_SEEN, false)) record() else askConsent = true
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)
    ) {
        item { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium) }
        item {
            Recorder(
                status = status,
                onStart = {
                    if (context.preferences().getBoolean(CONSENT_SEEN, false)) record() else askConsent = true
                },
                onStop = { RecordingService.stop(context) }
            )
        }
        if (denied) item { Warning(stringResource(R.string.permissions_needed)) }
        status.error?.let { item { Warning(stringResource(it)) } }
        if (transcription.failed) item { Warning(stringResource(R.string.transcription_failed)) }

        if (meetings.isEmpty()) {
            item { EmptyState(stringResource(R.string.empty_meetings), stringResource(R.string.empty_meetings_hint)) }
        } else {
            meetings.firstOrNull()?.takeIf { it.openTasks > 0 }?.let { last ->
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().clickable {
                            onOpen(last.file, MeetingTab.TASKS)
                        }.padding(top = 8.dp)
                    ) {
                        Text(
                            stringResource(R.string.still_open_from, last.title),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorsPrimary()
                        )
                        Text(pluralStringResource(R.plurals.open_tasks, last.openTasks, last.openTasks))
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.recent),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                )
            }
            if (!modelInstalled) item { Warning(stringResource(R.string.model_missing)) }
            items(meetings, key = { it.file.name }) { meeting ->
                val step = meetingStep(
                    transcribing = transcription.file == meeting.file,
                    hasTranscript = meeting.hasTranscript,
                    hasNotes = meeting.hasNotes,
                    openTasks = meeting.openTasks,
                    totalTasks = meeting.totalTasks
                )
                MeetingRow(
                    meeting = meeting,
                    step = step,
                    // Not while recording: capture comes first.
                    canTranscribe = modelInstalled && !status.recording && !transcription.running,
                    onOpen = { onOpen(meeting.file, it) },
                    onTranscribe = { TranscriptionService.start(context, meeting.file) }
                )
                HorizontalDivider()
            }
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

/** The record button, and while recording, the time and input level. */
@Composable
private fun Recorder(status: RecorderStatus, onStart: () -> Unit, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status.startedAt, status.recording) {
        while (status.recording) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val label = stringResource(if (status.recording) R.string.stop else R.string.record)
    val levelLabel = stringResource(R.string.level)
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FilledIconButton(
            onClick = if (status.recording) onStop else onStart,
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (status.recording) colors.error else colors.primary,
                contentColor = if (status.recording) colors.onError else colors.onPrimary
            ),
            modifier = Modifier.size(128.dp).semantics { contentDescription = label }
        ) {
            Icon(
                painterResource(if (status.recording) R.drawable.ic_stop else R.drawable.ic_mic),
                contentDescription = null,
                modifier = Modifier.size(56.dp)
            )
        }
        if (status.recording) {
            val seconds = ((now - status.startedAt) / 1000).coerceAtLeast(0)
            Text(
                "${stringResource(R.string.recording)}  ${DateUtils.formatElapsedTime(seconds)}",
                style = MaterialTheme.typography.titleLarge
            )
            LinearProgressIndicator(
                // -60 dBFS and below shows as empty.
                progress = { ((status.levelDbfs + 60f) / 60f).coerceIn(0f, 1f) },
                modifier = Modifier.width(200.dp).semantics { contentDescription = levelLabel }
            )
            if (status.silenced) Warning(stringResource(R.string.silenced))
            val haptics = LocalHapticFeedback.current
            val context = LocalContext.current
            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    RecordingService.mark(context)
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) { Text(stringResource(R.string.mark_moment)) }
            Text(
                if (status.marks == 0) {
                    stringResource(R.string.mark_hint)
                } else {
                    pluralStringResource(R.plurals.marked_count, status.marks, status.marks)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        } else {
            Text(
                stringResource(R.string.record_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MeetingRow(
    meeting: MeetingSummary,
    step: MeetingStep,
    canTranscribe: Boolean,
    onOpen: (MeetingTab) -> Unit,
    onTranscribe: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(MeetingTab.TRANSCRIPT) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                meeting.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${meeting.date} · ${DateUtils.formatElapsedTime(meeting.seconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AssistChip(
            enabled = step != MeetingStep.Transcribe || canTranscribe,
            onClick = {
                when (step) {
                    MeetingStep.Transcribe -> onTranscribe()
                    MeetingStep.Transcribing -> onOpen(MeetingTab.TRANSCRIPT)
                    MeetingStep.GetNotes, MeetingStep.ReadNotes -> onOpen(MeetingTab.NOTES)
                    is MeetingStep.SeeTasks -> onOpen(MeetingTab.TASKS)
                }
            },
            label = { Text(stepLabel(step)) },
            colors = if (step == MeetingStep.GetNotes) {
                AssistChipDefaults.assistChipColors(
                    labelColor = MaterialTheme.colorScheme.primary
                )
            } else {
                AssistChipDefaults.assistChipColors()
            }
        )
    }
}

@Composable
private fun stepLabel(step: MeetingStep): String = when (step) {
    MeetingStep.Transcribe -> stringResource(R.string.transcribe)

    MeetingStep.Transcribing -> stringResource(R.string.working)

    MeetingStep.GetNotes -> stringResource(R.string.get_notes)

    MeetingStep.ReadNotes -> stringResource(R.string.notes)

    is MeetingStep.SeeTasks -> if (step.open == 0) {
        stringResource(R.string.all_done)
    } else {
        pluralStringResource(R.plurals.open_tasks, step.open, step.open)
    }
}

private fun Context.preferences() = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

private fun hasPermissions(context: Context) =
    PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

@Composable
private fun colorsPrimary() = MaterialTheme.colorScheme.primary
