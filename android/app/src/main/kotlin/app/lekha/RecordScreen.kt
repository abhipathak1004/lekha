package app.lekha

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lekha.core.MeetingStep
import app.lekha.core.RecordingMode
import app.lekha.core.meetingStep
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val PERMISSIONS = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
private const val PREFERENCES = "lekha"
private const val CONSENT_SEEN = "consent_seen"
private const val LEVEL_BARS = 28

/** The home screen: the record button and mode, what is ready for you, then recent meetings. */
@Composable
fun RecordScreen(
    meetings: List<MeetingSummary>,
    projects: ProjectsViewModel,
    onSettings: () -> Unit,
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
    var picked by remember { mutableStateOf(Settings(context).recordingMode) }
    val mode = if (status.recording) status.mode else picked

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

    AfterRecording(status.file, status.error, projects)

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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMM")).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.tab_settings))
                }
            }
        }
        item {
            ProjectLine(projects, enabled = !status.recording)
        }
        item {
            RecordCard(
                status = status,
                mode = mode,
                onMode = {
                    picked = it
                    RecordingService.setMode(context, it)
                },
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
                item { ReadyTile(last) { onOpen(last.file, MeetingTab.TASKS) } }
            }
            item {
                Text(stringResource(R.string.recent), style = MaterialTheme.typography.titleMedium)
            }
            if (!modelInstalled) item { Warning(stringResource(R.string.model_missing)) }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, LekhaColors.Border)
                ) {
                    Column {
                        meetings.forEachIndexed { index, meeting ->
                            val step = meetingStep(
                                transcribing = transcription.file == meeting.file,
                                hasTranscript = meeting.hasTranscript,
                                hasNotes = meeting.hasNotes,
                                openTasks = meeting.openTasks,
                                totalTasks = meeting.totalTasks
                            )
                            if (index > 0) HorizontalDivider(color = LekhaColors.Border)
                            MeetingRow(
                                meeting = meeting,
                                step = step,
                                // Not while recording: capture comes first.
                                canTranscribe = modelInstalled && !status.recording && !transcription.running,
                                onOpen = { onOpen(meeting.file, it) },
                                onTranscribe = { TranscriptionService.start(context, meeting.file) }
                            )
                        }
                    }
                }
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

/** The record button with the mode switch under it. While recording: the time, the level, Mark and Stop. */
@Composable
private fun RecordCard(
    status: RecorderStatus,
    mode: RecordingMode,
    onMode: (RecordingMode) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status.startedAt, status.recording) {
        while (status.recording) {
            now = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    val recording = status.recording
    val context = LocalContext.current
    val quiet = remember { Settings(context).quiet }
    val background = if (recording) {
        Brush.radialGradient(listOf(LekhaColors.RecordingDeep, Color.Black), radius = 700f)
    } else {
        Brush.radialGradient(listOf(LekhaColors.HeroTop, LekhaColors.HeroMiddle, LekhaColors.Surface), radius = 900f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(background)
            .border(
                1.dp,
                if (recording) LekhaColors.RecordingDeep else LekhaColors.HeroBorder,
                RoundedCornerShape(28.dp)
            )
            .padding(horizontal = 16.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (recording) {
            val seconds = status.elapsedMillis(now) / 1000
            val levelLabel = stringResource(R.string.level)
            Text(
                stringResource(if (status.paused) R.string.recording_paused else R.string.recording),
                style = MaterialTheme.typography.labelLarge,
                color = if (status.paused) LekhaColors.Amber else LekhaColors.RecordingSoft
            )
            Text(
                DateUtils.formatElapsedTime(seconds),
                style = MaterialTheme.typography.displayMedium,
                fontSize = 56.sp
            )
            LevelBars(
                if (status.paused) -90f else status.levelDbfs,
                Modifier.semantics {
                    contentDescription =
                        levelLabel
                }
            )
            if (status.silenced) Warning(stringResource(R.string.silenced))
        } else {
            RecordButton(onClick = onStart, label = stringResource(R.string.record))
            Text(stringResource(R.string.record_hint_short), style = MaterialTheme.typography.titleMedium)
        }
        ModeSwitch(mode, onMode)
        Text(
            stringResource(modeTip(mode, recording)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (recording) {
            Text(
                if (status.marks == 0) {
                    stringResource(R.string.mark_hint)
                } else {
                    pluralStringResource(R.plurals.marked_count, status.marks, status.marks)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            val haptics = LocalHapticFeedback.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundAction(
                    label = stringResource(R.string.mark_moment),
                    background = LekhaColors.AmberDeep,
                    tint = LekhaColors.Amber,
                    border = Color(0xFF5A4317),
                    icon = R.drawable.ic_flag
                ) {
                    // Quiet recording: no buzz from the app.
                    if (!quiet) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    RecordingService.mark(context)
                }
                RoundAction(
                    label = stringResource(if (status.paused) R.string.resume else R.string.pause),
                    background = LekhaColors.SurfaceRaised,
                    tint = MaterialTheme.colorScheme.onSurface,
                    border = LekhaColors.BorderStrong,
                    icon = if (status.paused) R.drawable.ic_play else R.drawable.ic_pause
                ) {
                    RecordingService.togglePause(context)
                }
                StopButton(onStop)
            }
        }
    }
}

@Composable
private fun RecordButton(onClick: () -> Unit, label: String) {
    Box(
        modifier = Modifier
            .padding(top = 8.dp)
            .size(108.dp)
            .drawBehind {
                drawCircle(LekhaColors.Recording.copy(alpha = 0.06f), radius = size.minDimension / 2 + 22.dp.toPx())
                drawCircle(LekhaColors.Recording.copy(alpha = 0.12f), radius = size.minDimension / 2 + 10.dp.toPx())
            }
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(LekhaColors.RecordingSoft, LekhaColors.Recording)))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.ic_mic),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(44.dp)
        )
    }
}

@Composable
private fun StopButton(onStop: () -> Unit) {
    val label = stringResource(R.string.stop)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(LekhaColors.RecordingSoft, LekhaColors.Recording)))
                .clickable(role = Role.Button, onClick = onStop)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(Color.White))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RoundAction(label: String, background: Color, tint: Color, border: Color, icon: Int, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(background)
                .border(1.dp, border, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Online call, Room, Just me. One of three; the pick is remembered. */
@Composable
private fun ModeSwitch(mode: RecordingMode, onMode: (RecordingMode) -> Unit) {
    val group = stringResource(R.string.mode_label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LekhaColors.Background)
            .border(1.dp, LekhaColors.BorderStrong, RoundedCornerShape(18.dp))
            .padding(4.dp)
            .selectableGroup()
            .semantics { contentDescription = group },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        RecordingMode.entries.forEach { entry ->
            val on = entry == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onMode(entry) }),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(modeLabel(entry)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

private fun modeLabel(mode: RecordingMode) = when (mode) {
    RecordingMode.ONLINE_CALL -> R.string.mode_online
    RecordingMode.ROOM -> R.string.mode_room
    RecordingMode.JUST_ME -> R.string.mode_me
}

private fun modeTip(mode: RecordingMode, recording: Boolean) = when (mode) {
    RecordingMode.ONLINE_CALL -> if (recording) R.string.mode_online_now else R.string.mode_online_tip
    RecordingMode.ROOM -> if (recording) R.string.mode_room_now else R.string.mode_room_tip
    RecordingMode.JUST_ME -> if (recording) R.string.mode_me_now else R.string.mode_me_tip
}

/** The last few seconds of input level, as bars. */
@Composable
private fun LevelBars(levelDbfs: Float, modifier: Modifier = Modifier) {
    var history by remember { mutableStateOf(List(LEVEL_BARS) { 0f }) }
    LaunchedEffect(levelDbfs) {
        // -60 dBFS and below shows as the smallest bar.
        val level = ((levelDbfs + 60f) / 60f).coerceIn(0f, 1f)
        history = history.drop(1) + level
    }
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(64.dp)) {
        val gap = 4.dp.toPx()
        val width = (size.width - gap * (LEVEL_BARS - 1)) / LEVEL_BARS
        history.forEachIndexed { i, level ->
            val h = (8.dp.toPx() + level * (size.height - 8.dp.toPx()))
            drawRoundRect(
                color = accent,
                topLeft = Offset(i * (width + gap), (size.height - h) / 2),
                size = Size(width, h),
                cornerRadius = CornerRadius(width / 2)
            )
        }
    }
}

/** What to do next with the latest meeting that still has to-dos open. */
@Composable
private fun ReadyTile(meeting: MeetingSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF3A2A10), Color(0xFF1B1710))))
            .border(1.dp, Color(0xFF5A4317), RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(R.string.ready_for_you).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFFCD34D)
        )
        Text(
            stringResource(R.string.still_open_from, meeting.title),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            pluralStringResource(R.plurals.open_tasks, meeting.openTasks, meeting.openTasks),
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFE7D9B8)
        )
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

/** Which project the next recording is filed under, with a way to change it. */
@Composable
private fun ProjectLine(model: ProjectsViewModel, enabled: Boolean) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var current by remember { mutableStateOf(settings.currentProject) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.reload() }
    val name = model.projects.firstOrNull { it.id == current }?.name
    TextButton(onClick = { picking = true }, enabled = enabled) {
        Text(
            if (name == null) stringResource(R.string.not_filed) else stringResource(R.string.filed_under, name),
            style = MaterialTheme.typography.bodyMedium
        )
    }
    if (picking) {
        ProjectPicker(
            projects = model.projects,
            current = current.takeIf { it >= 0 },
            onPick = {
                current = it ?: -1L
                settings.currentProject = current
                picking = false
            },
            onNew = {
                picking = false
                adding = true
            },
            onDismiss = { picking = false }
        )
    }
    if (adding) {
        NameDialog(
            title = stringResource(R.string.new_project),
            onDismiss = { adding = false },
            onDone = { text ->
                adding = false
                model.addProject(text) { id ->
                    if (id != null) {
                        current = id
                        settings.currentProject = id
                    }
                }
            }
        )
    }
}

/**
 * When a recording ends and was not filed under a project yet, asks which project it belongs to, so it
 * is one tap and not a trip to the meeting page. Does nothing if there are no projects or it failed.
 */
@Composable
private fun AfterRecording(recording: File?, error: Int?, model: ProjectsViewModel) {
    var last by remember { mutableStateOf<File?>(null) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(recording) {
        if (recording != null) {
            last = recording
        } else {
            val ended = last
            last = null
            if (ended != null && error == null && ended.length() > 0) {
                val id = ended.nameWithoutExtension
                val database = Database.get(context)
                val worth = withContext(Dispatchers.IO) {
                    database.projectOf(id) == null && database.projects().isNotEmpty()
                }
                model.reload()
                if (worth) asking = id
            }
        }
    }
    val id = asking ?: return
    if (adding) {
        NameDialog(
            title = stringResource(R.string.new_project),
            onDismiss = { adding = false },
            onDone = { name ->
                adding = false
                asking = null
                model.addProject(name) { created -> if (created != null) model.file(id, created) }
            }
        )
    } else {
        ProjectPicker(
            projects = model.projects,
            current = null,
            onPick = {
                asking = null
                model.file(id, it)
            },
            onNew = { adding = true },
            onDismiss = { asking = null },
            title = stringResource(R.string.file_after_recording),
            closeLabel = stringResource(R.string.not_now)
        )
    }
}
