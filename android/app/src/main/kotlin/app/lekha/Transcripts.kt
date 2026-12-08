package app.lekha

import android.content.Context
import java.io.File

/** Where transcripts live. Their text is never logged. */
object Transcripts {
    private fun folder(context: Context) = File(context.filesDir, "transcripts").apply { mkdirs() }

    fun text(context: Context, recording: File) = File(folder(context), "${recording.nameWithoutExtension}.txt")

    /** Timing and memory figures; no transcript content. */
    fun stats(context: Context, recording: File) = File(folder(context), "${recording.nameWithoutExtension}.json")

    fun delete(context: Context, recording: File) {
        text(context, recording).delete()
        stats(context, recording).delete()
    }
}

/** The speech model, copied into app storage. */
object SpeechModel {
    private val FILES = listOf("turbo-encoder.int8.onnx", "turbo-decoder.int8.onnx", "turbo-tokens.txt")

    fun folder(context: Context) = File(context.filesDir, "models/whisper-turbo")

    fun installed(context: Context) = FILES.all { File(folder(context), it).length() > 0 }
}
