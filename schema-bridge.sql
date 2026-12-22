-- schema-bridge.sql — the bridge's own tables (BRIDGE-DESIGN.md §4), plus bridge_links
-- (docs/bridge-identity-contract.md §1: the app account behind a bridge account).
-- The web tables (users, sessions, messages, push_subs) are untouched; nothing here is shared.
-- One statement per line so the migrator and deploy scripts can send them one at a time.

CREATE TABLE IF NOT EXISTS bridge_accounts (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id               INTEGER,                       -- display-only mirror of bridge_links.user_id, never authorizes anything
  e164                  TEXT UNIQUE NOT NULL,
  aci                   TEXT UNIQUE NOT NULL,
  pni                   TEXT UNIQUE NOT NULL,
  password              TEXT NOT NULL,
  registration_id       INTEGER NOT NULL,
  pni_registration_id   INTEGER NOT NULL,
  fetches_messages      INTEGER NOT NULL DEFAULT 1,
  discoverable          INTEGER NOT NULL DEFAULT 1,
  created_at            INTEGER NOT NULL,
  last_seen_at          INTEGER
);

CREATE TABLE IF NOT EXISTS bridge_devices (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  account_id            INTEGER NOT NULL REFERENCES bridge_accounts(id),
  device_id             INTEGER NOT NULL DEFAULT 1,
  aci_identity_key      TEXT NOT NULL,
  pni_identity_key      TEXT NOT NULL,
  signed_pre_key        TEXT,
  pq_last_resort_key    TEXT,
  created_at            INTEGER NOT NULL,
  UNIQUE (account_id, device_id)
);

CREATE TABLE IF NOT EXISTS bridge_prekeys (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  device_row_id         INTEGER NOT NULL REFERENCES bridge_devices(id),
  identity              TEXT NOT NULL,
  kind                  TEXT NOT NULL,
  key_id                INTEGER NOT NULL,
  public_key            TEXT NOT NULL,
  signature             TEXT,
  created_at            INTEGER NOT NULL,
  used_at               INTEGER
);

CREATE INDEX IF NOT EXISTS idx_prekeys_free ON bridge_prekeys (device_row_id, identity, kind, used_at);

CREATE TABLE IF NOT EXISTS bridge_envelopes (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  destination_account   INTEGER NOT NULL REFERENCES bridge_accounts(id),
  destination_device    INTEGER NOT NULL DEFAULT 1,
  source_aci            TEXT NOT NULL,
  source_device         INTEGER NOT NULL DEFAULT 1,
  type                  INTEGER NOT NULL,
  content               BLOB NOT NULL,
  client_timestamp      INTEGER NOT NULL,
  server_timestamp      INTEGER NOT NULL,
  server_guid           TEXT NOT NULL,
  urgent                INTEGER NOT NULL DEFAULT 1,
  delivered_at          INTEGER,
  acked_at              INTEGER,
  created_at            INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_env_queue ON bridge_envelopes (destination_account, id) WHERE acked_at IS NULL;

CREATE TABLE IF NOT EXISTS bridge_push_tokens (
  account_id            INTEGER PRIMARY KEY REFERENCES bridge_accounts(id),
  token                 TEXT NOT NULL,
  updated_at            INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS bridge_key_backups (
  account_id            INTEGER PRIMARY KEY REFERENCES bridge_accounts(id),
  kdf_salt              TEXT NOT NULL,
  kdf_iterations        INTEGER NOT NULL,
  wrapped_identity      BLOB NOT NULL,
  created_at            INTEGER NOT NULL,
  updated_at            INTEGER NOT NULL
);

-- §3.2 registration sessions. Not one of §4's six tables: a session is short-lived state, but it
-- has to survive between requests, so it gets its own table instead of sharing one of the others.
CREATE TABLE IF NOT EXISTS bridge_registration_sessions (
  id                    TEXT PRIMARY KEY,
  e164                  TEXT,
  created_at            INTEGER NOT NULL,
  updated_at            INTEGER NOT NULL,
  verified              INTEGER NOT NULL DEFAULT 0,
  code_requested        INTEGER NOT NULL DEFAULT 0
);

-- §4.7 identity links (docs/bridge-identity-contract.md §1). One row says "app user user_id owns
-- bridge account account_id", and it is written only when the app's bearer session and the bridge
-- account's own password arrive in the same request. state is the only thing authorization reads.
-- The two partial unique indexes are the rule itself: one active link per app user, one per
-- bridge account, enforced by the database rather than by a read-then-write in the worker.
CREATE TABLE IF NOT EXISTS bridge_links (
  id                    INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id               INTEGER NOT NULL,
  account_id            INTEGER NOT NULL REFERENCES bridge_accounts(id),
  device_id             INTEGER NOT NULL DEFAULT 1,
  state                 TEXT NOT NULL DEFAULT 'active',
  created_at            INTEGER NOT NULL,
  created_via           TEXT NOT NULL DEFAULT 'app-bearer',
  last_verified_at      INTEGER,
  revoked_at            INTEGER,
  revoked_reason        TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_link_user_active ON bridge_links (user_id) WHERE state = 'active';
CREATE UNIQUE INDEX IF NOT EXISTS idx_link_account_active ON bridge_links (account_id) WHERE state = 'active';
CREATE INDEX IF NOT EXISTS idx_link_user ON bridge_links (user_id, state);
CREATE INDEX IF NOT EXISTS idx_link_account ON bridge_links (account_id, state);
