package app.lekha

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import app.lekha.core.notes.ActionItem
import app.lekha.core.notes.Change
import app.lekha.core.notes.PromptPresets
import app.lekha.core.notes.PromptStyle
import app.lekha.core.notes.Task
import app.lekha.core.notes.mergeReviewed
import app.lekha.core.notes.normalizeTask
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Notes and to-dos. A meeting is identified by its recording's name; deleting the
 * recording keeps its notes and tasks.
 */
class Database private constructor(context: Context) : SQLiteOpenHelper(context, "lekha.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE notes (
                 meeting_id TEXT PRIMARY KEY,
                 markdown   TEXT NOT NULL,
                 source     TEXT NOT NULL,
                 updated_at TEXT NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE tasks (
                 id         INTEGER PRIMARY KEY AUTOINCREMENT,
                 meeting_id TEXT,
                 text       TEXT NOT NULL,
                 norm_text  TEXT NOT NULL,
                 owner      TEXT,
                 is_mine    INTEGER NOT NULL DEFAULT 0,
                 due_date   TEXT,
                 done_at    TEXT,
                 created_at TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX tasks_meeting ON tasks(meeting_id)")
        createTitles(db)
        createStyles(db)
    }

    // Version 2 added meeting names. Existing notes and tasks are kept.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createTitles(db)
        if (oldVersion < 3) createStyles(db)
    }

    private fun createStyles(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE styles (
                 id           TEXT PRIMARY KEY,
                 name         TEXT NOT NULL,
                 instructions TEXT NOT NULL,
                 makes_tasks  INTEGER NOT NULL)"""
        )
    }

    /** The built-in styles, with the user's edits applied, then the user's own. */
    fun styles(): List<PromptStyle> {
        val stored = query("SELECT id, name, instructions, makes_tasks FROM styles ORDER BY rowid", emptyArray()) {
            PromptStyle(it.getString(0), it.getString(1), it.getString(2), it.getInt(3) != 0)
        }.associateBy { it.id }
        val builtIn = PromptPresets.all.map { preset -> stored[preset.id]?.copy(builtIn = true) ?: preset }
        return builtIn + stored.values.filter { it.id !in PromptPresets.all.map(PromptStyle::id) }
    }

    fun saveStyle(style: PromptStyle) {
        val row = ContentValues().apply {
            put("id", style.id)
            put("name", style.name.trim())
            put("instructions", style.instructions.trim())
            put("makes_tasks", if (style.producesTasks) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("styles", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Deletes your own style, or puts a built-in one back to how it came. */
    fun deleteStyle(id: String) {
        writableDatabase.delete("styles", "id = ?", arrayOf(id))
    }

    private fun createTitles(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE meetings (meeting_id TEXT PRIMARY KEY, title TEXT NOT NULL)")
    }

    /** Names the user gave to meetings. */
    fun titles(): Map<String, String> =
        query("SELECT meeting_id, title FROM meetings", emptyArray()) { it.getString(0) to it.getString(1) }.toMap()

    /** A blank [title] goes back to the default name. */
    fun rename(meetingId: String, title: String) {
        if (title.isBlank()) {
            writableDatabase.delete("meetings", "meeting_id = ?", arrayOf(meetingId))
            return
        }
        val row = ContentValues().apply {
            put("meeting_id", meetingId)
            put("title", title.trim())
        }
        writableDatabase.insertWithOnConflict("meetings", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun meetingsWithNotes(): Set<String> =
        query("SELECT meeting_id FROM notes", emptyArray()) { it.getString(0) }.toSet()

    fun tasks(): List<Task> = query("SELECT * FROM tasks ORDER BY id", emptyArray(), ::task)

    fun notes(meetingId: String): String? =
        query("SELECT markdown FROM notes WHERE meeting_id = ?", arrayOf(meetingId)) { it.getString(0) }
            .firstOrNull()

    /** Save reviewed notes and their tasks together. */
    fun save(meetingId: String, markdown: String, source: String, items: List<ActionItem>) {
        writableDatabase.transaction {
            val now = LocalDateTime.now().toString()
            val note = ContentValues().apply {
                put("meeting_id", meetingId)
                put("markdown", markdown)
                put("source", source)
                put("updated_at", now)
            }
            insertWithOnConflict("notes", null, note, SQLiteDatabase.CONFLICT_REPLACE)
            val existing = tasks().filter { it.meetingId == meetingId }
            for (change in mergeReviewed(existing, items)) {
                when (change) {
                    is Change.Insert -> insertOrThrow(
                        "tasks",
                        null,
                        values(change.item).apply {
                            put("meeting_id", meetingId)
                            put("created_at", now)
                            if (change.item.done) put("done_at", now)
                        }
                    )

                    is Change.Update ->
                        update("tasks", values(change.item), "id = ?", arrayOf(change.id.toString()))
                }
            }
        }
    }

    fun add(text: String) {
        val item = ActionItem(text.trim(), null, true, null, null, false)
        writableDatabase.insertOrThrow(
            "tasks",
            null,
            values(item).apply { put("created_at", LocalDateTime.now().toString()) }
        )
    }

    fun setDone(id: Long, done: Boolean) {
        val change = ContentValues()
        if (done) change.put("done_at", LocalDateTime.now().toString()) else change.putNull("done_at")
        writableDatabase.update("tasks", change, "id = ?", arrayOf(id.toString()))
    }

    fun delete(id: Long) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(id.toString()))
    }

    private fun values(item: ActionItem) = ContentValues().apply {
        put("text", item.task.trim())
        put("norm_text", normalizeTask(item.task))
        put("owner", item.owner)
        put("is_mine", if (item.isMine) 1 else 0)
        put("due_date", item.due?.toString())
    }

    private fun task(row: Cursor): Task {
        fun text(column: String) = row.getString(row.getColumnIndexOrThrow(column))
        return Task(
            id = row.getLong(row.getColumnIndexOrThrow("id")),
            meetingId = text("meeting_id"),
            text = text("text"),
            owner = text("owner"),
            isMine = row.getInt(row.getColumnIndexOrThrow("is_mine")) != 0,
            due = text("due_date")?.let(LocalDate::parse),
            doneAt = text("done_at")?.let(LocalDateTime::parse)
        )
    }

    private fun <T> query(sql: String, arguments: Array<String>, read: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, arguments).use { cursor ->
            buildList { while (cursor.moveToNext()) add(read(cursor)) }
        }

    companion object {
        @Volatile
        private var instance: Database? = null

        fun get(context: Context): Database = instance ?: synchronized(this) {
            instance ?: Database(context.applicationContext).also { instance = it }
        }
    }
}
