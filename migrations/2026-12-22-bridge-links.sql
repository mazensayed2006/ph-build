-- 2026-12-22-bridge-links.sql — the identity link table (docs/bridge-identity-contract.md §1).
--
-- One statement per line, every one idempotent, so this file can be applied twice without harm and
-- on a database that already got the table from schema-bridge.sql. It creates one table and four
-- indexes and touches nothing else: no column is dropped or altered, and bridge_accounts.user_id
-- starts being written by the worker as a display-only mirror.
--
-- Apply with: node bridge/migrate-bridge-links.mjs
--   TURSO_URL=... TURSO_TOKEN_FILE=... node bridge/migrate-bridge-links.mjs
--
-- Order when this is deployed: this migration, then the bridge worker, then the api worker. The
-- worker answers "nothing is linked" if the table is missing (src/bridge.js linkRead), so a worker
-- that lands first is survivable, but the migration first is what makes the link routes work.

CREATE TABLE IF NOT EXISTS bridge_links (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, account_id INTEGER NOT NULL REFERENCES bridge_accounts(id), device_id INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT 'active', created_at INTEGER NOT NULL, created_via TEXT NOT NULL DEFAULT 'app-bearer', last_verified_at INTEGER, revoked_at INTEGER, revoked_reason TEXT);

CREATE UNIQUE INDEX IF NOT EXISTS idx_link_user_active ON bridge_links (user_id) WHERE state = 'active';

CREATE UNIQUE INDEX IF NOT EXISTS idx_link_account_active ON bridge_links (account_id) WHERE state = 'active';

CREATE INDEX IF NOT EXISTS idx_link_user ON bridge_links (user_id, state);

CREATE INDEX IF NOT EXISTS idx_link_account ON bridge_links (account_id, state);
