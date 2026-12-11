package app.lekha

import android.content.Context
import android.net.Uri
import app.lekha.core.backup.DATABASE_ENTRY
import app.lekha.core.backup.TRANSCRIPT_FOLDER
import app.lekha.core.backup.isSafeBackupEntry
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A backup is one zip of the database and the transcripts. Recordings, keys and
 * settings are left out: keys must never be written to a file you might share.
 */
object BackupFiles {
    suspend fun save(context: Context, target: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val output = context.contentResolver.openOutputStream(target) ?: return@withContext false
            ZipOutputStream(output.buffered()).use { zip ->
                add(zip, DATABASE_ENTRY, context.getDatabasePath("lekha.db"))
                Transcripts.folder(context).listFiles().orEmpty().forEach { add(zip, TRANSCRIPT_FOLDER + it.name, it) }
            }
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun add(zip: ZipOutputStream, name: String, file: File) {
        if (!file.isFile) return
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    /** Replace the database and transcripts with those in the backup. The app must be reopened after. */
    suspend fun restore(context: Context, source: Uri): Boolean = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "restore").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val input = context.contentResolver.openInputStream(source) ?: return@withContext false
            var foundDatabase = false
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory || !isSafeBackupEntry(entry.name)) continue
                    val target = File(staging, entry.name).apply { parentFile?.mkdirs() }
                    target.outputStream().use { zip.copyTo(it) }
                    if (entry.name == DATABASE_ENTRY) foundDatabase = true
                }
            }
            if (!foundDatabase) return@withContext false

            Database.get(context).closeForRestore()
            val database = context.getDatabasePath("lekha.db")
            File(staging, DATABASE_ENTRY).copyTo(database, overwrite = true)
            File(database.path + "-journal").delete()
            val transcripts = Transcripts.folder(context)
            File(staging, TRANSCRIPT_FOLDER).listFiles().orEmpty().forEach {
                it.copyTo(File(transcripts, it.name), overwrite = true)
            }
            SearchIndex.markStale()
            true
        } catch (_: IOException) {
            false
        } finally {
            staging.deleteRecursively()
        }
    }
}
