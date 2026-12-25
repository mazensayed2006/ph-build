/* Move the whole chat database from D1 into Turso.
   usage: node migrate_turso.mjs <tursoUrl> <tokenFile> <dumpJson> [--dry]

   The token is read from a file and never printed. Every row keeps its id, so the
   message ids the phones already know stay valid. */
import fs from 'node:fs';

const [url, tokenFile, dumpFile, flag] = process.argv.slice(2);
if (!url || !tokenFile || !dumpFile) {
  console.error('usage: node migrate_turso.mjs <tursoUrl> <tokenFile> <dumpJson> [--dry]');
  process.exit(2);
}
const TOKEN = fs.readFileSync(tokenFile, 'utf8').trim();
const BASE = String(url).trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
const dump = JSON.parse(fs.readFileSync(dumpFile, 'utf8'));
const T = dump.tables || dump;
const dry = flag === '--dry';

function arg(v) {
  if (v === null || v === undefined) return { type: 'null' };
  if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
  if (typeof v === 'boolean') return { type: 'integer', value: v ? '1' : '0' };
  return { type: 'text', value: String(v) };
}

async function pipeline(reqs) {
  const res = await fetch(BASE + '/v2/pipeline', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + TOKEN },
    body: JSON.stringify({ requests: reqs.concat([{ type: 'close' }]) })
  });
  const txt = await res.text();
  let d;
  try { d = JSON.parse(txt); } catch (e) { throw new Error('bad response: ' + txt.slice(0, 300)); }
  const out = [];
  for (const r of d.results || []) {
    if (r.type === 'error') throw new Error((r.error && r.error.message) || 'db error');
    const x = (r.response && r.response.result) || {};
    out.push(x);
  }
  return out;
}

async function exec(sql, args = []) {
  const [r] = await pipeline([{ type: 'execute', stmt: { sql, args: args.map(arg), want_rows: true } }]);
  const cols = (r.cols || []).map(c => c.name);
  return (r.rows || []).map(row => {
    const o = {};
    row.forEach((c, i) => {
      if (c.type === 'null') o[cols[i]] = null;
      else if (c.type === 'integer' || c.type === 'float') o[cols[i]] = Number(c.value);
      else o[cols[i]] = c.value;
    });
    return o;
  });
}

const SCHEMA = [
  'CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL)',
  'CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)',
  'CREATE TABLE IF NOT EXISTS messages (id INTEGER PRIMARY KEY AUTOINCREMENT, from_user INTEGER NOT NULL, to_user INTEGER NOT NULL, kind TEXT NOT NULL, body TEXT, media_key TEXT, media_type TEXT, media_size INTEGER, duration_ms INTEGER, client_id TEXT, created_at INTEGER NOT NULL)',
  'CREATE TABLE IF NOT EXISTS push_subs (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, endpoint TEXT UNIQUE NOT NULL, p256dh TEXT NOT NULL, auth TEXT NOT NULL, created_at INTEGER NOT NULL)',
  'CREATE TABLE IF NOT EXISTS reactions (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, emoji TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
  'CREATE TABLE IF NOT EXISTS msg_hidden (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
  'CREATE TABLE IF NOT EXISTS poll_votes (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, opt INTEGER NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
  'CREATE TABLE IF NOT EXISTS poll_picks (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, opt INTEGER NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id, opt))'
];

/* the same migrations the worker applies, in the same order */
const MIGRATE = [
  'ALTER TABLE messages ADD COLUMN edited_at INTEGER',
  'ALTER TABLE messages ADD COLUMN delivered_at INTEGER',
  'ALTER TABLE messages ADD COLUMN read_at INTEGER',
  'ALTER TABLE messages ADD COLUMN deleted_by INTEGER',
  'ALTER TABLE users ADD COLUMN app_seen INTEGER',
  'ALTER TABLE users ADD COLUMN svc_seen INTEGER',
  'ALTER TABLE users ADD COLUMN pw_enc TEXT',
  'ALTER TABLE users ADD COLUMN alarm_seen INTEGER',
  'ALTER TABLE messages ADD COLUMN reply_to INTEGER',
  'ALTER TABLE messages ADD COLUMN reacted_at INTEGER',
  'ALTER TABLE messages ADD COLUMN upd_at INTEGER',
  'ALTER TABLE messages ADD COLUMN deleted_at INTEGER',
  'ALTER TABLE users ADD COLUMN typing_at INTEGER',
  'ALTER TABLE users ADD COLUMN pin_hash TEXT',
  'ALTER TABLE users ADD COLUMN pin_salt TEXT'
];

const INDEXES = [
  'CREATE INDEX IF NOT EXISTS idx_msg_id ON messages (id)',
  'CREATE INDEX IF NOT EXISTS idx_msg_to ON messages (to_user, id)',
  'CREATE INDEX IF NOT EXISTS idx_msg_from ON messages (from_user, id)',
  'CREATE INDEX IF NOT EXISTS idx_msg_upd ON messages (upd_at)',
  'CREATE INDEX IF NOT EXISTS idx_msg_del ON messages (deleted_at)',
  'CREATE INDEX IF NOT EXISTS idx_hidden_user ON msg_hidden (user_id, msg_id)',
  'CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions (user_id)'
];

async function main() {
  console.log('target:', BASE);
  for (const q of SCHEMA) await pipeline([{ type: 'execute', stmt: { sql: q, args: [], want_rows: false } }]);
  for (const q of MIGRATE) {
    try { await pipeline([{ type: 'execute', stmt: { sql: q, args: [], want_rows: false } }]); }
    catch (e) { if (!/duplicate column/i.test(String(e.message))) console.log('  migrate skipped:', e.message); }
  }
  for (const q of INDEXES) await pipeline([{ type: 'execute', stmt: { sql: q, args: [], want_rows: false } }]);
  console.log('schema ready');

  const order = ['users', 'sessions', 'messages', 'reactions', 'poll_picks', 'poll_votes', 'msg_hidden', 'push_subs'];
  for (const t of order) {
    const rows = T[t] || [];
    if (!rows.length) { console.log(t, 0); continue; }
    if (dry) { console.log(t, rows.length, '(dry)'); continue; }
    const cols = Object.keys(rows[0]);
    const sql = 'INSERT OR REPLACE INTO ' + t + ' (' + cols.join(',') + ') VALUES (' + cols.map(() => '?').join(',') + ')';
    let done = 0;
    for (let i = 0; i < rows.length; i += 40) {
      const batch = rows.slice(i, i + 40).map(r => ({ type: 'execute', stmt: { sql, args: cols.map(c => arg(r[c])), want_rows: false } }));
      await pipeline(batch);
      done += Math.min(40, rows.length - i);
    }
    const back = await exec('SELECT COUNT(*) AS n FROM ' + t);
    console.log(t, 'inserted', done, 'count now', back[0] && back[0].n);
  }

  /* ids must keep counting from where they were, or a new message would reuse an old id */
  for (const t of ['messages', 'users', 'push_subs']) {
    try {
      const mx = await exec('SELECT MAX(id) AS m FROM ' + t);
      const m = (mx[0] && mx[0].m) || 0;
      if (m > 0) {
        await pipeline([{ type: 'execute', stmt: { sql: 'INSERT OR REPLACE INTO sqlite_sequence (name, seq) VALUES (?, ?)', args: [{ type: 'text', value: t }, { type: 'integer', value: String(m) }], want_rows: false } }]);
      }
      console.log('sequence', t, m);
    } catch (e) { console.log('sequence', t, 'skipped:', e.message); }
  }
  console.log('done');
}
main().catch(e => { console.error('FAILED:', e.message); process.exit(1); });
