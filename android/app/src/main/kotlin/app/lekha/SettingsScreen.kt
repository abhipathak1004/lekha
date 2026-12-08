package app.lekha

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lekha.core.gemini.Gemini

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var names by rememberSaveable { mutableStateOf(settings.myNames) }
    var model by rememberSaveable { mutableStateOf(settings.model) }
    // Not "saveable": the key must not end up in the saved instance state.
    val key = remember { TextFieldState() }
    var hasKey by remember { mutableStateOf(settings.hasApiKey) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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

        Text(stringResource(R.string.gemini_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.gemini_terms), style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                if (Gemini.isValidModel(it.trim())) settings.model = it
            },
            label = { Text(stringResource(R.string.model_name)) },
            isError = !Gemini.isValidModel(model.trim()),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(stringResource(if (hasKey) R.string.key_saved else R.string.key_none))
        OutlinedSecureTextField(
            state = key,
            label = { Text(stringResource(R.string.api_key)) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                enabled = key.text.isNotBlank(),
                onClick = {
                    settings.saveApiKey(key.text.toString())
                    key.clearText()
                    hasKey = settings.hasApiKey
                }
            ) { Text(stringResource(R.string.save_key)) }
            if (hasKey) {
                TextButton(
                    onClick = {
                        settings.removeApiKey()
                        hasKey = false
                    }
                ) { Text(stringResource(R.string.remove_key)) }
            }
        }
    }
}
