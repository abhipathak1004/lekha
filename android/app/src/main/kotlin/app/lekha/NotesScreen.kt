package app.lekha

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lekha.core.notes.NotesParser
import app.lekha.core.notes.ParseQuality
import java.io.File
import java.time.LocalDate

/** Get notes for one meeting, check them, and save them. */
@Composable
fun NotesTab(model: NotesViewModel, recording: File, onSaved: () -> Unit) {
    if (model.meeting?.id != recording.nameWithoutExtension) return
    val draft = model.draft

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        model.error?.let { error ->
            item {
                Warning(stringResource(error.message))
                if (error.detail.isNotEmpty()) Secondary(error.detail)
            }
        }
        model.macJob?.let { job -> item { MacStatus(job, onReview = model::reviewMac, canReview = draft == null) } }
        if (draft == null) {
            val saved = model.saved
            if (saved != null) {
                item { SavedNotes(saved, model.meeting?.date) }
                item { HorizontalDivider() }
                item { Text(stringResource(R.string.new_notes), style = MaterialTheme.typography.titleMedium) }
            }
            item { GetNotes(model, recording) }
        } else {
            item {
                Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleMedium)
                when (draft.quality) {
                    ParseQuality.FORMATTED -> Text(stringResource(R.string.review_formatted))
                    ParseQuality.LOOSE -> Warning(stringResource(R.string.review_loose))
                    ParseQuality.NONE -> Warning(stringResource(R.string.review_none))
                }
            }
            items(draft.items) { DraftCard(it) }
            item {
                OutlinedButton(onClick = model::addItem) { Text(stringResource(R.string.add_item)) }
            }
            item {
                Text(stringResource(R.string.full_reply), style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(draft.raw, style = MaterialTheme.typography.bodySmall) }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { model.save(onSaved) }) { Text(stringResource(R.string.save)) }
                    TextButton(onClick = model::discard) { Text(stringResource(R.string.discard)) }
                }
            }
        }
    }
}

/** Saved notes as readable sections. Their tasks are on the Tasks tab. */
@Composable
private fun SavedNotes(raw: String, date: LocalDate?) {
    val notes = remember(raw, date) { NotesParser().parse(raw, date ?: LocalDate.now()) }
    val speaker = rememberSpeaker()
    val spoken = remember(notes) {
        if (notes.sections.isEmpty()) {
            raw
        } else {
            notes.sections.joinToString("\n\n") {
                "${it.title}. ${it.body.replace("•", "")}"
            }
        }
    }
    OutlinedButton(onClick = { if (speaker.speaking) speaker.stop() else speaker.speak(spoken) }) {
        Text(stringResource(if (speaker.speaking) R.string.stop_reading else R.string.read_aloud))
    }

    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (notes.quality != ParseQuality.FORMATTED || notes.sections.isEmpty()) {
                Text(raw)
            } else {
                notes.sections.forEach { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(section.title, style = MaterialTheme.typography.titleMedium)
                        Text(section.body, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** Which kind of notes to ask for. */
@Composable
private fun StylePicker(model: NotesViewModel) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.style), style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(model.style.name, modifier = Modifier.weight(1f))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                model.styles.forEach { style ->
                    DropdownMenuItem(
                        text = { Text(style.name) },
                        onClick = {
                            open = false
                            model.selectStyle(style)
                        }
                    )
                }
            }
        }
        Secondary(stringResource(if (model.style.producesTasks) R.string.style_tasks else R.string.style_no_tasks))
    }
}

/**
 * The ways to get notes. The first available is the filled button; the others are
 * outlined, so there is one clear next step.
 */
@Composable
private fun GetNotes(model: NotesViewModel, recording: File) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val ready = remember { settings.readyProviders() }
    val main = remember { settings.defaultProvider() }
    val localReady = remember { LocalModel.installed(context) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var shareFailed by remember { mutableStateOf(false) }
    val parts = model.prompts
    val full = Modifier.fillMaxWidth()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StylePicker(model)

        val local by LocalSummaryService.status.collectAsState()
        if (model.busy && local.running) {
            Text(
                if (local.steps == 0) {
                    stringResource(R.string.local_loading)
                } else {
                    stringResource(R.string.local_progress, local.step, local.steps)
                }
            )
            if (local.steps > 0) {
                LinearProgressIndicator(progress = { local.step / local.steps.toFloat() }, modifier = full)
            } else {
                LinearProgressIndicator(full)
            }
            Secondary(stringResource(R.string.local_keep_open))
            OutlinedButton(onClick = model::cancelLocal, modifier = full) { Text(stringResource(R.string.cancel)) }
        } else if (model.busy) {
            Text(stringResource(R.string.ai_waiting))
            LinearProgressIndicator(full)
        } else {
            if (localReady) {
                val onClick = { model.generateLocal() }
                if (main == null) {
                    Button(onClick = onClick, modifier = full) { Text(stringResource(R.string.create_on_phone)) }
                } else {
                    OutlinedButton(onClick = onClick, modifier = full) {
                        Text(stringResource(R.string.create_on_phone))
                    }
                }
                Secondary(stringResource(R.string.create_on_phone_hint))
            }
            ready.sortedBy { it != main }.forEach { provider ->
                val onClick = { confirm = provider.id }
                val label = stringResource(R.string.create_with, provider.label)
                if (provider == main) {
                    Button(onClick = onClick, modifier = full) { Text(label) }
                } else {
                    OutlinedButton(onClick = onClick, modifier = full) { Text(label) }
                }
                if (provider == main) Secondary(stringResource(R.string.model_line, settings.model(provider)))
            }
            if (ready.isEmpty() && !localReady) Secondary(stringResource(R.string.ai_no_key))
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(stringResource(R.string.use_an_app), style = MaterialTheme.typography.titleSmall)
        Secondary(stringResource(R.string.use_an_app_hint))
        AppHandoff(
            prompt = model.wholePrompt(),
            accept = { "LEKHA-NOTES" in it },
            onReply = model::paste,
            prominent = ready.isEmpty() && !localReady
        )
        val share = {
            shareFailed = !shareText(context, model.wholePrompt())
        }
        OutlinedButton(onClick = share, modifier = full) { Text(stringResource(R.string.send_to_app)) }
        if (shareFailed) Warning(stringResource(R.string.share_failed))
        parts.forEachIndexed { index, part ->
            val label = if (parts.size == 1) {
                stringResource(R.string.copy_prompt)
            } else {
                stringResource(R.string.copy_part, index + 1, parts.size)
            }
            OutlinedButton(onClick = { copyPrompt(context, part) }, modifier = full) { Text(label) }
        }
    }

    confirm?.let { id ->
        val provider = Provider.entries.first { it.id == id }
        // Every send is confirmed: this is the one time text leaves the phone.
        Confirm(
            title = stringResource(R.string.send_title),
            body = stringResource(R.string.send_body, settings.host(provider), settings.model(provider)),
            confirm = stringResource(R.string.send),
            onDismiss = { confirm = null },
            onConfirm = {
                confirm = null
                model.generate(provider)
            }
        )
    }
}

/** Offer the text to any app that takes shared text, such as the Gemini or Claude app. */
private fun shareText(context: Context, text: String): Boolean = try {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.send_to_app)))
    true
} catch (_: RuntimeException) {
    // Too much text for one hand-over, or no app to take it.
    false
}

@Composable
private fun Secondary(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DraftCard(item: DraftItem) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = item.include, onCheckedChange = { item.include = it })
                Text(stringResource(R.string.include))
            }
            OutlinedTextField(
                value = item.task,
                onValueChange = { item.task = it },
                label = { Text(stringResource(R.string.task)) },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = item.owner,
                onValueChange = { item.owner = it },
                label = { Text(stringResource(R.string.owner)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = item.due,
                onValueChange = { item.due = it },
                label = { Text(stringResource(R.string.due)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = item.mine, onCheckedChange = { item.mine = it })
                Text(stringResource(R.string.mine))
            }
        }
    }
}

private fun copyPrompt(context: Context, text: String) {
    val clip = ClipData.newPlainText("Sherpa", text)
    // Hides the transcript from the system's clipboard preview.
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** Where this recording is on the developer's Mac, and a way to review its notes once they are back. */
@Composable
private fun MacStatus(job: MacJob, onReview: () -> Unit, canReview: Boolean) {
    val text = when (job.status) {
        "sending" -> stringResource(R.string.mac_status_sending)
        "on_mac" -> stringResource(R.string.mac_status_on_mac)
        "ready" -> stringResource(R.string.mac_status_ready)
        "failed" -> stringResource(R.string.mac_status_failed, job.error)
        else -> return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (job.status == "failed") Warning(text) else Text(text, style = MaterialTheme.typography.bodyMedium)
        if (job.status == "ready" && canReview) {
            Button(onClick = onReview) { Text(stringResource(R.string.mac_review)) }
        }
    }
}
