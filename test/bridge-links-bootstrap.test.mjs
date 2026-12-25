/* test/bridge-links-bootstrap.test.mjs - bridge_links creates itself, and never at someone else's
   expense.

   The deployer has no Turso token, so no migration can be run by hand: the bridge has to bring its
   own table up on first use, the way the passkey module does. What that must NOT become is a schema
   rewrite: an existing table keeps its columns and its rows, whatever shape it has.

   Checks:
     - before the first request the table is not there
     - the first request creates it (and its two partial unique indexes) instead of answering 500
     - the second request is quiet: no error, no duplicate, nothing re-created
     - the write path (linking) bootstraps it too
     - a table that already exists with a different shape is left exactly as it was
*/
import { DatabaseSync } from 'node:sqlite';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { installHranaShim, statementsOf, REPO } from './hrana-shim.mjs';

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const worker = (await import(pathToFileURL(path.join(REPO, 'src/bridge.js')).href)).default;

/* the bridge's tables, minus bridge_links: the state a deployment is in before the first request */
function bridgeTables(sql, withLinks) {
  for (const s of statementsOf(path.join(REPO, 'schema-bridge.sql'))) {
    if (!withLinks && /CREATE\s+(TABLE|(UNIQUE\s+)?INDEX)[^(]*\b(bridge_links|idx_link_)/i.test(s)) continue;
    sql.exec(s);
  }
}

/* the app's database, a different store on purpose */
function appDatabase() {
  const appSql = new DatabaseSync(':memory:');
  appSql.exec('CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL, peer_id INTEGER, sess_after INTEGER)');
  appSql.exec('CREATE TABLE sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)');
  appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (1, ?, ?, ?, ?, ?)').run('mazen', 'Mazen', 's', 'h', 1);
  appSql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)').run('tok-owner-aaaaaaaaaaaa', 1, 1, Date.now() + 86400000);
  const db = {
    prepare(sqlText) {
      return {
        bind() {
          const args = Array.prototype.slice.call(arguments);
          return {
            all: async () => ({ results: appSql.prepare(sqlText).all(...args), meta: {} }),
            run: async () => { const r = appSql.prepare(sqlText).run(...args); return { results: [], meta: { changes: Number(r.changes) } }; }
          };
        }
      };
    }
  };
  return { sql: appSql, db: db };
}

async function call(env, method, pathname, opts) {
  opts = opts || {};
  const headers = {};
  if (opts.bearer) headers.authorization = 'Bearer ' + opts.bearer;
  if (opts.basic) headers.authorization = 'Basic ' + Buffer.from(opts.basic).toString('base64');
  if (opts.body) headers['content-type'] = 'application/json';
  const req = new Request('https://bridge.local' + pathname, { method: method, headers: headers, body: opts.body ? JSON.stringify(opts.body) : undefined });
  const res = await worker.fetch(req, env, {});
  const text = await res.text();
  let data = null;
  try { data = JSON.parse(text); } catch (e) { data = null; }
  return { status: res.status, data: data, text: text };
}

function hasTable(sql, name) {
  return sql.prepare("SELECT count(*) AS n FROM sqlite_master WHERE type='table' AND name=?").get(name).n === 1;
}
function indexNames(sql) {
  return sql.prepare("SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='bridge_links'").all().map(r => r.name);
}

/* ---------- 1. a deployment that has never seen the table ---------- */
{
  const sql = new DatabaseSync(':memory:');
  bridgeTables(sql, false);
  const app = appDatabase();
  const restore = installHranaShim(sql);
  const env = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: app.db };

  check('the table is not there before the first request', !hasTable(sql, 'bridge_links'));

  let r = await call(env, 'GET', '/v1/identity/session', { bearer: 'tok-owner-aaaaaaaaaaaa' });
  check('the first request creates the table instead of failing', hasTable(sql, 'bridge_links'), r.text.slice(0, 200));
  check('and answers the contract, not a 500', r.status === 409 && r.data.code === 'identity_not_linked', r.data);
  const idx = indexNames(sql);
  check('with both partial unique indexes', idx.indexOf('idx_link_user_active') >= 0 && idx.indexOf('idx_link_account_active') >= 0, idx);

  r = await call(env, 'GET', '/v1/identity/session', { bearer: 'tok-owner-aaaaaaaaaaaa' });
  check('the second request is quiet', r.status === 409 && r.data.code === 'identity_not_linked', r.data);
  check('and creates nothing twice', sql.prepare("SELECT count(*) AS n FROM sqlite_master WHERE type='table' AND name='bridge_links'").get().n === 1, indexNames(sql));

  r = await call(env, 'GET', '/v1/accounts/whoami', { basic: '+201005613464:pw-owner' });
  check('whoami on a deployment with no accounts is a clean 401', r.status === 401, r.status);
  restore();
}

/* ---------- 2. the write path bootstraps too ---------- */
{
  const sql = new DatabaseSync(':memory:');
  bridgeTables(sql, false);
  const app = appDatabase();
  const restore = installHranaShim(sql);
  const env = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: app.db };

  /* an account registered through the real route, on a database with no link table */
  const reg = await call(env, 'POST', '/v1/registration', {
    basic: '+201005613464:pw-owner',
    body: {
      sessionId: crypto.randomUUID(),
      accountAttributes: { registrationId: 1111, pniRegistrationId: 2222, fetchesMessages: true },
      aciIdentityKey: 'aci-key', pniIdentityKey: 'pni-key'
    }
  });
  check('registration works before the table exists', reg.status === 200, reg.data);
  check('and a re-registration path does not need the table either', !hasTable(sql, 'bridge_links'));

  const r = await call(env, 'POST', '/v1/identity/session', { bearer: 'tok-owner-aaaaaaaaaaaa', body: { e164: '+201005613464', password: 'pw-owner' } });
  check('linking creates the table on the way in', hasTable(sql, 'bridge_links'));
  check('and the link is active', r.status === 200 && r.data.link.state === 'active', r.data);
  check('the row is there', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === 1);
  restore();
}

/* ---------- 3. a table that already exists with a different shape is left alone ---------- */
{
  const sql = new DatabaseSync(':memory:');
  bridgeTables(sql, false);
  /* a shape this code did not write: an extra column, and a row in it */
  sql.exec("CREATE TABLE bridge_links (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, account_id INTEGER NOT NULL, note TEXT, state TEXT NOT NULL DEFAULT 'active', created_at INTEGER NOT NULL)");
  sql.exec("INSERT INTO bridge_links (user_id, account_id, note, state, created_at) VALUES (9, 9, 'keep me', 'active', 1)");
  const app = appDatabase();
  const restore = installHranaShim(sql);
  const env = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: app.db };

  const before = sql.prepare('PRAGMA table_info(bridge_links)').all().map(r => r.name);
  const rowsBefore = sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n;

  let r = await call(env, 'GET', '/v1/identity/session', { bearer: 'tok-owner-aaaaaaaaaaaa' });
  check('a request against an existing table is answered, not refused', r.status === 409 && r.data.code === 'identity_not_linked', r.data);

  const after = sql.prepare('PRAGMA table_info(bridge_links)').all().map(r => r.name);
  check('the table was not dropped and re-created', JSON.stringify(before) === JSON.stringify(after), [before, after]);
  check('the extra column survived', after.indexOf('note') >= 0, after);
  check('the existing row survived', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === rowsBefore, rowsBefore);
  check('and its value is untouched', sql.prepare('SELECT note FROM bridge_links WHERE user_id = 9').get().note === 'keep me');

  r = await call(env, 'GET', '/v1/accounts/whoami', { basic: '+201005613464:pw-owner' });
  check('whoami on a table it did not create is still a clean 401', r.status === 401, r.status);
  check('and nothing was dropped on the way through', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === rowsBefore);
  restore();
}

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
