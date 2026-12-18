"""A small job queue in SQLite. One row per recording."""
import json
import sqlite3
import time
from pathlib import Path

QUEUED, TRANSCRIBING, TRANSCRIBED, WRITING, DONE, FAILED = (
    "queued", "transcribing", "transcribed", "writing", "done", "failed")

SCHEMA = """
create table if not exists jobs (
  id text primary key,
  title text not null default '',
  status text not null,
  error text not null default '',
  audio_path text not null default '',
  transcript text not null default '',
  notes_json text not null default '',
  notes_text text not null default '',
  created real not null,
  updated real not null
);
create index if not exists jobs_status on jobs(status);
create index if not exists jobs_updated on jobs(updated);
create table if not exists job_context (
  id text primary key,
  project text not null default '',
  context text not null default ''
);
"""


class Jobs:
    def __init__(self, path: Path):
        self.path = path
        with self._connect() as db:
            db.executescript(SCHEMA)

    def _connect(self):
        db = sqlite3.connect(self.path, timeout=30)
        db.row_factory = sqlite3.Row
        db.execute("pragma journal_mode=wal")
        return db

    def add(self, job_id: str, title: str, audio_path: str) -> bool:
        """True if new. A repeated upload of the same id changes nothing, so retries are safe."""
        now = time.time()
        with self._connect() as db:
            cursor = db.execute(
                "insert or ignore into jobs(id,title,status,audio_path,created,updated) values(?,?,?,?,?,?)",
                (job_id, title, QUEUED, audio_path, now, now))
            return cursor.rowcount == 1

    def set_context(self, job_id: str, project: str, context: str):
        """What the user wrote about the project this recording belongs to. A repeat replaces it."""
        with self._connect() as db:
            db.execute("insert or replace into job_context(id,project,context) values(?,?,?)",
                       (job_id, project, context))

    def context_of(self, job_id: str) -> tuple:
        with self._connect() as db:
            row = db.execute("select project, context from job_context where id=?", (job_id,)).fetchone()
        return (row["project"], row["context"]) if row else ("", "")

    def get(self, job_id: str):
        with self._connect() as db:
            return db.execute("select * from jobs where id=?", (job_id,)).fetchone()

    def update(self, job_id: str, **fields):
        fields["updated"] = time.time()
        names = ", ".join(f"{k}=?" for k in fields)
        with self._connect() as db:
            db.execute(f"update jobs set {names} where id=?", (*fields.values(), job_id))

    def with_status(self, status: str):
        with self._connect() as db:
            return db.execute("select * from jobs where status=? order by created", (status,)).fetchall()

    def finished_since(self, since: float, limit: int = 50):
        with self._connect() as db:
            return db.execute(
                "select * from jobs where status in (?,?) and updated>? order by updated limit ?",
                (DONE, FAILED, since, limit)).fetchall()

    def recover(self):
        """After a crash or restart, work that was in progress goes back to the queue."""
        with self._connect() as db:
            db.execute("update jobs set status=? where status=?", (QUEUED, TRANSCRIBING))
            db.execute("update jobs set status=? where status=?", (TRANSCRIBED, WRITING))


def result_json(row) -> dict:
    return {
        "id": row["id"],
        "title": row["title"],
        "status": row["status"],
        "error": row["error"],
        "finished": row["updated"],
        "transcript": row["transcript"],
        "notes_text": row["notes_text"],
        "notes": json.loads(row["notes_json"]) if row["notes_json"] else None,
    }
