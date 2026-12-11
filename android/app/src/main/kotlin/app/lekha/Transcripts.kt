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
    /** The files of `sherpa-onnx-whisper-turbo`, with their SHA-256, as downloaded on 8 Dec 2026. */
    val FILES = mapOf(
        "turbo-encoder.int8.onnx" to "b02dcdf54f348741e93fe732b67d933c8dcb6735655f710640143081db38878b",
        "turbo-decoder.int8.onnx" to "20accd02388482eb3a46bd615631adfdc85e1eb2c7db9ea3f02a40ffe6b81547",
        "turbo-tokens.txt" to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"
    )

    fun folder(context: Context) = File(context.filesDir, "models/whisper-turbo")

    fun installed(context: Context) = FILES.keys.all { File(folder(context), it).length() > 0 }

    fun remove(context: Context) {
        folder(context).deleteRecursively()
    }
}
