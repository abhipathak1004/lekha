package app.lekha

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How an import ended. */
sealed interface ImportResult {
    data object Done : ImportResult

    /** These files were not in the folder you chose. */
    data class Missing(val names: List<String>) : ImportResult

    /** The copy does not match the model that Lekha expects. */
    data class Corrupt(val name: String) : ImportResult

    data object Failed : ImportResult
}

/** Copy the speech model from a folder the user picked, checking every file. */
object ModelImport {
    private class Entry(val name: String, val uri: Uri, val isFolder: Boolean, val size: Long)

    suspend fun import(
        context: Context,
        tree: Uri,
        onProgress: (name: String, done: Long, total: Long) -> Unit
    ): ImportResult = withContext(Dispatchers.IO) {
        try {
            val root = DocumentsContract.getTreeDocumentId(tree)
            val found = locate(context, tree, root)
            val missing = SpeechModel.FILES.keys.filter { it !in found }
            if (missing.isNotEmpty()) return@withContext ImportResult.Missing(missing)

            val target = SpeechModel.folder(context).apply { mkdirs() }
            for ((name, expected) in SpeechModel.FILES) {
                val entry = found.getValue(name)
                if (!copy(context, entry, File(target, name), expected, onProgress)) {
                    SpeechModel.remove(context)
                    return@withContext ImportResult.Corrupt(name)
                }
            }
            ImportResult.Done
        } catch (_: IOException) {
            SpeechModel.remove(context)
            ImportResult.Failed
        } catch (_: SecurityException) {
            ImportResult.Failed
        } catch (_: IllegalArgumentException) {
            ImportResult.Failed
        }
    }

    /** The wanted files, in the chosen folder or one folder down. */
    private fun locate(context: Context, tree: Uri, root: String): Map<String, Entry> {
        val top = children(context, tree, root)
        val direct = top.filter { !it.isFolder && it.name in SpeechModel.FILES }
        if (direct.size == SpeechModel.FILES.size) return direct.associateBy { it.name }
        val inside = top.filter {
            it.isFolder
        }.flatMap { children(context, tree, DocumentsContract.getDocumentId(it.uri)) }
        return (direct + inside.filter { !it.isFolder && it.name in SpeechModel.FILES }).associateBy { it.name }
    }

    private fun children(context: Context, tree: Uri, parentId: String): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        return context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        Entry(
                            name = cursor.getString(1),
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0)),
                            isFolder = cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                            size = cursor.getLong(3)
                        )
                    )
                }
            }
        }.orEmpty()
    }

    private fun copy(
        context: Context,
        entry: Entry,
        destination: File,
        expected: String,
        onProgress: (String, Long, Long) -> Unit
    ): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        val partial = File(destination.path + ".part")
        var done = 0L
        val input = context.contentResolver.openInputStream(entry.uri) ?: throw IOException("cannot read ${entry.name}")
        input.use { source ->
            partial.outputStream().use { sink ->
                val buffer = ByteArray(1 shl 20)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    sink.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    done += count
                    onProgress(entry.name, done, entry.size)
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != expected) {
            partial.delete()
            return false
        }
        return partial.renameTo(destination)
    }
}
