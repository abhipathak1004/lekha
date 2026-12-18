package app.lekha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lekha.core.projects.BriefKind
import app.lekha.core.projects.BriefLine
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

/** A small colour pair per kind of line, as in the design. */
private fun kindColors(kind: BriefKind): Pair<Color, Color> = when (kind) {
    BriefKind.DECIDED -> Color(0xFF0F2A1C) to Color(0xFF86EFAC)
    BriefKind.OPEN -> Color(0xFF33260E) to Color(0xFFFCD34D)
    BriefKind.WAITING -> Color(0xFF1B2340) to Color(0xFF93C5FD)
    BriefKind.RAISE -> Color(0xFF23233A) to Color(0xFFC7D2FE)
}

@Composable
private fun kindLabel(kind: BriefKind) = stringResource(
    when (kind) {
        BriefKind.DECIDED -> R.string.kind_decided
        BriefKind.OPEN -> R.string.kind_open
        BriefKind.WAITING -> R.string.kind_waiting
        BriefKind.RAISE -> R.string.kind_raise
    }
)

/** A pill with the kind of a line: Decided, Open, Waiting or Raise. */
@Composable
fun KindPill(kind: BriefKind, modifier: Modifier = Modifier) {
    val (background, foreground) = kindColors(kind)
    Box(
        modifier = modifier.clip(
            RoundedCornerShape(13.dp)
        ).background(background).padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            kindLabel(kind),
            style = MaterialTheme.typography.labelMedium,
            color = foreground,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private val AVATARS = listOf(
    Color(0xFF4F46E5) to Color(0xFF2563EB),
    Color(0xFF7C3AED) to Color(0xFFC026D3),
    Color(0xFFB45309) to Color(0xFFC2410C),
    Color(0xFF0F766E) to Color(0xFF0369A1)
)

/** Projects: what the notes of each project's meetings say, and a short prep before the next call. */
@Composable
fun ProjectsScreen(model: ProjectsViewModel) {
    LaunchedEffect(Unit) { model.reload() }
    var adding by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    var removing by remember { mutableStateOf<Project?>(null) }
    var editing by remember { mutableStateOf<Project?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.tab_projects), style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(onClick = { adding = true }) { Text(stringResource(R.string.new_project)) }
            }
        }
        item {
            Text(
                stringResource(R.string.projects_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (model.cards.isEmpty()) {
            item { EmptyState(stringResource(R.string.no_projects), stringResource(R.string.no_projects_hint)) }
        }
        items(model.cards, key = { it.project.id }) { card ->
            val showing = open == card.project.id
            ProjectCardView(
                card = card,
                showing = showing,
                onToggle = { open = if (showing) null else card.project.id },
                onRemove = { removing = card.project },
                onEditContext = { editing = card.project }
            )
        }
    }
    if (adding) {
        NameDialog(
            title = stringResource(R.string.new_project),
            onDismiss = { adding = false },
            onDone = {
                adding = false
                model.addProject(it)
            }
        )
    }
    editing?.let { project ->
        ContextDialog(
            project = project,
            onDismiss = { editing = null },
            onDone = {
                model.setContext(project.id, it)
                editing = null
            }
        )
    }
    removing?.let { project ->
        Confirm(
            title = stringResource(R.string.remove_project_title, project.name),
            body = stringResource(R.string.remove_project_body),
            confirm = stringResource(R.string.remove),
            onDismiss = { removing = null },
            onConfirm = {
                removing = null
                open = null
                model.deleteProject(project.id)
            }
        )
    }
}

@Composable
private fun ProjectCardView(
    card: ProjectCard,
    showing: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onEditContext: () -> Unit
) {
    val (from, to) = AVATARS[(card.project.id % AVATARS.size).toInt()]
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, LekhaColors.Border)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(from, to))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        card.project.name.take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        card.project.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        card.numbers.lastMeeting?.let { stringResource(R.string.last_meeting, it.format(DAY)) }
                            ?: stringResource(R.string.no_meetings_yet),
                        style = MaterialTheme.typography.bodySmall,
                        color = LekhaColors.TextFaint
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.stat_todos), card.numbers.openTodos.toString(), Modifier.weight(1f))
                Stat(
                    stringResource(R.string.stat_decided),
                    card.numbers.decidedRecently.toString(),
                    Modifier.weight(1f)
                )
                Stat(stringResource(R.string.stat_meetings), card.numbers.meetings.toString(), Modifier.weight(1f))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    card.project.context.ifBlank { stringResource(R.string.project_context_empty) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (card.project.context.isBlank()) {
                        LekhaColors.TextFaint
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = if (showing) Int.MAX_VALUE else CONTEXT_PREVIEW_LINES,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                TextButton(onClick = onEditContext) {
                    val label = if (card.project.context.isBlank()) {
                        R.string.project_context_add
                    } else {
                        R.string.project_context_edit
                    }
                    Text(stringResource(label))
                }
            }
            if (showing) Prep(card.brief)
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth(),
                colors = if (showing) {
                    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                } else {
                    ButtonDefaults.buttonColors()
                },
                border = if (showing) BorderStroke(1.dp, LekhaColors.BorderStrong) else null
            ) {
                Text(stringResource(if (showing) R.string.hide_prep else R.string.prep_next_call))
            }
            if (showing) TextButton(onClick = onRemove) { Text(stringResource(R.string.remove_project)) }
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(LekhaColors.SurfaceRaised).padding(10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LekhaColors.TextFaint)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Prep(lines: List<BriefLine>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF101016))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.prep_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        if (lines.isEmpty()) {
            Text(
                stringResource(R.string.prep_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KindPill(line.kind, Modifier.size(width = 78.dp, height = 28.dp))
                Text(
                    line.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(top = 3.dp)
                )
            }
        }
    }
}

private const val CONTEXT_PREVIEW_LINES = 3

/** Edits what the user knows about a project; the Mac reads it when it writes notes for the project's meetings. */
@Composable
fun ContextDialog(project: Project, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by rememberSaveable(project.id) { mutableStateOf(project.context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.project_context_title, project.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.project_context_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MAX_PROJECT_CONTEXT) },
                    label = { Text(stringResource(R.string.project_context_label)) },
                    minLines = CONTEXT_MIN_LINES,
                    maxLines = CONTEXT_MAX_LINES,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onDone(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private const val CONTEXT_MIN_LINES = 5
private const val CONTEXT_MAX_LINES = 10

/** Asks for one short name. Used for new projects. */
@Composable
fun NameDialog(title: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_PROJECT_NAME) },
                singleLine = true,
                label = { Text(stringResource(R.string.project_name)) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onDone(text) }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Lets the user file a meeting under a project, or under none, or make a new project. */
@Composable
fun ProjectPicker(
    projects: List<Project>,
    current: Long?,
    onPick: (Long?) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.file_under),
    closeLabel: String = stringResource(R.string.close)
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                ChoiceRow(stringResource(R.string.no_project), current == null) { onPick(null) }
                projects.forEach { project -> ChoiceRow(project.name, current == project.id) { onPick(project.id) } }
                TextButton(onClick = onNew) { Text(stringResource(R.string.new_project)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(closeLabel) } }
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(
            if (selected) "✓  $label" else label,
            modifier = Modifier.fillMaxWidth(),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}
