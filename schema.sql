CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS messages (id INTEGER PRIMARY KEY AUTOINCREMENT, from_user INTEGER NOT NULL, to_user INTEGER NOT NULL, kind TEXT NOT NULL, body TEXT, media_key TEXT, media_type TEXT, media_size INTEGER, duration_ms INTEGER, client_id TEXT, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS push_subs (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, endpoint TEXT UNIQUE NOT NULL, p256dh TEXT NOT NULL, auth TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS idx_msg_id ON messages (id);

/* ---------- the second pass: what the daily allowance is spent on ----------
   Every filter that runs on a poll is driven by an index: the message cursor by id, the
   "what changed" and "what was removed" walks by their own timestamps, and the date jump and
   the purge by created_at. Without these a single poll reads the whole table, which is how
   five million rows a day disappears in an afternoon. */
CREATE INDEX IF NOT EXISTS idx_msg_to ON messages (to_user, id);
CREATE INDEX IF NOT EXISTS idx_msg_from ON messages (from_user, id);
CREATE INDEX IF NOT EXISTS idx_msg_upd ON messages (upd_at);
CREATE INDEX IF NOT EXISTS idx_msg_del ON messages (deleted_at);
CREATE INDEX IF NOT EXISTS idx_msg_created ON messages (created_at);
CREATE INDEX IF NOT EXISTS idx_msg_client ON messages (from_user, client_id);
CREATE INDEX IF NOT EXISTS idx_push_user ON push_subs (user_id);
CREATE INDEX IF NOT EXISTS idx_sess_exp ON sessions (expires_at);

/* the worker counts its own day here: one row a day, folded in once a minute by each
   isolate, so the guard costs a couple of queries a minute instead of one per request */
CREATE TABLE IF NOT EXISTS usage_day (
  day INTEGER PRIMARY KEY,
  req INTEGER NOT NULL DEFAULT 0,
  stmt INTEGER NOT NULL DEFAULT 0,
  a70 INTEGER NOT NULL DEFAULT 0,
  a90 INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER
);
