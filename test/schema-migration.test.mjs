/* test/schema-migration.test.mjs — an old marker must never skip a new column.

   The bug this holds shut: `users.frozen_at` was added to the statement list while the marker in
   KV still said '18', so ensureSchema returned early, the ALTER never ran, and every authenticated
   request asked for a column that did not exist. The worker then reported that as a quota wall. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

/* the built bundle, not src/api.js: the store helpers live in store.js and are concatenated into
   the bundle, so loading the source alone leaves them undefined */
const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

/* a database as the previous build left it: the marker says the schema is done, and `users` has
   no frozen_at column */
const h = makeEnv();
h.env.MAX_ACCOUNTS = '12';
h.sql.exec("CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL)");
await h.env.MEDIA.put('cfg/schema_v', '18');

const a = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'phone-a' } });
check('register still works on the old database', a.status === 200 && !!a.data.token, a.data);

const me = await call(worker, h, '/api/me', { token: a.data.token });
check('the authenticated query that needs the new column answers', me.status === 200, me.data);
check('and the answer is the account, not an error', !!(me.data && me.data.user && me.data.user.username === 'alice'), me.data);

const cols = h.sql.prepare('PRAGMA table_info(users)').all().map(r => r.name);
check('the column the old marker would have skipped is there', cols.indexOf('frozen_at') >= 0, cols);

const marker = await h.env.MEDIA.get('cfg/schema_v');
check('the marker moved off the old value', marker !== '18' && !!marker, marker);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
