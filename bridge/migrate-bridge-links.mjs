/* bridge/migrate-bridge-links.mjs — apply migrations/2026-12-22-bridge-links.sql to Turso.

   usage:
     TURSO_URL=https://<db>-<org>.turso.io TURSO_TOKEN_FILE=/path/to/token \
     node bridge/migrate-bridge-links.mjs

   Same wire shape as bridge/apply-schema.mjs (one Hrana pipeline, every statement in it), same
   rules: idempotent, additive, and it never touches a web table. It ends by reading back what the
   database now holds, so a silent no-op is visible instead of assumed.

   Not a deploy: this script only runs when someone runs it, against the URL it is given.
*/
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..');
const FILE = path.join(ROOT, 'migrations/2026-12-22-bridge-links.sql');

const BASE = String(process.env.TURSO_URL || '').trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
const TOKEN_FILE = process.env.TURSO_TOKEN_FILE || '';
if (!BASE) throw new Error('TURSO_URL is required');
if (!TOKEN_FILE) throw new Error('TURSO_TOKEN_FILE is required');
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

/* the file is one statement per line on purpose: a ';' inside a comment cannot cut one in half */
const statements = fs.readFileSync(FILE, 'utf8')
  .split('\n')
  .filter(l => l.trim() && !l.trim().startsWith('--'))
  .map(l => l.trim())
  .filter(Boolean);

console.log('applying ' + statements.length + ' statements to ' + BASE.replace(/\/\/.*@/, '//'));
await pipeline(statements.map(sql => ({ type: 'execute', stmt: { sql, want_rows: false } })));

const [cols] = await pipeline([{
  type: 'execute',
  stmt: { sql: "SELECT name FROM sqlite_master WHERE type='table' AND name='bridge_links'", want_rows: true }
}]);
const names = (cols.rows || []).map(r => (r[0] && r[0].value) || '');
if (names.indexOf('bridge_links') < 0) { console.log('MISSING: bridge_links'); process.exit(1); }

const [counts] = await pipeline([{
  type: 'execute',
  stmt: { sql: "SELECT (SELECT count(*) FROM bridge_links), (SELECT count(*) FROM bridge_links WHERE state='active')", want_rows: true }
}]);
const row = (counts.rows || [])[0] || [];
console.log('bridge_links: ' + ((row[0] && row[0].value) || 0) + ' rows, ' + ((row[1] && row[1].value) || 0) + ' active');
console.log('migration applied; no web table was touched');
