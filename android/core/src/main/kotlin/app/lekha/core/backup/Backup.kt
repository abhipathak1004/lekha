package app.lekha.core.backup

/** The files a backup holds. Audio is left out on purpose. */
const val DATABASE_ENTRY = "lekha.db"
const val TRANSCRIPT_FOLDER = "transcripts/"

/** Whether a name in a backup file may be restored. Refuses anything that could escape the folder. */
fun isSafeBackupEntry(name: String): Boolean {
    if (name == DATABASE_ENTRY) return true
    if (!name.startsWith(TRANSCRIPT_FOLDER)) return false
    val file = name.removePrefix(TRANSCRIPT_FOLDER)
    return file.isNotEmpty() && '/' !in file && '\\' !in file && ".." !in file &&
        (file.endsWith(".txt") || file.endsWith(".json"))
}
