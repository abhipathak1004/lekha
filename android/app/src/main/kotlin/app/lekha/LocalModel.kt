package app.lekha

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The summarising model kept on the phone: Qwen3 4B, 4-bit, as one file. */
object LocalModel {
    const val NAME = "Qwen3-4B-Q4_K_M.gguf"
    const val SHA256 = "7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5"

    private fun folder(context: Context) = File(context.filesDir, "models/qwen3-4b")

    fun file(context: Context) = File(folder(context), NAME)

    fun installed(context: Context) = file(context).length() > 0

    fun remove(context: Context) {
        folder(context).deleteRecursively()
    }

    /** Copy the file the user picked, and keep it only if it is the expected model. */
    suspend fun import(context: Context, source: Uri, onProgress: (done: Long, total: Long) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            val partial = File(file(context).path + ".part")
            try {
                folder(context).mkdirs()
                val total = context.contentResolver.openAssetFileDescriptor(source, "r")?.use { it.length } ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                val input = context.contentResolver.openInputStream(source) ?: throw IOException("cannot read")
                var done = 0L
                input.use { from ->
                    partial.outputStream().use { to ->
                        val buffer = ByteArray(1 shl 20)
                        while (true) {
                            val count = from.read(buffer)
                            if (count < 0) break
                            to.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            done += count
                            onProgress(done, total)
                        }
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != SHA256) {
                    partial.delete()
                    ImportResult.Corrupt(NAME)
                } else if (partial.renameTo(file(context))) {
                    ImportResult.Done
                } else {
                    ImportResult.Failed
                }
            } catch (_: IOException) {
                partial.delete()
                ImportResult.Failed
            } catch (_: SecurityException) {
                partial.delete()
                ImportResult.Failed
            }
        }
}
