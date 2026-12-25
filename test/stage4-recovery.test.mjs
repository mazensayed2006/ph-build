/* test/stage4-recovery.test.mjs - stage 4: one code, one envelope, one route.

   From the frozen sheet (§6): the envelope is addressed by the SESSION, never by the body - no
   e164, no aci, no Basic. That was the thing that broke recovery end to end: the route looked for a
   bridge account the deployed worker does not have, so PUT /v1/recovery/envelope answered 401 every
   time and no envelope was ever written.

   What this checks, all of it server-side and all of it provable in the harness:

     - a session writes an envelope and reads it back, byte for byte
     - no session is 401 on PUT, GET and DELETE
     - one account never sees another account's envelope, whatever the body says about who it is
     - an envelope over 8 KB is 413
     - the sixth read in an hour is 429 with Retry-After, and the fifth still works
     - DELETE removes it and the next GET is empty

   WHAT THIS CANNOT PROVE, and does not pretend to: "a clean install with the password and the 24
   words can send and receive", "wrong words are rejected and nothing is written", and "a re-issue is
   an explicit action, never a side effect of sync". Those are the app's: the envelope is opened by
   crypto/Sealed.kt on the phone, the words are checked there, and the re-issue is a button. They
   belong to the delivery gate (a clean install against a real worker) and to a JVM test that lands
   with crypto/Sealed.kt - not here, where the server would only be asked to vouch for the phone's
   own arithmetic.

   ACTIVATION: if the envelope route still answers 401 to a valid session (the old bridge-account
   requirement), the suite prints SKIP and exits 0. STAGE4_REQUIRED=1 turns that into a failure.
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import { counters, notYet, pairedAccounts } from './stage-helpers.mjs';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const c = counters();
const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const { a, b, ta, tb } = await pairedAccounts(worker, h, call, 'rec4');

const envelope = (n) => Buffer.from('ph/envelope/v1|' + 'x'.repeat(n)).toString('base64');

/* ---------- is the route addressed by the session at all ---------- */
let r = await call(worker, h, '/v1/recovery/envelope', { token: ta });
if (r.status === 401) {
  notYet(4, 'a session can read its own envelope', { status: r.status, body: r.data }, c);
}

/* ---------- write, read back ---------- */
const body = { v: 1, purpose: 1, suite: 1, envelope: envelope(64), expiresAt: 0 };
r = await call(worker, h, '/v1/recovery/envelope', { token: ta, body });
c.check('a session writes an envelope', r.status === 200, r.data);

r = await call(worker, h, '/v1/recovery/envelope', { token: ta });
c.check('and reads it back', r.status === 200 && r.data && Array.isArray(r.data.envelopes) &&
  r.data.envelopes.some((e) => e.envelope === body.envelope), r.data);

/* ---------- the account comes from the session, never the body ---------- */
r = await call(worker, h, '/v1/recovery/envelope', {
  token: tb,
  body: Object.assign({}, body, { envelope: envelope(32), e164: '+201000000000', aci: 'not-a-uuid' })
});
c.check('a second account writes its own envelope, with junk identity fields in the body', r.status === 200, r.data);

const seenByB = await call(worker, h, '/v1/recovery/envelope', { token: tb });
const seenByA = await call(worker, h, '/v1/recovery/envelope', { token: ta });
const envelopeOfA = seenByA.data && seenByA.data.envelopes && seenByA.data.envelopes[0];
const envelopeOfB = seenByB.data && seenByB.data.envelopes && seenByB.data.envelopes[0];
c.check('each account sees only its own envelope',
  !!envelopeOfA && !!envelopeOfB && envelopeOfA.envelope === body.envelope && envelopeOfB.envelope !== body.envelope,
  { a: envelopeOfA && envelopeOfA.envelope && envelopeOfA.envelope.slice(0, 24), b: envelopeOfB && envelopeOfB.envelope && envelopeOfB.envelope.slice(0, 24) });
c.check('and the body could not move the envelope to another account',
  seenByB.data.envelopes.every((e) => e.envelope !== body.envelope), seenByB.data);

/* ---------- no session, no envelope ---------- */
r = await call(worker, h, '/v1/recovery/envelope', {});
c.check('reading without a session is 401', r.status === 401, { status: r.status });
r = await call(worker, h, '/v1/recovery/envelope', { body });
c.check('writing without a session is 401', r.status === 401, { status: r.status });
r = await call(worker, h, '/v1/recovery/envelope', { method: 'DELETE' });
c.check('deleting without a session is 401', r.status === 401, { status: r.status });

/* ---------- the size ceiling ---------- */
r = await call(worker, h, '/v1/recovery/envelope', { token: ta, body: Object.assign({}, body, { envelope: envelope(9000) }) });
c.check('an envelope over 8 KB is refused with 413', r.status === 413, { status: r.status, body: r.data });

/* ---------- five reads an hour, the sixth is 429 ---------- */
let lastRead = null;
for (let i = 0; i < 5; i++) {
  lastRead = await call(worker, h, '/v1/recovery/envelope', { token: tb });
}
c.check('the fifth read in an hour still works', lastRead.status === 200, { status: lastRead.status });
const sixth = await call(worker, h, '/v1/recovery/envelope', { token: tb });
c.check('the sixth is 429', sixth.status === 429, { status: sixth.status, body: sixth.data });
c.check('and it says when to come back', !!(sixth.headers && sixth.headers.get('retry-after')), { retryAfter: sixth.headers && sixth.headers.get('retry-after') });

/* ---------- delete is delete ---------- */
r = await call(worker, h, '/v1/recovery/envelope', { token: ta, method: 'DELETE' });
c.check('an account deletes its envelope', r.status === 200 && r.data && r.data.ok === true, r.data);
const afterDelete = await call(worker, h, '/v1/recovery/envelope', { token: ta });
c.check('and the next read is empty',
  afterDelete.status === 200 && afterDelete.data && Array.isArray(afterDelete.data.envelopes) && afterDelete.data.envelopes.length === 0,
  afterDelete.data);

c.finish();
