/* bridge/schema-passkey.sql — the two tables the passkey routes need.

   A credential belongs to an account row; the account is named by its user id, never by a phone
   number, so nothing here has to be redacted before it is logged or shown.

   The worker creates these itself, on the first passkey request, with CREATE ... IF NOT EXISTS
   (see ensureSchema in webauthn.mjs), so a deployment needs no migration step. This file is the
   reference copy: it is what the worker runs, and it is what to apply by hand if a database has to
   be prepared ahead of time.

     turso db shell phone-health < bridge/schema-passkey.sql
*/

CREATE TABLE IF NOT EXISTS passkey_credentials (
  credential_id TEXT PRIMARY KEY,        -- base64url of the raw credential id
  user_id       TEXT NOT NULL,           -- the account the credential belongs to
  public_key    TEXT NOT NULL,           -- base64url of the SPKI DER
  alg           INTEGER NOT NULL,        -- -7 (ES256) or -257 (RS256), the COSE algorithm
  sign_count    INTEGER NOT NULL DEFAULT 0,
  transports    TEXT,                    -- comma separated, as the client reported them
  aaguid        TEXT,                    -- base64url, for telling authenticators apart
  created_at    INTEGER NOT NULL,
  last_used_at  INTEGER
);

CREATE INDEX IF NOT EXISTS idx_passkey_user ON passkey_credentials (user_id);

/* one ceremony, five minutes, one use: the row is deleted the moment it is checked */
CREATE TABLE IF NOT EXISTS passkey_challenges (
  id         TEXT PRIMARY KEY,           -- the handle the client sends back, not the challenge
  kind       TEXT NOT NULL,              -- register | login
  challenge  TEXT NOT NULL,              -- base64url of 32 random bytes
  user_id    TEXT,
  expires_at INTEGER NOT NULL,
  used       INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_passkey_challenge_exp ON passkey_challenges (expires_at);
