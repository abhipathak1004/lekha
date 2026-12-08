package app.lekha

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
        if (draft == null) {
            val saved = model.saved
            if (saved != null) {
                item { SavedNotes(saved, model.meeting?.date) }
                item { HorizontalDivider() }
                item { Text(stringResource(R.string.replace_notes), style = MaterialTheme.typography.titleMedium) }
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
    val sections = listOf(
        R.string.summary to notes.summary.replace("**", ""),
        R.string.decisions to notes.decisions.joinToString("\n") { "• $it" },
        R.string.open_questions to notes.openQuestions.joinToString("\n") { "• $it" }
    ).filter { it.second.isNotBlank() }

    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (notes.quality != ParseQuality.FORMATTED || sections.isEmpty()) {
                Text(raw)
            } else {
                sections.forEach { (title, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                        Text(body, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/**
 * The two routes. There is one filled button: Gemini when a key is saved,
 * otherwise the first step of copy and paste.
 */
@Composable
private fun GetNotes(model: NotesViewModel, recording: File) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val ready = remember { settings.hasApiKey }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val parts = model.prompts

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ready) {
            if (model.busy) {
                Text(stringResource(R.string.gemini_waiting))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.generate))
                }
                Secondary(stringResource(R.string.generate_with, settings.model))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        Text(stringResource(R.string.copy_paste_title), style = MaterialTheme.typography.titleSmall)
        Secondary(stringResource(R.string.copy_paste_hint))
        parts.forEachIndexed { index, part ->
            val label = if (parts.size == 1) {
                stringResource(R.string.copy_prompt)
            } else {
                stringResource(R.string.copy_part, index + 1, parts.size)
            }
            val full = Modifier.fillMaxWidth()
            if (ready) {
                OutlinedButton(onClick = { copyPrompt(context, part) }, modifier = full) { Text(label) }
            } else {
                Button(onClick = { copyPrompt(context, part) }, modifier = full) { Text(label) }
            }
        }
        OutlinedButton(onClick = { model.paste(clipboardText(context)) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.paste_reply))
        }
        if (!ready) Secondary(stringResource(R.string.gemini_no_key))
    }

    if (confirm) {
        // Every send is confirmed: this is the one time text leaves the phone.
        Confirm(
            title = stringResource(R.string.send_title),
            body = stringResource(R.string.send_body, settings.model),
            confirm = stringResource(R.string.send),
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                model.generate(Transcripts.text(context, recording))
            }
        )
    }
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
    val clip = ClipData.newPlainText("Lekha", text)
    // Hides the transcript from the system's clipboard preview.
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** Read only when the user taps "Paste". */
private fun clipboardText(context: Context): String = context.getSystemService(ClipboardManager::class.java)
    .primaryClip
    ?.takeIf { it.itemCount > 0 }
    ?.getItemAt(0)
    ?.coerceToText(context)
    ?.toString()
    .orEmpty()
