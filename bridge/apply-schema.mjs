/* bridge/apply-schema.mjs — create the six bridge_* tables in Turso.

   usage: TURSO_URL=https://<db>-<org>.turso.io TURSO_TOKEN_FILE=/path/to/token node bridge/apply-schema.mjs

   Idempotent (every statement is IF NOT EXISTS). It never touches the web tables: the file it
   reads (schema-bridge.sql) only creates bridge_* tables and one index on them.
*/
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..');
const BASE = String(process.env.TURSO_URL || '').trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
const TOKEN_FILE = process.env.TURSO_TOKEN_FILE || '';
if (!BASE) throw new Error('TURSO_URL is required');
const TOKEN = fs.readFileSync(TOKEN_FILE, 'utf8').trim();
if (!TOKEN) throw new Error('turso token file is empty');

async function pipeline(requests) {
  const res = await fetch(BASE + '/v2/pipeline', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + TOKEN },
    body: JSON.stringify({ requests: requests.concat([{ type: 'close' }]) })
  });
  const txt = await res.text();
  let d = null;
  try { d = JSON.parse(txt); } catch (e) { throw new Error('bad response: ' + txt.slice(0, 300)); }
  const out = [];
  for (const r of d.results || []) {
    if (r.type === 'error') throw new Error((r.error && r.error.message) || 'db error');
    out.push((r.response && r.response.result) || {});
  }
  return out;
}

/* comments first, then split: a ';' inside a comment would otherwise cut a statement in half */
const sqlText = fs.readFileSync(path.join(ROOT, 'schema-bridge.sql'), 'utf8');
const cleaned = sqlText.split('\n').filter(l => !l.trim().startsWith('--')).join('\n')
  .split(';').map(s => s.trim()).filter(Boolean);
console.log(`applying ${cleaned.length} statements to`, BASE.replace(/\/\/.*@/, '//'));
await pipeline(cleaned.map(sql => ({ type: 'execute', stmt: { sql, want_rows: false } })));

const [tables] = await pipeline([{
  type: 'execute',
  stmt: { sql: "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name", want_rows: true }
}]);
const names = (tables.rows || []).map(r => r[0].value);
console.log('tables:', names.join(', '));
const want = ['bridge_accounts', 'bridge_devices', 'bridge_envelopes', 'bridge_key_backups', 'bridge_prekeys', 'bridge_push_tokens'];
const missing = want.filter(w => names.indexOf(w) < 0);
if (missing.length) { console.log('MISSING:', missing.join(', ')); process.exit(1); }
console.log('all six bridge tables present; web tables untouched:', names.filter(n => !n.startsWith('bridge_')).join(', '));
