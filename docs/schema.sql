-- Lekha SQLite schema (v1). Markdown files remain the source of truth for content;
-- this database is the index plus to-do state, and can be rebuilt with `lekha-cli reindex`.
PRAGMA journal_mode = WAL;
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS meetings (
  id              TEXT PRIMARY KEY,           -- uuid
  title           TEXT NOT NULL,
  started_at      TEXT NOT NULL,              -- ISO 8601, local time with offset
  ended_at        TEXT,
  source_app      TEXT,                       -- Teams / Zoom / Meet / Webex / unknown
  lang_mode       TEXT NOT NULL,              -- auto | en | hi | hinglish
  engine          TEXT NOT NULL,              -- whisper-ov | nemotron-ov
  device          TEXT NOT NULL,              -- NPU | GPU | CPU (device actually used)
  folder_path     TEXT NOT NULL,              -- relative to the Lekha root
  audio_path      TEXT,                       -- NULL unless the user keeps audio
  status          TEXT NOT NULL DEFAULT 'recorded',  -- recording | recorded | notes_pending | done
  tags            TEXT NOT NULL DEFAULT ''    -- comma separated
);
CREATE INDEX IF NOT EXISTS idx_meetings_started ON meetings(started_at);

CREATE TABLE IF NOT EXISTS segments (
  meeting_id  TEXT NOT NULL REFERENCES meetings(id) ON DELETE CASCADE,
  idx         INTEGER NOT NULL,
  start_s     REAL NOT NULL,
  end_s       REAL NOT NULL,
  channel     TEXT NOT NULL,                  -- me | others | mixed
  lang        TEXT,                           -- en | hi | NULL
  text        TEXT NOT NULL,
  PRIMARY KEY (meeting_id, idx)
);

CREATE TABLE IF NOT EXISTS notes (
  meeting_id  TEXT PRIMARY KEY REFERENCES meetings(id) ON DELETE CASCADE,
  markdown    TEXT NOT NULL,
  source      TEXT NOT NULL,                  -- copilot | manual
  version     INTEGER NOT NULL DEFAULT 1,
  updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS action_items (
  id             TEXT PRIMARY KEY,
  meeting_id     TEXT REFERENCES meetings(id) ON DELETE SET NULL,  -- NULL for quick-add items
  text           TEXT NOT NULL,
  norm_text      TEXT NOT NULL,               -- lowercase, collapsed whitespace; used for de-duplication
  owner          TEXT,
  is_mine        INTEGER NOT NULL DEFAULT 0,
  due_date       TEXT,                        -- YYYY-MM-DD
  priority       INTEGER NOT NULL DEFAULT 0,  -- 0 normal, 1 high, 2 urgent
  starred        INTEGER NOT NULL DEFAULT 0,
  status         TEXT NOT NULL DEFAULT 'open',  -- open | done | dropped
  done_at        TEXT,
  transcript_ts  REAL,                        -- seconds into the meeting, if known
  carried_from   TEXT,                        -- original due date when rolled over
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_items_status_due ON action_items(status, due_date);
CREATE INDEX IF NOT EXISTS idx_items_meeting ON action_items(meeting_id);

CREATE TABLE IF NOT EXISTS journal_days (
  date        TEXT PRIMARY KEY,               -- YYYY-MM-DD
  markdown    TEXT NOT NULL DEFAULT '',
  updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS people (
  name     TEXT PRIMARY KEY,
  aliases  TEXT NOT NULL DEFAULT '',          -- comma separated
  is_me    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS reminders (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  item_id    TEXT NOT NULL REFERENCES action_items(id) ON DELETE CASCADE,
  remind_at  TEXT NOT NULL,
  sent       INTEGER NOT NULL DEFAULT 0
);

-- Full-text search across everything (unicode61 handles Devanagari tokens).
CREATE VIRTUAL TABLE IF NOT EXISTS search_index USING fts5(
  kind,            -- segment | note | journal | item
  ref_id,          -- meeting id, date or item id
  body,
  tokenize = 'unicode61 remove_diacritics 2'
);

CREATE TABLE IF NOT EXISTS settings (
  key    TEXT PRIMARY KEY,
  value  TEXT NOT NULL
);
