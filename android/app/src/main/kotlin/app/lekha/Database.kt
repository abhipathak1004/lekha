package app.lekha

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import app.lekha.core.diary.Passage
import app.lekha.core.notes.ActionItem
import app.lekha.core.notes.Change
import app.lekha.core.notes.PromptPresets
import app.lekha.core.notes.PromptStyle
import app.lekha.core.notes.Task
import app.lekha.core.notes.mergeReviewed
import app.lekha.core.notes.normalizeTask
import java.time.LocalDate
import java.time.LocalDateTime

/** A project meetings are filed under, such as a piece of work or a client. */
data class Project(val id: Long, val name: String, val context: String = "")

const val MAX_PROJECT_NAME = 60

/** About a page of text: what the project is, goals, people, terms. The Mac accepts up to twice this. */
const val MAX_PROJECT_CONTEXT = 3000

/** What the phone knows about one recording on the Mac. [notes] is waiting for review when [status] is `ready`. */
data class MacJob(val status: String, val error: String, val notes: String)

/**
 * Notes and to-dos. A meeting is identified by its recording's name; deleting the
 * recording keeps its notes and tasks.
 */
class Database private constructor(context: Context) : SQLiteOpenHelper(context, "lekha.db", null, 8) {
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
                 created_at TEXT NOT NULL,
                 plan_date  TEXT,
                 remind_at  TEXT,
                 dropped_at TEXT)"""
        )
        db.execSQL("CREATE INDEX tasks_meeting ON tasks(meeting_id)")
        createTitles(db)
        createStyles(db)
        createBookmarks(db)
        createDiary(db)
        createMacJobs(db)
        createProjects(db)
    }

    // Version 2 added meeting names. Existing notes and tasks are kept.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createTitles(db)
        if (oldVersion < 3) createStyles(db)
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE tasks ADD COLUMN plan_date TEXT")
            db.execSQL("ALTER TABLE tasks ADD COLUMN remind_at TEXT")
            db.execSQL("ALTER TABLE tasks ADD COLUMN dropped_at TEXT")
            createBookmarks(db)
        }
        if (oldVersion < 5) createDiary(db)
        if (oldVersion < 6) createMacJobs(db)
        if (oldVersion < 7) createProjects(db)
        // Version 8 added what the user writes about a project. Version 7 projects are kept.
        if (oldVersion == 7) db.execSQL("ALTER TABLE projects ADD COLUMN context TEXT NOT NULL DEFAULT ''")
    }

    private fun createProjects(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE projects (
                 id         INTEGER PRIMARY KEY AUTOINCREMENT,
                 name       TEXT NOT NULL UNIQUE COLLATE NOCASE,
                 created_at TEXT NOT NULL,
                 context    TEXT NOT NULL DEFAULT '')"""
        )
        db.execSQL("CREATE TABLE meeting_project (meeting_id TEXT PRIMARY KEY, project_id INTEGER NOT NULL)")
    }

    fun projects(): List<Project> = query(
        "SELECT id, name, context FROM projects ORDER BY name COLLATE NOCASE",
        emptyArray()
    ) { Project(it.getLong(0), it.getString(1), it.getString(2)) }

    /** The project a meeting is filed under, if any. */
    fun projectOf(meetingId: String): Project? = query(
        "SELECT p.id, p.name, p.context FROM projects p JOIN meeting_project m ON m.project_id = p.id " +
            "WHERE m.meeting_id = ?",
        arrayOf(meetingId)
    ) { Project(it.getLong(0), it.getString(1), it.getString(2)) }.firstOrNull()

    /** What the user wrote about the project. Blank clears it. */
    fun setProjectContext(id: Long, context: String) {
        val row = ContentValues().apply { put("context", context.trim().take(MAX_PROJECT_CONTEXT)) }
        writableDatabase.update("projects", row, "id = ?", arrayOf(id.toString()))
    }

    /** The meetings filed under a project. */
    fun meetingsOf(projectId: Long): List<String> = query(
        "SELECT meeting_id FROM meeting_project WHERE project_id = ?",
        arrayOf(projectId.toString())
    ) { it.getString(0) }

    /** Makes a project, or returns the one that already has this name. Blank names make none. */
    fun addProject(name: String): Long? {
        val clean = name.trim().take(MAX_PROJECT_NAME)
        if (clean.isEmpty()) return null
        query("SELECT id FROM projects WHERE name = ?", arrayOf(clean)) { it.getLong(0) }.firstOrNull()?.let {
            return it
        }
        val row = ContentValues().apply {
            put("name", clean)
            put("created_at", LocalDateTime.now().toString())
        }
        return writableDatabase.insertOrThrow("projects", null, row)
    }

    /** Takes the project away. Its meetings, notes and to-dos stay; they just have no project. */
    fun deleteProject(id: Long) {
        writableDatabase.transaction {
            delete("meeting_project", "project_id = ?", arrayOf(id.toString()))
            delete("projects", "id = ?", arrayOf(id.toString()))
        }
    }

    /** Which project each meeting is filed under. Meetings with none are not listed. */
    fun projectOfMeetings(): Map<String, Long> =
        query("SELECT meeting_id, project_id FROM meeting_project", emptyArray()) { it.getString(0) to it.getLong(1) }
            .toMap()

    /** Files a meeting under a project, or under none with `null`. */
    fun setProject(meetingId: String, projectId: Long?) {
        if (projectId == null) {
            writableDatabase.delete("meeting_project", "meeting_id = ?", arrayOf(meetingId))
            return
        }
        val row = ContentValues().apply {
            put("meeting_id", meetingId)
            put("project_id", projectId)
        }
        writableDatabase.insertWithOnConflict("meeting_project", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** How many moments were marked since [since] (a local date-time string), across all meetings. */
    fun bookmarkCountSince(since: LocalDateTime): Int =
        query("SELECT COUNT(*) FROM bookmarks WHERE created_at >= ?", arrayOf(since.toString())) { it.getInt(0) }
            .firstOrNull() ?: 0

    private fun createMacJobs(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE mac_jobs (
                 meeting_id TEXT PRIMARY KEY,
                 status     TEXT NOT NULL,
                 error      TEXT NOT NULL DEFAULT '',
                 notes      TEXT NOT NULL DEFAULT '',
                 updated_at TEXT NOT NULL
               )"""
        )
    }

    /** The state of a recording on the Mac: `sending`, `on_mac`, `ready` (notes waiting for review),
     *  `reviewed` or `failed`. Notes text is kept here only until the user has reviewed it. */
    fun macJob(meetingId: String): MacJob? = query(
        "SELECT status, error, notes FROM mac_jobs WHERE meeting_id = ?",
        arrayOf(meetingId)
    ) { MacJob(it.getString(0), it.getString(1), it.getString(2)) }.firstOrNull()

    fun setMacJob(meetingId: String, status: String, error: String = "", notes: String = "") {
        val row = ContentValues().apply {
            put("meeting_id", meetingId)
            put("status", status)
            put("error", error)
            put("notes", notes)
            put("updated_at", LocalDateTime.now().toString())
        }
        writableDatabase.insertWithOnConflict("mac_jobs", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Recordings that are with the Mac and have no answer yet. */
    fun macPending(): List<String> =
        query("SELECT meeting_id FROM mac_jobs WHERE status IN ('sending','on_mac')", emptyArray()) { it.getString(0) }

    private fun createDiary(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE journal (day TEXT PRIMARY KEY, text TEXT NOT NULL)")
        // FTS4 is on every Android version, and its tokenizer keeps Devanagari words whole.
        db.execSQL("CREATE VIRTUAL TABLE search USING fts4(kind, ref, body, tokenize=unicode61)")
    }

    fun journal(day: LocalDate): String = query("SELECT text FROM journal WHERE day = ?", arrayOf(day.toString())) {
        it.getString(0)
    }.firstOrNull().orEmpty()

    fun journalDays(): Set<LocalDate> = query("SELECT day FROM journal", emptyArray()) {
        LocalDate.parse(it.getString(0))
    }.toSet()

    /** An empty journal removes the entry. */
    fun saveJournal(day: LocalDate, text: String) {
        if (text.isBlank()) {
            writableDatabase.delete("journal", "day = ?", arrayOf(day.toString()))
            return
        }
        val row = ContentValues().apply {
            put("day", day.toString())
            put("text", text)
        }
        writableDatabase.insertWithOnConflict("journal", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Replace the whole search index with [entries]: kind, reference and text. */
    fun replaceSearchIndex(entries: List<Passage>) {
        writableDatabase.transaction {
            execSQL("DELETE FROM search")
            val insert = compileStatement("INSERT INTO search(kind, ref, body) VALUES (?, ?, ?)")
            for (entry in entries) {
                insert.bindString(1, entry.kind)
                insert.bindString(2, entry.ref)
                insert.bindString(3, entry.text)
                insert.executeInsert()
            }
        }
    }

    /** Matches with the matching words marked, for showing in a list. */
    fun search(match: String, limit: Int): List<Passage> = query(
        "SELECT kind, ref, snippet(search, '[', ']', '…', 2, 14) FROM search WHERE search MATCH ? LIMIT ?",
        arrayOf(match, limit.toString())
    ) { Passage(it.getString(0), it.getString(1), it.getString(2)) }

    /** Whole matching passages, to answer a question from. */
    fun passages(match: String, limit: Int): List<Passage> = query(
        "SELECT kind, ref, body FROM search WHERE search MATCH ? LIMIT ?",
        arrayOf(match, limit.toString())
    ) { Passage(it.getString(0), it.getString(1), it.getString(2)) }

    /** Close the database so its file can be replaced by a restored backup. */
    fun closeForRestore() {
        close()
        synchronized(Database) { instance = null }
    }

    private fun createBookmarks(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE bookmarks (
                 meeting_id TEXT NOT NULL,
                 at_s       INTEGER NOT NULL,
                 created_at TEXT NOT NULL)"""
        )
        db.execSQL("CREATE INDEX bookmarks_meeting ON bookmarks(meeting_id)")
    }

    /** Moments the user marked while recording, in seconds. */
    fun bookmarks(meetingId: String): List<Long> =
        query("SELECT at_s FROM bookmarks WHERE meeting_id = ? ORDER BY at_s", arrayOf(meetingId)) { it.getLong(0) }

    fun addBookmark(meetingId: String, seconds: Long) {
        val row = ContentValues().apply {
            put("meeting_id", meetingId)
            put("at_s", seconds)
            put("created_at", LocalDateTime.now().toString())
        }
        writableDatabase.insertOrThrow("bookmarks", null, row)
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

    fun allNotes(): List<Pair<String, String>> =
        query("SELECT meeting_id, markdown FROM notes", emptyArray()) { it.getString(0) to it.getString(1) }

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

    /** A task typed in by hand. [plan] picks it for that day. */
    fun add(text: String, plan: LocalDate? = null) {
        val item = ActionItem(text.trim(), null, true, null, null, false)
        writableDatabase.insertOrThrow(
            "tasks",
            null,
            values(item).apply {
                put("created_at", LocalDateTime.now().toString())
                put("plan_date", plan?.toString())
            }
        )
    }

    fun setDone(id: Long, done: Boolean) {
        val change = ContentValues()
        if (done) {
            change.put("done_at", LocalDateTime.now().toString())
            change.putNull("remind_at")
        } else {
            change.putNull("done_at")
        }
        writableDatabase.update("tasks", change, "id = ?", arrayOf(id.toString()))
    }

    /** Pick a task for [day], or put it back with `null`. */
    fun setPlan(id: Long, day: LocalDate?) = setColumn(id, "plan_date", day?.toString())

    fun setDue(id: Long, day: LocalDate?) = setColumn(id, "due_date", day?.toString())

    fun setRemind(id: Long, at: LocalDateTime?) = setColumn(id, "remind_at", at?.toString())

    /** Let go of a task on purpose, or take it back. */
    fun setDropped(id: Long, dropped: Boolean) {
        val change = ContentValues()
        if (dropped) {
            change.put("dropped_at", LocalDateTime.now().toString())
            change.putNull("plan_date")
            change.putNull("remind_at")
        } else {
            change.putNull("dropped_at")
        }
        writableDatabase.update("tasks", change, "id = ?", arrayOf(id.toString()))
    }

    private fun setColumn(id: Long, column: String, value: String?) {
        val change = ContentValues().apply { put(column, value) }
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
            doneAt = text("done_at")?.let(LocalDateTime::parse),
            planDate = text("plan_date")?.let(LocalDate::parse),
            remindAt = text("remind_at")?.let(LocalDateTime::parse),
            droppedAt = text("dropped_at")?.let(LocalDateTime::parse)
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
