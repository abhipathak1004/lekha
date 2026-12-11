package app.lekha

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Reads text aloud with the phone's own voice. Nothing leaves the phone. */
class Speaker(context: Context) {
    private var ready = false
    private var engine: TextToSpeech? = null
    var speaking by mutableStateOf(false)
        private set

    init {
        engine = TextToSpeech(context) { status -> ready = status == TextToSpeech.SUCCESS }
    }

    fun speak(text: String) {
        val tts = engine?.takeIf { ready } ?: return
        val devanagari = text.any { it in 'ऀ'..'ॿ' }
        tts.language = if (devanagari) Locale.forLanguageTag("hi-IN") else Locale.getDefault()
        tts.stop()
        // One request is limited in length, so read it in pieces.
        val limit = TextToSpeech.getMaxSpeechInputLength() - 100
        val pieces = text.chunked(limit.coerceAtLeast(500))
        speaking = true
        pieces.forEachIndexed { index, piece ->
            tts.speak(piece, if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "lekha-$index")
        }
        tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId == "lekha-${pieces.lastIndex}") speaking = false
            }

            @Deprecated("Required by the interface")
            override fun onError(utteranceId: String?) {
                speaking = false
            }
        })
    }

    fun stop() {
        engine?.stop()
        speaking = false
    }

    fun shutdown() {
        engine?.shutdown()
        engine = null
    }
}

@Composable
fun rememberSpeaker(): Speaker {
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}
