/* test/recovery-app-slot.test.mjs - the recovery rows belong to the app account.

   This worker has the app's own tables (users, sessions) and no bridge database at all, which is the
   deployment the app runs on. Every route used to look the caller up in the bridge's table, so on
   this worker they answered 500 to everybody; the row was then filed under a number the request
   named. Now the session is the identity: `users.id` behind the same Bearer token every other call
   carries, one slot per account, and the number and aci stay inside the sealed material where they
   cannot authorize anything.

   The bridge's own path is covered by recovery-bridge-store.test.mjs, which stands a Turso next to
   this database; this file is the deployment with no Turso at all. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
const rowAt = async (key) => { const raw = await h.env.MEDIA.get(key); return raw ? JSON.parse(raw) : null; };

const a = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'd1' } });
const b = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'd1' } });
check('two accounts to write with', a.status === 200 && b.status === 200 && !!a.data.token && !!b.data.token, a.data);
const ta = a.data.token, tb = b.data.token;
const ida = a.data.user.id, idb = b.data.user.id;

const sealed = { purpose: 1, suite: 1, envelope: 'c2VhbGVkLWVudmVsb3Bl', expiresAt: 0 };

/* ---------- 1. the app session can write, and the row is the account's ---------- */
let r = await call(worker, h, '/v1/recovery/envelope', { method: 'PUT', token: ta, body: sealed });
check('the app session can leave an envelope', r.status === 200 && r.data.stored === true, r.data);
const own = await rowAt('rec/env/u' + ida + '/1');
check('the row is filed under the account, not a number', !!own && !!own.items['1'], own);

/* ---------- 2. and read it back ---------- */
r = await call(worker, h, '/v1/recovery/envelope', { token: ta });
check('the same account reads it back', r.status === 200 && r.data.envelopes.length === 1 && r.data.envelopes[0].envelope === sealed.envelope, r.data);

/* ---------- 3. another account sees nothing of it ---------- */
r = await call(worker, h, '/v1/recovery/envelope', { token: tb });
check("another account's read is empty", r.status === 200 && r.data.envelopes.length === 0, r.data);

/* ---------- 4. a number in the body does not move the row ---------- */
r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT', token: tb,
  body: { purpose: 1, suite: 1, envelope: 'b3RoZXItc2VhbGVk', e164: '+201005613464', aci: 'somebody-else' }
});
check('a body naming another number still writes the session own row', r.status === 200 && !!(await rowAt('rec/env/u' + idb + '/1')), r.data);

/* ---------- 5. no session, and Basic with no bridge store: 401, never 500 ---------- */
r = await call(worker, h, '/v1/recovery/envelope', {});
check('no session is 401', r.status === 401, r.data);
r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT',
  headers: { authorization: 'Basic ' + Buffer.from('+201005613464:pw-real').toString('base64') },
  body: sealed
});
check('a Basic header on a worker with no bridge store is 401, not 500', r.status === 401, r.data);

/* ---------- 6. history, same identity ---------- */
r = await call(worker, h, '/v1/recovery/history', { method: 'PUT', token: ta, body: { aci: 'whatever-aci', seq: 2, blob: 'aGlzdG9yeQ==' } });
check('a snapshot is stored for the account', r.status === 200 && r.data.stored === true, r.data);
r = await call(worker, h, '/v1/recovery/history', { token: ta });
check('and read back newest first', r.status === 200 && r.data.snapshots.length === 1 && r.data.snapshots[0].seq === 2, r.data);
r = await call(worker, h, '/v1/recovery/history', { token: tb });
check("another account's history is empty", r.status === 200 && r.data.snapshots.length === 0, r.data);

/* ---------- 7. the verifier route the client has always called ---------- */
r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', token: ta, body: { proof: 'A'.repeat(43) } });
check('the verifier route answers now', r.status === 200 && r.data.stored === true, r.data);
const proofRow = await h.env.MEDIA.get('rec/ver/u' + ida);
check('and the proof is kept under the account', !!proofRow && typeof JSON.parse(proofRow).h === 'string');
r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', token: ta, body: { proof: 'short' } });
check('a proof of the wrong shape is refused', r.status === 400, r.data);
r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', body: { proof: 'A'.repeat(43) } });
check('and the route needs a session', r.status === 401, r.data);

/* ---------- 8. delete takes only the account's own row ---------- */
r = await call(worker, h, '/v1/recovery/envelope', { method: 'DELETE', token: ta, body: {} });
check('the account deletes its own envelope', r.status === 200 && r.data.deleted === 1, r.data);
r = await call(worker, h, '/v1/recovery/envelope', { token: ta });
check('and it is gone', r.status === 200 && r.data.envelopes.length === 0, r.data);
r = await call(worker, h, '/v1/recovery/envelope', { token: tb });
check("the other account's envelope survived", r.status === 200 && r.data.envelopes.length === 1, r.data);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
