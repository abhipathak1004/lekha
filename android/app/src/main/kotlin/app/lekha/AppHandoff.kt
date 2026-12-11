package app.lekha

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.lifecycle.compose.LifecycleResumeEffect

/** A chat app on the phone that takes shared text. Both were checked on the OnePlus 11. */
enum class ChatApp(val label: String, val packageName: String) {
    CLAUDE("Claude", "com.anthropic.claude"),
    GEMINI("Gemini", "com.google.android.apps.bard")
}

/** The chat apps that are installed. Needs the `queries` entries in the manifest. */
fun installedChatApps(context: Context): List<ChatApp> = ChatApp.entries.filter {
    context.packageManager.getLaunchIntentForPackage(it.packageName) != null
}

/** Open [app] with [text] ready to send. False if it cannot take it. */
fun sendToApp(context: Context, app: ChatApp, text: String): Boolean = try {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .setPackage(app.packageName)
        .putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(send)
    true
} catch (_: RuntimeException) {
    // The app is gone, or there is too much text for one hand-over.
    false
}

/** The text on the clipboard, read only when the user asked for it or came back from an app. */
fun clipboardText(context: Context): String = context.getSystemService(ClipboardManager::class.java)
    .primaryClip
    ?.takeIf { it.itemCount > 0 }
    ?.getItemAt(0)
    ?.coerceToText(context)
    ?.toString()
    .orEmpty()

/**
 * Send [prompt] to the Claude or Gemini app and take the reply back from the clipboard. Nothing
 * goes anywhere until the user taps an app. When they return after copying the reply, an
 * [accept]ed reply is used straight away; "Use the copied reply" does it by hand.
 */
@Composable
fun AppHandoff(prompt: String, accept: (String) -> Boolean, onReply: (String) -> Unit, prominent: Boolean) {
    val context = LocalContext.current
    val apps = remember { installedChatApps(context) }
    var waitingFor by rememberSaveable { mutableStateOf<String?>(null) }
    var before by rememberSaveable { mutableStateOf("") }
    var failed by rememberSaveable { mutableStateOf<String?>(null) }
    val full = Modifier.fillMaxWidth()

    LifecycleResumeEffect(waitingFor) {
        if (waitingFor != null) {
            val copied = clipboardText(context)
            if (copied.isNotBlank() && copied != before && accept(copied)) {
                waitingFor = null
                onReply(copied)
            }
        }
        onPauseOrDispose { }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEachIndexed { index, app ->
            val onClick = {
                before = clipboardText(context)
                failed = if (sendToApp(context, app, prompt)) null else app.label
                waitingFor = if (failed == null) app.label else null
            }
            val label = stringResource(R.string.send_to_named_app, app.label)
            if (prominent && index == 0) {
                Button(onClick = onClick, modifier = full) { Text(label) }
            } else {
                OutlinedButton(onClick = onClick, modifier = full) { Text(label) }
            }
        }
        if (apps.isEmpty()) {
            Text(
                stringResource(R.string.no_chat_app),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        waitingFor?.let {
            Text(stringResource(R.string.handoff_waiting, it), style = MaterialTheme.typography.bodySmall)
        }
        failed?.let { Warning(stringResource(R.string.handoff_failed, it)) }
        OutlinedButton(onClick = { onReply(clipboardText(context)) }, modifier = full) {
            Text(stringResource(R.string.use_copied_reply))
        }
    }
}
