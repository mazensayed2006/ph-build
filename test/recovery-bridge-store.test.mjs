/* test/recovery-bridge-store.test.mjs - the recovery routes read the bridge's store, not D1.

   The split is real: users and sessions live in the app's D1 database, bridge_accounts and
   bridge_registration_sessions live in the bridge's Turso database. src/api.js's db() is D1-first,
   so every recovery read that went through db() was asking the wrong database - a 500 if the table
   was not there, and an authentication against a stale copy if it was.

   This suite stands a Turso (a second in-memory database behind the Hrana shim) next to the harness
   D1 and puts a decoy row in D1 with the same number and a different password. Every check then
   fails if the route reaches the wrong store:

     - Basic auth succeeds with the Turso password and refuses the D1 decoy
     - a verified registration session is found in Turso and the decoy is not
     - the aci -> e164 lookup (history) and the e164 -> aci lookup (temp/fetch) both come from Turso
*/
import { DatabaseSync } from 'node:sqlite';
import { makeEnv, call } from './harness.mjs';
import { installHranaShim } from './hrana-shim.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const E164 = '+201005613464';

/* ---------- the bridge's database (Turso), behind the Hrana shim ---------- */
const turso = new DatabaseSync(':memory:');
turso.exec("CREATE TABLE bridge_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, e164 TEXT UNIQUE NOT NULL, aci TEXT UNIQUE NOT NULL, pni TEXT UNIQUE NOT NULL, password TEXT NOT NULL, created_at INTEGER NOT NULL)");
turso.exec("CREATE TABLE bridge_registration_sessions (id TEXT PRIMARY KEY, e164 TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, verified INTEGER NOT NULL DEFAULT 0, code_requested INTEGER NOT NULL DEFAULT 0)");
turso.prepare('INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (1,?,?,?,?,1)').run(E164, 'aci-real', 'pni-real', 'pw-real');
turso.prepare("INSERT INTO bridge_registration_sessions (id, e164, created_at, updated_at, verified, code_requested) VALUES ('sess-real-1234',?,1,1,1,1)").run(E164);
const restore = installHranaShim(turso);

/* ---------- the app's database (D1), with decoys of the same number ---------- */
const h = makeEnv();
h.env.TURSO_URL = 'https://shim.local';
h.env.TURSO_TOKEN = 'shim';
h.sql.exec('CREATE TABLE bridge_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, e164 TEXT UNIQUE NOT NULL, aci TEXT UNIQUE NOT NULL, pni TEXT UNIQUE NOT NULL, password TEXT NOT NULL, created_at INTEGER NOT NULL)');
h.sql.exec('CREATE TABLE bridge_registration_sessions (id TEXT PRIMARY KEY, e164 TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, verified INTEGER NOT NULL DEFAULT 0, code_requested INTEGER NOT NULL DEFAULT 0)');
h.sql.prepare('INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (1,?,?,?,?,1)').run(E164, 'aci-decoy', 'pni-decoy', 'pw-decoy');
h.sql.prepare("INSERT INTO bridge_registration_sessions (id, e164, created_at, updated_at, verified, code_requested) VALUES ('sess-decoy-9999',?,1,1,1,1)").run(E164);

const basic = (pw) => 'Basic ' + Buffer.from(E164 + ':' + pw).toString('base64');

/* ---------- 1. Basic auth: recBasicAccount ---------- */
let r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT',
  headers: { authorization: basic('pw-real') },
  body: { e164: E164, aci: 'aci-real', purpose: 1, suite: 1, envelope: 'c2VhbGVk' }
});
check('the recovery PUT accepts the password the bridge store holds', r.status === 200, r.data);

r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT',
  headers: { authorization: basic('pw-decoy') },
  body: { e164: E164, aci: 'aci-real', purpose: 1, suite: 1, envelope: 'c2VhbGVk' }
});
check('and refuses the password sitting in the D1 decoy', r.status === 401, r.data);

/* OURS: the temporary envelope is gone with the temporary-code design, and the server refuses it as
   a purpose it does not have instead of storing something nothing reads. */
r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT',
  headers: { authorization: basic('pw-real') },
  body: { e164: E164, aci: 'aci-real', purpose: 3, suite: 3, envelope: 'dGVtcC1zZWFsZWQ=' }
});
check('a temporary envelope is refused now', r.status === 400, r.data);

/* ---------- 2. the verified session: recVerifiedSession, through the history route ----------
   OURS: this used to run through /v1/recovery/temp/fetch, which is gone with the temporary-code
   design. /v1/recovery/history makes the same check (the session must be for the number this aci
   belongs to), so the coverage stays where the route is. */
r = await call(worker, h, '/v1/recovery/history?aci=aci-real', { token: 'sess-real-1234' });
check('a verified session is found in the bridge store', r.status === 200, r.data);

r = await call(worker, h, '/v1/recovery/history?aci=aci-real', { token: 'sess-decoy-9999' });
check('the D1 session decoy is not accepted', r.status === 401, r.data);

/* the temporary-code routes are gone: the phone that still asks gets the same 404 as anything else */
r = await call(worker, h, '/v1/recovery/temp/fetch', { token: 'sess-real-1234', body: { e164: E164 } });
check('the temporary-code routes are gone', r.status === 404, r.data);

/* ---------- 3. history: the aci -> e164 lookup ---------- */
r = await call(worker, h, '/v1/recovery/history?aci=aci-real', { token: 'sess-real-1234' });
check('history resolves the account from the bridge store', r.status === 200 && Array.isArray(r.data.snapshots), r.data);

r = await call(worker, h, '/v1/recovery/history?aci=aci-decoy', { token: 'sess-real-1234' });
check('and the D1-only aci does not exist', r.status === 404, r.data);

/* ---------- 4. the two stores really are different ---------- */
check('the Turso copy is untouched by the D1 rows', turso.prepare('SELECT password FROM bridge_accounts WHERE aci = ?').get('aci-real').password === 'pw-real');
check('and the decoy is still only in D1', h.sql.prepare('SELECT password FROM bridge_accounts WHERE aci = ?').get('aci-decoy').password === 'pw-decoy');

restore();
console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
