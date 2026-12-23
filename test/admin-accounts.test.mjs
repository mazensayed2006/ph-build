/* test/admin-accounts.test.mjs - the read-only account list (GET /api/admin/accounts).

   It exists so the test-account cleanup does not need the admin key rotated. That makes it a route
   that hands out every username, so what is checked is who reaches it and that it does nothing else:

     - no header, a wrong code and a wrong key are all 401
     - the cleanup code opens it, and so does the admin key
     - with no CLEANUP_CODE bound the code path is closed, and the admin key still works
     - the answer is every account, by id, with the owner named - and nothing else
     - it writes nothing: not one statement that is not a read
     - query parameters and a body change nothing
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const CODE = 'the-cleanup-code';
const KEY = 'test-admin-key';

const h = makeEnv();
h.env.MAX_ACCOUNTS = '20';
h.env.CLEANUP_CODE = CODE;

await call(worker, h, '/api/me');   /* the schema is made on the first request */
const a = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
const b = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1' } });
const c = await call(worker, h, '/api/register', { body: { username: 'carol', password: 'carol-password-1' } });
check('three accounts register', a.status === 200 && b.status === 200 && c.status === 200, [a.status, b.status, c.status]);
/* the row no longer holds the name (users.username is its HMAC), so the fixture addresses it by id */
h.sql.prepare("UPDATE users SET display_name = 'Bob B' WHERE id = ?").run(b.data.user.id);

/* ---------- who gets in ---------- */
let r = await call(worker, h, '/api/admin/accounts');
check('no header is a 401', r.status === 401 && r.data.code === 'unauthorized', r.data);
check('and the 401 carries no rows', !r.data.users, r.data);

r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': 'wrong' } });
check('a wrong cleanup code is a 401', r.status === 401, r.data);

r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-key': 'wrong' } });
check('a wrong admin key is a 401', r.status === 401, r.data);

r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': CODE } });
check('the cleanup code opens it', r.status === 200, r.data);
const users = r.data.users || [];
check('every account is there, by id', users.length === 3 && users.map(u => u.username).join(',') === 'alice,bob,carol', users);
check('each row is exactly the four fields', users.every(u => JSON.stringify(Object.keys(u).sort()) === '["created_at","display_name","id","username"]'), users[0]);
check('a display name comes through', users[1].display_name === 'Bob B', users[1]);
check('and the owner is named', r.data.owner === 'alice', r.data.owner);
check('the answer is only owner and users', JSON.stringify(Object.keys(r.data).sort()) === '["owner","users"]', Object.keys(r.data));

r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-key': KEY } });
check('the admin key opens it too', r.status === 200 && (r.data.users || []).length === 3, r.data);

r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': CODE, 'x-key': 'wrong' } });
check('a good code is not undone by a wrong key', r.status === 200, r.status);

/* ---------- nothing is written ---------- */
h.reset();
r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': CODE } });
check('the call is reads only: not one run()', h.stats.run === 0, h.stats);
check('and it read the table it should', h.stats.all + h.stats.first >= 1, h.stats);
check('nothing changed', h.sql.prepare('SELECT count(*) AS n FROM users').get().n === 3 && h.sql.prepare('SELECT display_name FROM users WHERE id = ?').get(b.data.user.id).display_name === 'Bob B');

/* ---------- parameters and a body are not a thing ---------- */
r = await call(worker, h, '/api/admin/accounts?limit=1&id=2&username=bob', { headers: { 'x-cleanup-code': CODE } });
check('a query changes nothing', r.status === 200 && r.data.users.length === 3, r.data.users && r.data.users.length);
r = await call(worker, h, '/api/admin/accounts', { method: 'POST', headers: { 'x-cleanup-code': CODE }, body: { username: 'bob' } });
check('it is a GET only: a POST with a body is refused', r.status !== 200 && !r.data.users, [r.status, r.data]);
check('and that POST wrote nothing', h.sql.prepare('SELECT count(*) AS n FROM users').get().n === 3, h.sql.prepare('SELECT count(*) AS n FROM users').get().n);

/* ---------- with no code bound, the code path is closed and the key still works ---------- */
{
  h.env.CLEANUP_CODE = '';
  r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': '' } });
  check('an empty code is not a way in', r.status === 401, r.data);
  r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-cleanup-code': 'anything' } });
  check('and with no binding, no code is', r.status === 401, r.data);
  r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-key': KEY } });
  check('while the admin key still answers', r.status === 200 && r.data.users.length === 3 && r.data.owner === 'alice', r.data);
  h.env.CLEANUP_CODE = CODE;
}

/* ---------- an empty database is an empty list, not an error ---------- */
{
  h.sql.exec('DELETE FROM sessions');
  h.sql.exec('DELETE FROM users');
  await h.env.MEDIA.delete('cfg/owner');
  r = await call(worker, h, '/api/admin/accounts', { headers: { 'x-key': KEY } });
  check('no accounts is a 200 with an empty list', r.status === 200 && Array.isArray(r.data.users) && r.data.users.length === 0, r.data);
  check('and no owner', r.data.owner === null, r.data.owner);
}

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
