/* test/hrana-shim.mjs - the bridge's Turso access, running on an in-memory SQLite database.

   src/bridge.js talks to Turso over the Hrana HTTP pipeline (POST /v2/pipeline), so a test can put a
   shim in front of global fetch that runs the same pipeline locally. The worker's own SQL - joins,
   partial unique indexes, CREATE ... IF NOT EXISTS, revoke updates - stays under test instead of
   being rewritten for the test.

   The database is passed in, so a suite can use more than one: the bridge's bridge_* tables in one,
   the app's users/sessions in another, and a read from the wrong store then fails loudly instead of
   quietly finding the row.
*/
export function makeHranaShim(sql) {
  function fromArg(a) {
    if (!a || a.type === 'null') return null;
    if (a.type === 'integer' || a.type === 'float') return Number(a.value);
    if (a.type === 'text') return a.value;
    if (a.type === 'blob') return Buffer.from(a.base64 || '', 'base64');
    return null;
  }
  function cell(v) {
    if (v === null || v === undefined) return { type: 'null' };
    if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
    if (typeof v === 'bigint') return { type: 'integer', value: String(v) };
    if (typeof v === 'string') return { type: 'text', value: v };
    if (v instanceof Uint8Array || Buffer.isBuffer(v)) return { type: 'blob', base64: Buffer.from(v).toString('base64') };
    return { type: 'text', value: String(v) };
  }

  return async function shim(url, init) {
    const u = String(url);
    if (!u.includes('/v2/pipeline')) throw new Error('the bridge tried to reach ' + u);
    const body = JSON.parse(String(init.body));
    const results = [];
    for (const req of body.requests || []) {
      if (req.type === 'close') continue;
      const st = req.stmt || {};
      const args = (st.args || []).map(fromArg);
      try {
        const prepared = sql.prepare(String(st.sql));
        const isRead = /^\s*(select|with|pragma)\b/i.test(String(st.sql));
        if (isRead) {
          const rows = prepared.all(...args);
          const cols = prepared.columns().map(c => c.name);
          results.push({ type: 'ok', response: { type: 'execute', result: {
            cols: cols.map(n => ({ name: n })),
            rows: rows.map(r => cols.map(c => cell(r[c]))),
            affected_row_count: 0, last_insert_rowid: 0
          } } });
        } else {
          const r = prepared.run(...args);
          results.push({ type: 'ok', response: { type: 'execute', result: {
            cols: [], rows: [],
            affected_row_count: Number(r.changes),
            last_insert_rowid: Number(r.lastInsertRowid)
          } } });
        }
      } catch (e) {
        results.push({ type: 'error', error: { message: String(e && e.message || e) } });
      }
    }
    return new Response(JSON.stringify({ results }), { status: 200, headers: { 'content-type': 'application/json' } });
  };
}

/* install it on global fetch; returns the restore function */
export function installHranaShim(sql) {
  const real = globalThis.fetch;
  globalThis.fetch = makeHranaShim(sql);
  return function restore() { globalThis.fetch = real; };
}

/* the schema files, split the way bridge/apply-schema.mjs splits them */
import fs from 'node:fs';
import path from 'node:path';

export function statementsOf(file) {
  return fs.readFileSync(file, 'utf8')
    .split('\n').filter(l => !l.trim().startsWith('--')).join('\n')
    .split(';').map(s => s.trim()).filter(Boolean);
}

export const REPO = path.resolve(new URL('..', import.meta.url).pathname);
