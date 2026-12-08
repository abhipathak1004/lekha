package app.lekha

import android.content.Context
import app.lekha.core.Wav
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Audio files in app-private storage. */
object Recordings {
    private val NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    private fun folder(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }

    fun newFile(context: Context): File = File(folder(context), "${LocalDateTime.now().format(NAME)}.wav")

    /** Newest first. [active] is the file being written, which is left out. */
    fun list(context: Context, active: File?): List<File> = folder(context)
        .listFiles { file -> file.extension == "wav" && file != active }
        .orEmpty()
        .sortedByDescending { it.name }

    /** Fix the headers of recordings that were cut off. */
    fun repair(context: Context, active: File?) {
        list(context, active).forEach(Wav::repair)
    }
}
