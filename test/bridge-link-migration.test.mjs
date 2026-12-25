/* test/bridge-link-migration.test.mjs - the migration is additive, idempotent, and its two partial
   unique indexes are the rule, not a comment.

   The migration runs on Turso, which this test cannot reach; what it can prove is that the SQL is
   valid on the same engine (SQLite), that running it twice changes nothing, and that the database
   itself refuses a second active link for one app user or one bridge account. That last part is why
   the rule survives two requests racing each other.
*/
import { DatabaseSync } from 'node:sqlite';
import fs from 'node:fs';
import path from 'node:path';

const ROOT = path.resolve(new URL('..', import.meta.url).pathname);

function statementsOf(file) {
  return fs.readFileSync(file, 'utf8')
    .split('\n').filter(l => !l.trim().startsWith('--')).join('\n')
    .split(';').map(s => s.trim()).filter(Boolean);
}

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const sql = new DatabaseSync(':memory:');
const schema = statementsOf(path.join(ROOT, 'schema-bridge.sql'));
const migration = statementsOf(path.join(ROOT, 'migrations/2026-12-22-bridge-links.sql'));

check('the migration is a handful of statements', migration.length >= 4 && migration.length <= 8, migration.length);
check('every migration statement is idempotent by construction', migration.every(s => /IF NOT EXISTS/i.test(s)), migration.filter(s => !/IF NOT EXISTS/i.test(s)));

for (const s of schema) sql.exec(s);
check('the schema file alone already creates bridge_links', sql.prepare("SELECT count(*) AS n FROM sqlite_master WHERE type='table' AND name='bridge_links'").get().n === 1);

for (const s of migration) sql.exec(s);
for (const s of migration) sql.exec(s);      /* twice: a second apply must be a no-op, not an error */
check('applying the migration twice is fine', true);

const tables = sql.prepare("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").all().map(r => r.name);
check('nothing outside bridge_* was created', tables.every(t => t.startsWith('bridge_') || t === 'sqlite_sequence'), tables);
const idx = sql.prepare("SELECT name FROM sqlite_master WHERE type='index' AND name LIKE 'idx_link%'").all().map(r => r.name).sort();
check('both partial unique indexes exist', idx.indexOf('idx_link_user_active') >= 0 && idx.indexOf('idx_link_account_active') >= 0, idx);

/* an account to point at */
sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, registration_id, pni_registration_id, created_at) VALUES (1, '+201005613464', 'a1', 'p1', 'pw', 1, 2, 1)");
sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, registration_id, pni_registration_id, created_at) VALUES (2, '+201111111111', 'a2', 'p2', 'pw', 1, 2, 1)");

const insert = sql.prepare("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (?,?,?,?,?,?)");
insert.run(1, 1, 1, 'active', 1, 'app-bearer');
check('one active link inserts', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === 1);

let threw = false;
try { insert.run(1, 2, 1, 'active', 2, 'app-bearer'); } catch (e) { threw = /UNIQUE/i.test(String(e && e.message || e)); }
check('a second active link for the same app user is refused by the database', threw);

threw = false;
try { insert.run(2, 1, 1, 'active', 2, 'app-bearer'); } catch (e) { threw = /UNIQUE/i.test(String(e && e.message || e)); }
check('and so is a second active link for the same bridge account', threw);

/* a revoked row does not occupy the slot: revoking is what frees it */
sql.prepare("UPDATE bridge_links SET state = 'revoked', revoked_at = 2, revoked_reason = 'test' WHERE user_id = 1").run();
insert.run(1, 2, 1, 'active', 3, 'app-bearer');
check('after a revoke a new active link is allowed', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE user_id = 1 AND state = 'active'").get().n === 1);
check('and the revoked row is still on the table', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE user_id = 1 AND state = 'revoked'").get().n === 1);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
