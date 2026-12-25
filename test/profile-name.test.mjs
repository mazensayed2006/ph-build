/* test/profile-name.test.mjs - an account renames itself, and the other phone reads that name.

   The chat header showed "Unknown" because the recipient row had no name at all, and the only
   route that could write a display name was the admin one behind x-key. POST /api/me is the
   account's own door: session only, 1-40 characters, sealed like the admin route seals it. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';
const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'phone-a' } });
const bob = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b' } });
const tA = alice.data.token, tB = bob.data.token;

let r = await call(worker, h, '/api/me', { token: tA, body: { displayName: 'Mazen' } });
check('an account names itself', r.status === 200 && r.data.displayName === 'Mazen', r.data);

r = await call(worker, h, '/api/me', { token: tA });
check('and the name comes back on /api/me', r.status === 200 && r.data.user.displayName === 'Mazen', r.data.user);

r = await call(worker, h, '/api/me', { token: tA, body: { displayName: '   ' } });
check('an empty name is refused', r.status === 400, r.data);

r = await call(worker, h, '/api/me', { token: tA, body: { displayName: 'x'.repeat(80) } });
check('a name is cut at forty characters', r.status === 200 && r.data.displayName.length === 40, r.data);

r = await call(worker, h, '/api/me', { body: { displayName: 'nobody' } });
check('no session, no rename', r.status === 401, r.data);

r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });
check('the owner pairs with bob', r.status === 200, r.data);
r = await call(worker, h, '/api/me', { token: tB, body: { displayName: 'The other phone' } });
check('bob names himself', r.status === 200 && r.data.displayName === 'The other phone', r.data);
const seenByAlice = await call(worker, h, '/api/me', { token: tA });
check('alice sees the name bob chose', seenByAlice.data.peer && seenByAlice.data.peer.displayName === 'The other phone', seenByAlice.data.peer);
const seenByBob = await call(worker, h, '/api/me', { token: tB });
check('bob sees the name alice chose', seenByBob.data.peer && seenByBob.data.peer.displayName && seenByBob.data.peer.displayName.length === 40, seenByBob.data.peer);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
