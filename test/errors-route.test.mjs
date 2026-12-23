/* test/errors-route.test.mjs - the phone's own error log reaches the server.

   ErrorUpload has posted to `api/errors` on every launch since it was written, and the route did
   not exist: every log stayed on the phone, so a failure on a device could not be read from this
   side at all. These checks cover the route that now takes it:

     - no session -> 401, nothing stored
     - a post with entries -> stored, and read back by the admin key
     - a read without the admin key -> 403
     - a post with no entries -> 200 and nothing written
     - a body that is not an object -> 400
     - a long entry is cut, not rejected
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();
h.env.ADMIN_KEY = 'test-admin-key';
/* a table the route has not created yet counts as nothing stored */
const count = (t) => { try { return h.sql.prepare('SELECT count(*) AS n FROM ' + t).get().n; } catch (e) { return 0; } };

const me = await call(worker, h, '/api/register', { body: { username: 'mazen', password: 'mazen-password-1' } });
const token = me.data.token;
check('an account registers', me.status === 200 && !!token, me.data);

let r = await call(worker, h, '/api/errors', { body: { device: 'Pixel', entries: [{ ts: 1, type: 'E', message: 'm' }] } });
check('no session -> 401', r.status === 401, r.data);
check('and nothing was stored', count('app_errors') === 0);

r = await call(worker, h, '/api/errors', { token, body: {
  device: 'Pixel 7', appVersion: '1.2.3', ts: 1798000000000,
  entries: [{ ts: 1798000000000, type: 'java.lang.IllegalStateException', message: 'the store has no account password', topFrames: ['at a', 'at b'] }]
} });
check('a post with a session is kept', r.status === 200 && r.data.ok === true && r.data.kept === 1, r.data);

r = await call(worker, h, '/api/errors');
check('reading it needs the admin key', r.status === 403, r.data);
r = await call(worker, h, '/api/errors', { headers: { 'x-key': 'test-admin-key' } });
const row = (r.data.rows || [])[0];
check('the admin key reads it back', r.status === 200 && !!row && row.device === 'Pixel 7' && row.app_version === '1.2.3', r.data);
const stored = JSON.parse(row.entries)[0];
check('with the entry as it was sent', stored.type === 'java.lang.IllegalStateException' && stored.frames.length === 2, stored);

r = await call(worker, h, '/api/errors', { token, body: { device: 'Pixel 7', entries: [] } });
check('an empty log is accepted and stores nothing', r.status === 200 && r.data.kept === 0, r.data);
check('so there is still one row', count('app_errors') === 1);

r = await call(worker, h, '/api/errors', { token, body: [1, 2, 3] });
check('a body that is not an object is refused', r.status === 400, r.data);

const long = 'x'.repeat(900);
r = await call(worker, h, '/api/errors', { token, body: { device: long, entries: [{ type: long, message: long }] } });
const cut = (await call(worker, h, '/api/errors', { headers: { 'x-key': 'test-admin-key' } })).data.rows[0];
check('a long field is cut, not rejected', r.status === 200 && cut.device.length === 60 && JSON.parse(cut.entries)[0].message.length === 400, [r.data, cut.device.length]);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
