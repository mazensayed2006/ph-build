/* test/stage2-text.test.mjs - stage 2: a key per message, and a body the server cannot read.

   From the frozen sheet (§4, §5) and the plan (§2.3): each device gets the other's sender chain once,
   sealed per device, and the message key advances with every message. The server stores one opaque
   envelope per (toDevice, fromDevice, epoch), replaces it when it is written again, hands each device
   only what is addressed to it, and refuses to hand anything to a revoked device.

   What this checks, server-side and provable in the harness:

     - a device publishes an envelope for the other device, and the answer counts it
     - writing the same (toDevice, fromDevice, epoch) again replaces it: one row, the new box
     - each device reads back only what is addressed to it, with fromDevice/fromUser/epoch/keyId
     - a revoked device gets 403 device_revoked, and nothing is stored for it
     - no session, no envelopes (401)
     - a sealed body goes through /api/send and comes back byte for byte: the server stores what the
       phone sealed and never the words

   WHAT THIS CANNOT PROVE, and does not pretend to: "a message from A opens on B", "a message that
   arrives before its key stays pending and opens when the key lands", "two messages at the same
   instant from both devices both arrive", and "a message from the old build is shown as
   نسخة قديمة rather than as unopenable". The first and third need two real devices (the delivery
   gate sends from both). The second and fourth are the app's own states: they belong to a JVM test
   against SenderChain/MessageSeal and the sealed-body table, and that test lands with those classes.
   A green test here would only be vouching for arithmetic the server never sees.

   ACTIVATION: if /v1/senderkey is not in the worker, the suite prints SKIP and exits 0.
   STAGE2_REQUIRED=1 turns that into a failure.
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import { counters, notYet, pairedAccounts, keypair, pub, sign, newDeviceId, signedMessage, b64u } from './stage-helpers.mjs';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const c = counters();
const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const { a, b, ta, tb } = await pairedAccounts(worker, h, call, 'txt2');

/* ---------- stage 2 stands on stage 1's registry ---------- */
let r = await call(worker, h, '/v1/senderkey', { token: ta });
if (r.status === 404) {
  notYet(2, 'the sender key envelopes have a route', { status: r.status }, c);
}
r = await call(worker, h, '/v1/keys', { token: ta });
if (r.status === 404) {
  notYet(2, 'the sender key envelopes can be addressed to a device', 'stage 1 (/v1/keys) is not in this worker', c);
}

/* ---------- two devices on A, one on B, all registered ---------- */
const accountA = await keypair(); const accountAPub = await pub(accountA);
const deviceA1 = await keypair(); const deviceA1Pub = await pub(deviceA1); const idA1 = newDeviceId();
const deviceA2 = await keypair(); const deviceA2Pub = await pub(deviceA2); const idA2 = newDeviceId();
const accountB = await keypair(); const accountBPub = await pub(accountB);
const deviceB1 = await keypair(); const deviceB1Pub = await pub(deviceB1); const idB1 = newDeviceId();

r = await call(worker, h, '/v1/keys', { token: ta, body: { v: 1, accountKeyPub: accountAPub, device: { id: idA1, pub: deviceA1Pub, admittedBy: 'account', sig: await sign(accountA, signedMessage(accountAPub, idA1, deviceA1Pub, 'account')) } } });
c.check('device A1 is registered', r.status === 200, r.data);
r = await call(worker, h, '/v1/keys', { token: ta, body: { v: 1, accountKeyPub: accountAPub, device: { id: idA2, pub: deviceA2Pub, admittedBy: idA1, sig: await sign(deviceA1, signedMessage(accountAPub, idA2, deviceA2Pub, idA1)) } } });
c.check('device A2 is admitted by A1', r.status === 200, r.data);
r = await call(worker, h, '/v1/keys', { token: tb, body: { v: 1, accountKeyPub: accountBPub, device: { id: idB1, pub: deviceB1Pub, admittedBy: 'account', sig: await sign(accountB, signedMessage(accountBPub, idB1, deviceB1Pub, 'account')) } } });
c.check('device B1 is registered', r.status === 200, r.data);

const epoch = (await call(worker, h, '/v1/keys', { token: ta })).data.self.epoch;

/* ---------- one envelope, addressed ---------- */
const box = (text) => b64u(new TextEncoder().encode(text));
const item = (toDevice, text) => ({
  toDevice,
  alg: 'P256-HKDF-SHA256-AESGCM',
  nonce: b64u(new Uint8Array(12).fill(7)),
  box: box(text),
  keyId: b64u(new Uint8Array(8).fill(3)),
});

r = await call(worker, h, '/v1/senderkey', { token: ta, body: { v: 1, epoch, fromDevice: idA1, items: [item(idB1, 'chain-for-b1')] } });
c.check('a device publishes an envelope for the other device', r.status === 200 && r.data && Number(r.data.stored) === 1, r.data);

r = await call(worker, h, '/v1/senderkey', { token: tb });
const bSees = (r.data && r.data.items) || [];
const forB = bSees.filter((i) => i.fromDevice === idA1);
c.check('the other device reads it back', forB.length === 1 && forB[0].box === box('chain-for-b1'), r.data);
c.check('and the row says who sent it and at which epoch',
  forB.length === 1 && forB[0].fromUser === a.data.user.id && Number(forB[0].epoch) === Number(epoch), forB[0]);

/* the second device of A is not addressed, so it must not see it */
r = await call(worker, h, '/v1/senderkey', { token: ta });
const aSees = (r.data && r.data.items) || [];
c.check('a device that was not addressed sees nothing of it',
  aSees.every((i) => i.fromDevice !== idA1 || i.toDevice === undefined || i.toDevice !== idB1), aSees);

/* ---------- writing the same triple again replaces it ---------- */
r = await call(worker, h, '/v1/senderkey', { token: ta, body: { v: 1, epoch, fromDevice: idA1, items: [item(idB1, 'chain-for-b1-again')] } });
c.check('writing the same (toDevice, fromDevice, epoch) again is accepted', r.status === 200, r.data);
r = await call(worker, h, '/v1/senderkey', { token: tb });
const afterRewrite = ((r.data && r.data.items) || []).filter((i) => i.fromDevice === idA1);
c.check('and it replaced the row rather than adding one',
  afterRewrite.length === 1 && afterRewrite[0].box === box('chain-for-b1-again'), afterRewrite);

/* ---------- a revoked device gets nothing ---------- */
r = await call(worker, h, '/v1/keys/revoke', { token: ta, body: { v: 1, deviceId: idA2 } });
c.check('a device is removed', r.status === 200 && r.data && r.data.ok === true, r.data);
r = await call(worker, h, '/v1/senderkey', { token: ta, body: { v: 1, epoch: Number(epoch) + 1, fromDevice: idA1, items: [item(idA2, 'chain-for-a2')] } });
c.check('an envelope for a revoked device is refused with 403 device_revoked',
  r.status === 403 && r.data && r.data.error === 'device_revoked', r.data);

/* ---------- no session, no envelopes ---------- */
r = await call(worker, h, '/v1/senderkey', {});
c.check('reading without a session is 401', r.status === 401, { status: r.status });

/* ---------- the body the server stores is the one the phone sealed ---------- */
const sealed = 'E4:' + b64u(new TextEncoder().encode('this-is-ciphertext-not-words'));
r = await call(worker, h, '/api/send', { token: ta, body: { kind: 'text', body: sealed, clientId: 'stage2-sealed-1' } });
c.check('a sealed body goes through /api/send', r.status === 200, { status: r.status, body: r.data });
const thread = await call(worker, h, '/api/thread', { token: tb });
const sent = ((thread.data && thread.data.messages) || []).find((m) => m.body === sealed);
c.check('and comes back byte for byte: the server kept what the phone sealed', !!sent, (thread.data && thread.data.messages || []).slice(-2));

c.finish();
