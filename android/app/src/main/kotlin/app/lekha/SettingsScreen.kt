package app.lekha

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.lekha.core.ai.OpenAiCompatible
import app.lekha.core.mac.MacAddress
import app.lekha.core.notes.PromptPresets
import app.lekha.core.notes.PromptStyle
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val database = remember { Database.get(context) }
    var names by rememberSaveable { mutableStateOf(settings.myNames) }
    // Bumped when a key or choice changes, to redraw what depends on it.
    var revision by remember { mutableIntStateOf(0) }
    var styles by remember { mutableStateOf(emptyList<PromptStyle>()) }
    var editing by remember { mutableStateOf<PromptStyle?>(null) }

    suspend fun loadStyles() {
        styles = withContext(Dispatchers.IO) { database.styles() }
    }
    LaunchedEffect(Unit) { loadStyles() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = names,
            onValueChange = {
                names = it
                settings.myNames = it
            },
            label = { Text(stringResource(R.string.my_names)) },
            supportingText = { Text(stringResource(R.string.my_names_hint)) },
            modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()
        WordFixes(settings)

        HorizontalDivider()
        SpeechModelSection()
        HorizontalDivider()
        LocalModelSection()

        HorizontalDivider()
        MacSection(settings)

        HorizontalDivider()
        BackupSection()

        HorizontalDivider()
        RecordingSection(settings)

        HorizontalDivider()
        QuickStart()

        HorizontalDivider()
        ReminderSettings(settings)

        HorizontalDivider()
        Text(stringResource(R.string.styles_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.styles_hint), style = MaterialTheme.typography.bodySmall)
        styles.forEach { style ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { editing = style }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(style.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(if (style.producesTasks) R.string.style_tasks else R.string.style_no_tasks),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(stringResource(R.string.edit), color = MaterialTheme.colorScheme.primary)
            }
        }
        OutlinedButton(
            onClick = {
                editing = PromptStyle("custom-${UUID.randomUUID()}", "", "", producesTasks = false)
            }
        ) { Text(stringResource(R.string.new_style)) }

        HorizontalDivider()
        Text(stringResource(R.string.services_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.services_hint), style = MaterialTheme.typography.bodySmall)
        Provider.entries.forEach { provider ->
            ProviderSection(settings, provider, revision) { revision++ }
        }
        DefaultProvider(settings, revision) { revision++ }
    }

    editing?.let { style ->
        StyleEditor(
            style = style,
            isNew = styles.none { it.id == style.id },
            onClose = { editing = null },
            onSave = {
                database.saveStyle(it)
                editing = null
            },
            onRemove = {
                database.deleteStyle(style.id)
                editing = null
            }
        )
    }
    LaunchedEffect(editing) { if (editing == null) loadStyles() }
}

@Composable
private fun ProviderSection(settings: Settings, provider: Provider, revision: Int, onChanged: () -> Unit) {
    var model by rememberSaveable(provider.id) { mutableStateOf(settings.model(provider)) }
    var address by rememberSaveable(provider.id) { mutableStateOf(settings.openAiAddress) }
    // Not "saveable": a key must not end up in the saved instance state.
    val key = remember(provider.id) { TextFieldState() }
    val hasKey = remember(revision) { settings.hasApiKey(provider) }
    val ready = remember(revision) { settings.isReady(provider) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(provider.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                stringResource(
                    when {
                        ready -> R.string.provider_ready
                        hasKey -> R.string.provider_check
                        else -> R.string.provider_off
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(stringResource(terms(provider)), style = MaterialTheme.typography.bodySmall)
        if (provider == Provider.OPENAI) {
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it
                    if (OpenAiCompatible.endpoint(it) != null) settings.openAiAddress = it
                    onChanged()
                },
                label = { Text(stringResource(R.string.address)) },
                supportingText = { Text(stringResource(R.string.address_hint)) },
                isError = OpenAiCompatible.endpoint(address) == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                if (settings.isValidModel(provider, it)) settings.setModel(provider, it)
                onChanged()
            },
            label = { Text(stringResource(R.string.model_name)) },
            isError = !settings.isValidModel(provider, model),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedSecureTextField(
            state = key,
            label = { Text(stringResource(if (hasKey) R.string.api_key_replace else R.string.api_key)) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                enabled = key.text.isNotBlank(),
                onClick = {
                    settings.saveApiKey(provider, key.text.toString())
                    key.clearText()
                    onChanged()
                }
            ) { Text(stringResource(R.string.save_key)) }
            if (hasKey) {
                TextButton(
                    onClick = {
                        settings.removeApiKey(provider)
                        onChanged()
                    }
                ) { Text(stringResource(R.string.remove_key)) }
            }
        }
        HorizontalDivider()
    }
}

private fun terms(provider: Provider) = when (provider) {
    Provider.GEMINI -> R.string.terms_gemini
    Provider.CLAUDE -> R.string.terms_claude
    Provider.OPENAI -> R.string.terms_openai
}

/** Which service the main button uses, once more than one is ready. */
@Composable
private fun DefaultProvider(settings: Settings, revision: Int, onChanged: () -> Unit) {
    val ready = remember(revision) { settings.readyProviders() }
    if (ready.size < 2) return
    val current = remember(revision) { settings.defaultProvider() }
    Column {
        Text(stringResource(R.string.default_service), style = MaterialTheme.typography.titleSmall)
        ready.forEach { provider ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    settings.chosenProvider = provider
                    onChanged()
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = provider == current, onClick = null, modifier = Modifier.padding(12.dp))
                Text(provider.label)
            }
        }
    }
}

/** Edit a note style: its name, its instructions and whether it makes tasks. */
@Composable
private fun StyleEditor(
    style: PromptStyle,
    isNew: Boolean,
    onClose: () -> Unit,
    onSave: (PromptStyle) -> Unit,
    onRemove: () -> Unit
) {
    var name by rememberSaveable(style.id) { mutableStateOf(style.name) }
    var text by rememberSaveable(style.id) { mutableStateOf(style.instructions) }
    var tasks by rememberSaveable(style.id) { mutableStateOf(style.producesTasks) }
    val stored = remember(style.id) { !isNew }
    val canSave = name.isNotBlank() && text.isNotBlank()

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(if (isNew) R.string.new_style else R.string.edit_style),
                    style = MaterialTheme.typography.headlineSmall
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.style_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Switch(checked = tasks, onCheckedChange = { tasks = it })
                    Text(stringResource(R.string.style_makes_tasks), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.instructions)) },
                    supportingText = { Text(stringResource(R.string.instructions_hint)) },
                    minLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        enabled = canSave,
                        onClick = { onSave(style.copy(name = name, instructions = text, producesTasks = tasks)) }
                    ) { Text(stringResource(R.string.save)) }
                    TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
                    // A built-in style goes back to how it came; your own is removed.
                    if (stored && (!style.builtIn || style.isEdited())) {
                        TextButton(onClick = onRemove) {
                            Text(stringResource(if (style.builtIn) R.string.reset_style else R.string.delete))
                        }
                    }
                }
            }
        }
    }
}

/** True if this built-in style differs from how the app ships it. */
private fun PromptStyle.isEdited(): Boolean = PromptPresets.all.firstOrNull { it.id == id }?.let { it != this } == true

@Composable
private fun ReminderSettings(settings: Settings) {
    val context = LocalContext.current
    var morningOn by remember { mutableStateOf(settings.morningOn) }
    var morning by remember { mutableStateOf(settings.morningTime) }
    var eveningOn by remember { mutableStateOf(settings.eveningOn) }
    var evening by remember { mutableStateOf(settings.eveningTime) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.reminders_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.reminders_hint), style = MaterialTheme.typography.bodySmall)
        TimeSetting(
            label = stringResource(R.string.morning_plan_label),
            on = morningOn,
            time = morning,
            valid = settings.parseTime(morning) != null,
            onOn = {
                morningOn = it
                settings.morningOn = it
                Reminders.reschedule(context)
            },
            onTime = {
                morning = it
                if (settings.parseTime(it) != null) settings.morningTime = it.trim()
                Reminders.reschedule(context)
            }
        )
        TimeSetting(
            label = stringResource(R.string.evening_label),
            on = eveningOn,
            time = evening,
            valid = settings.parseTime(evening) != null,
            onOn = {
                eveningOn = it
                settings.eveningOn = it
                Reminders.reschedule(context)
            },
            onTime = {
                evening = it
                if (settings.parseTime(it) != null) settings.eveningTime = it.trim()
                Reminders.reschedule(context)
            }
        )
    }
}

@Composable
private fun TimeSetting(
    label: String,
    on: Boolean,
    time: String,
    valid: Boolean,
    onOn: (Boolean) -> Unit,
    onTime: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(checked = on, onCheckedChange = onOn)
        Text(label, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = time,
            onValueChange = onTime,
            enabled = on,
            isError = on && !valid,
            singleLine = true,
            label = { Text(stringResource(R.string.time_label)) },
            modifier = Modifier.width(140.dp)
        )
    }
}

@Composable
private fun RecordingSection(settings: Settings) {
    val context = LocalContext.current
    var quiet by remember { mutableStateOf(settings.quiet) }
    var volumeOn by remember { mutableStateOf(VolumeKeyService.enabled(context)) }
    // Back from Android's accessibility settings: look again.
    LifecycleResumeEffect(Unit) {
        volumeOn = VolumeKeyService.enabled(context)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recording_title), style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.quiet_title), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.quiet_hint), style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = quiet,
                onCheckedChange = {
                    quiet = it
                    settings.quiet = it
                }
            )
        }
        Text(stringResource(R.string.volume_title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.volume_hint), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(if (volumeOn) R.string.volume_on else R.string.volume_off),
            style = MaterialTheme.typography.bodySmall,
            color = if (volumeOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        ) { Text(stringResource(R.string.volume_open)) }
    }
}

@Composable
private fun QuickStart() {
    val context = LocalContext.current
    var message by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.quick_start), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.quick_start_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { if (!Widgets.requestPin(context)) message = R.string.widget_unsupported }
            ) { Text(stringResource(R.string.add_widget)) }
            OutlinedButton(
                onClick = {
                    RecordTileService.requestAdd(context) {
                        message = if (it) R.string.tile_added else R.string.tile_not_added
                    }
                }
            ) { Text(stringResource(R.string.add_tile)) }
        }
        message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SpeechModelSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(SpeechModel.installed(context)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var result by remember { mutableStateOf<ImportResult?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        result = null
        progress = 0f
        scope.launch {
            val outcome = ModelImport.import(context, tree) { _, done, total ->
                progress = if (total > 0) done.toFloat() / total else null
            }
            progress = null
            result = outcome
            installed = SpeechModel.installed(context)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.speech_model), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(if (installed) R.string.speech_model_installed else R.string.speech_model_missing_hint),
            style = MaterialTheme.typography.bodySmall
        )
        if (progress != null) {
            LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pick.launch(null) }) {
                    Text(stringResource(if (installed) R.string.speech_model_replace else R.string.speech_model_choose))
                }
                if (installed) {
                    TextButton(
                        onClick = {
                            SpeechModel.remove(context)
                            installed = false
                        }
                    ) { Text(stringResource(R.string.remove_model)) }
                }
            }
        }
        when (val outcome = result) {
            ImportResult.Done -> Text(stringResource(R.string.import_done), style = MaterialTheme.typography.bodySmall)

            is ImportResult.Missing -> Warning(
                stringResource(R.string.import_missing, outcome.names.joinToString(", "))
            )

            is ImportResult.Corrupt -> Warning(stringResource(R.string.import_corrupt, outcome.name))

            ImportResult.Failed -> Warning(stringResource(R.string.import_failed))

            null -> Unit
        }
    }
}

@Composable
private fun LocalModelSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(LocalModel.installed(context)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var result by remember { mutableStateOf<ImportResult?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file == null) return@rememberLauncherForActivityResult
        result = null
        progress = 0f
        scope.launch {
            result = LocalModel.import(context, file) { done, total ->
                progress = if (total > 0) done.toFloat() / total else null
            }
            progress = null
            installed = LocalModel.installed(context)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.local_model), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                if (installed) R.string.local_model_installed else R.string.local_model_hint,
                LocalModel.NAME
            ),
            style = MaterialTheme.typography.bodySmall
        )
        if (progress != null) {
            LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) {
                    Text(
                        stringResource(
                            if (installed) R.string.speech_model_replace_file else R.string.local_model_choose
                        )
                    )
                }
                if (installed) {
                    TextButton(
                        onClick = {
                            LocalModel.remove(context)
                            installed = false
                        }
                    ) { Text(stringResource(R.string.remove_model)) }
                }
            }
        }
        when (val outcome = result) {
            ImportResult.Done -> Text(stringResource(R.string.import_done), style = MaterialTheme.typography.bodySmall)
            is ImportResult.Corrupt -> Warning(stringResource(R.string.import_corrupt, outcome.name))
            ImportResult.Failed -> Warning(stringResource(R.string.import_failed))
            else -> Unit
        }
    }
}

@Composable
private fun WordFixes(settings: Settings) {
    var fixes by rememberSaveable { mutableStateOf(settings.wordFixes) }
    OutlinedTextField(
        value = fixes,
        onValueChange = {
            fixes = it
            settings.wordFixes = it
        },
        label = { Text(stringResource(R.string.word_fixes)) },
        supportingText = { Text(stringResource(R.string.word_fixes_hint)) },
        minLines = 3,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BackupSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<Int?>(null) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        scope.launch {
            message =
                if (BackupFiles.save(context, target)) R.string.backup_saved else R.string.backup_failed
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        pendingRestore = source
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { save.launch("lekha-backup.zip") }) { Text(stringResource(R.string.backup_save)) }
            OutlinedButton(onClick = { restore.launch(arrayOf("application/zip")) }) {
                Text(stringResource(R.string.backup_restore))
            }
        }
        message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
    }

    pendingRestore?.let { source ->
        Confirm(
            title = stringResource(R.string.backup_restore_title),
            body = stringResource(R.string.backup_restore_body),
            confirm = stringResource(R.string.backup_restore),
            onDismiss = { pendingRestore = null },
            onConfirm = {
                pendingRestore = null
                scope.launch {
                    message =
                        if (BackupFiles.restore(context, source)) R.string.backup_restored else R.string.backup_failed
                }
            }
        )
    }
}

/** Send recordings to the developer's own Mac over Tailscale. Off until turned on and confirmed. */
@Composable
private fun MacSection(settings: Settings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(settings.macOn) }
    var address by rememberSaveable { mutableStateOf(settings.macAddress) }
    var local by rememberSaveable { mutableStateOf(settings.macLocal) }
    val parsedLocal = MacAddress.parseLocal(local)
    val token = remember { TextFieldState() }
    var hasToken by remember { mutableStateOf(settings.macToken() != null) }
    var confirming by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val parsed = MacAddress.parse(address)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.mac_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.mac_hint), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = local,
            onValueChange = {
                local = it
                settings.macLocal = it
                message = null
            },
            label = { Text(stringResource(R.string.mac_local)) },
            supportingText = {
                Text(
                    stringResource(
                        if (local.isBlank() || parsedLocal != null) R.string.mac_local_hint else R.string.mac_local_bad
                    )
                )
            },
            isError = local.isNotBlank() && parsedLocal == null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = address,
            onValueChange = {
                address = it
                settings.macAddress = it
                message = null
            },
            label = { Text(stringResource(R.string.mac_address)) },
            supportingText = {
                Text(
                    stringResource(
                        if (address.isBlank() ||
                            parsed != null
                        ) {
                            R.string.mac_address_hint
                        } else {
                            R.string.mac_address_bad
                        }
                    )
                )
            },
            isError = address.isNotBlank() && parsed == null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedSecureTextField(
            state = token,
            label = { Text(stringResource(if (hasToken) R.string.mac_token_saved else R.string.mac_token)) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                enabled = token.text.isNotBlank(),
                onClick = {
                    settings.saveMacToken(token.text.toString())
                    token.clearText()
                    hasToken = true
                    message = null
                }
            ) { Text(stringResource(R.string.mac_save_token)) }
            if (hasToken) {
                TextButton(
                    onClick = {
                        settings.removeMacToken()
                        hasToken = false
                        on = false
                        settings.macOn = false
                        MacSync.schedule(context)
                    }
                ) { Text(stringResource(R.string.mac_remove_token)) }
            }
            OutlinedButton(
                enabled = (parsed != null || parsedLocal != null) && hasToken && !testing,
                onClick = {
                    testing = true
                    scope.launch {
                        message = MacSync.test(context)
                        testing = false
                    }
                }
            ) { Text(stringResource(R.string.mac_test)) }
        }
        message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(
                checked = on,
                enabled = on || ((parsed != null || parsedLocal != null) && hasToken),
                onCheckedChange = { wanted ->
                    if (wanted) {
                        confirming = true
                    } else {
                        on = false
                        settings.macOn = false
                        MacSync.schedule(context)
                    }
                }
            )
            Text(stringResource(R.string.mac_switch), style = MaterialTheme.typography.bodyLarge)
        }
    }

    if (confirming && (parsed != null || parsedLocal != null)) {
        Confirm(
            title = stringResource(R.string.mac_confirm_title),
            body = stringResource(
                R.string.mac_confirm_body,
                listOfNotNull(parsedLocal?.host, parsed?.host).joinToString(" / ")
            ),
            confirm = stringResource(R.string.mac_confirm_yes),
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                on = true
                settings.macOn = true
                MacSync.schedule(context)
                MacSync.fetchNow(context)
            }
        )
    }
}
