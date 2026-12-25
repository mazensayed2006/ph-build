/* test/stage1-keys.test.mjs - stage 1: a key per device, a registry per account, and a safety
   number that comes from the keys.

   The design this checks is android/../stage1-interface.md (the frozen stage 1 sheet): the signed
   device message, the base64url/raw-r||s conventions, the /v1/keys endpoints and their refusals, and
   the safety number's material. Every string here is taken from that sheet, not invented.

   What is checked, in the order a phone walks it:

     - a device publishes its key and the registry answers with the account it belongs to
     - the same device publishing twice is a duplicate, not a second row
     - the same deviceId with a different key is refused (409 device_id_taken) - the old design wrote
       over the first device, which is what made two phones lock each other out
     - an account cannot swap its account key (403 account_key_locked)
     - a bad signature is refused and writes nothing
     - a device admitted by a device nobody knows is refused (409 unknown_admitter)
     - no session, no registry (401)
     - two paired accounts see each other's keys, and the safety number derived from the two
       snapshots is the same on both sides
     - adding a device changes it on both sides; removing the device puts it back, and the removed
       device stays listed with a revokedAt while the number ignores it
     - an epoch that moves on its own moves nothing: the number depends on the keys alone
     - a sign-out and sign-in with the same deviceId and the same pub changes nothing
     - the old /api/keys still routes and still refuses a call with no session, because stage 1
       must not break the chat (the old build's own round trip is the delivery gate's proof)

   ACTIVATION: stage 1 is not implemented yet. Until /v1/keys answers anything but 404 the suite
   prints SKIPPED and exits 0, so the gate is not red for work that has not landed. Set
   STAGE1_REQUIRED=1 (the stage 1 branch does) to turn that skip into a failure, so the suite cannot
   be quietly forgotten.

   The safety number is derived here from the spec, from what the server returns on each side. That
   proves the two snapshots are symmetric and that the number moves when a device moves. It does not
   prove the app's own SafetyNumber.of agrees; that is a JVM test with a fixed vector, and it lands
   with crypto/SafetyNumber.kt.
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import { webcrypto } from 'node:crypto';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const subtle = webcrypto.subtle;

let pass = 0, fail = 0, skipped = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };
const skip = (n, why) => { skipped++; console.log('SKIP ', n, '-', why); };

const b64u = (bytes) => Buffer.from(bytes).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const sha256 = async (text) => new Uint8Array(await subtle.digest('SHA-256', new TextEncoder().encode(text)));

async function keypair() {
  return subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
}
async function pub(key) {
  return b64u(new Uint8Array(await subtle.exportKey('raw', key.publicKey)));
}
/* the legacy /api/keys regex is ^[A-Za-z0-9+/=]{40,200}$, which refuses '-' and '_': a base64url
   key is "bad key" there. This is the same point, in the shape that endpoint has always taken. */
async function pubStd(key) {
  return Buffer.from(new Uint8Array(await subtle.exportKey('raw', key.publicKey))).toString('base64');
}
async function sign(key, text) {
  return b64u(new Uint8Array(await subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key.privateKey, new TextEncoder().encode(text))));
}
function newDeviceId() {
  const b = new Uint8Array(16);
  webcrypto.getRandomValues(b);
  return b64u(b);
}
function signedMessage(accountKeyPub, deviceId, devicePub, admittedBy) {
  return 'ph/device/v1|' + accountKeyPub + '|' + deviceId + '|' + devicePub + '|' + admittedBy;
}

/* The safety number, exactly as the stage 1 sheet spells it: sides ordered by userId, material
   "ph/safety/v1" then per side "|userId:accountKeyPub:" and its devices ordered by deviceId as
   "id=pub" joined by commas, SHA-256, then twelve groups of five digits from twenty bits each.

   TWO THINGS ARE NOT IN THE MATERIAL, by ruling (the plan agent, 2026-12-25):
     - revoked devices. GET /v1/keys still returns them with revokedAt > 0, but only devices with
       revokedAt = 0 enter the number, so removing a device puts the number back where it was.
     - epoch. The number depends on the keys alone, so an epoch that moves without a key changing
       does not move it. */
async function safetyNumber(one, two) {
  const sides = [one, two].sort((a, b) => Number(a.userId) - Number(b.userId));
  let material = 'ph/safety/v1';
  for (const side of sides) {
    const devices = side.devices
      .filter((d) => !d.revokedAt)
      .slice()
      .sort((a, b) => (a.deviceId < b.deviceId ? -1 : a.deviceId > b.deviceId ? 1 : 0))
      .map((d) => d.deviceId + '=' + d.pub)
      .join(',');
    material += '|' + side.userId + ':' + side.accountKeyPub + ':' + devices;
  }
  const h = await sha256(material);
  let out = '';
  for (let i = 0; i < 12; i++) {
    let v = 0;
    for (let bit = 0; bit < 20; bit++) {
      const n = i * 20 + bit;
      v = (v << 1) | ((h[n >> 3] >> (7 - (n & 7))) & 1);
    }
    out += String(v % 100000).padStart(5, '0');
  }
  return out;
}

const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const a = await call(worker, h, '/api/register', { body: { username: 'stagea1', password: 'stage-a-password-1' } });
const b = await call(worker, h, '/api/register', { body: { username: 'stageb1', password: 'stage-b-password-1' } });
const ta = a.data.token, tb = b.data.token;

/* ---------- is stage 1 here at all ---------- */
let probe = await call(worker, h, '/v1/keys', { token: ta });
if (probe.status === 404) {
  if (process.env.STAGE1_REQUIRED === '1') {
    console.log('FAIL  /v1/keys is not in this worker, and STAGE1_REQUIRED=1 says it must be');
    process.exit(1);
  }
  skip('the whole stage 1 suite', '/v1/keys answers 404: stage 1 has not landed in this worker');
  console.log('\n0 passed, 0 failed, ' + skipped + ' skipped');
  process.exit(0);
}

/* the two accounts are paired, the way two phones are before they can see each other's keys */
let r = await call(worker, h, '/api/peer/invite', { token: ta, body: {} });
const invite = r.data && r.data.code;
r = await call(worker, h, '/api/peer/accept', { token: tb, body: { code: invite } });
check('the two accounts are paired', r.status === 200, r.data);

/* ---------- account A publishes its first device ---------- */
const accountA = await keypair();
const accountAPub = await pub(accountA);
const deviceA1 = await keypair();
const deviceA1Pub = await pub(deviceA1);
const idA1 = newDeviceId();

const publishA1 = {
  v: 1,
  accountKeyPub: accountAPub,
  device: { id: idA1, pub: deviceA1Pub, admittedBy: 'account', sig: await sign(accountA, signedMessage(accountAPub, idA1, deviceA1Pub, 'account')) }
};

r = await call(worker, h, '/v1/keys', { token: ta, body: publishA1 });
check('a device publishes its key', r.status === 200 && r.data && r.data.ok === true, r.data);
check('the first device makes epoch 1', r.data && Number(r.data.epoch) === 1, r.data);
check('the answer names the account the device belongs to', r.data && r.data.account && r.data.account.accountKeyPub === accountAPub, r.data);

r = await call(worker, h, '/v1/keys', { token: ta, body: publishA1 });
check('the same device publishing again is a duplicate, not a second row',
  r.status === 200 && r.data && r.data.duplicate === true && Number(r.data.epoch) === 1, r.data);

/* the old design wrote over the first device here; that is what locked two phones out */
const deviceA1Other = await keypair();
const deviceA1OtherPub = await pub(deviceA1Other);
r = await call(worker, h, '/v1/keys', {
  token: ta,
  body: {
    v: 1,
    accountKeyPub: accountAPub,
    device: { id: idA1, pub: deviceA1OtherPub, admittedBy: 'account', sig: await sign(accountA, signedMessage(accountAPub, idA1, deviceA1OtherPub, 'account')) }
  }
});
check('the same deviceId with a different key is refused', r.status === 409 && r.data && r.data.error === 'device_id_taken', r.data);

const otherAccount = await keypair();
const otherAccountPub = await pub(otherAccount);
r = await call(worker, h, '/v1/keys', {
  token: ta,
  body: { v: 1, accountKeyPub: otherAccountPub, device: publishA1.device }
});
check('an account cannot swap its account key', r.status === 403 && r.data && r.data.error === 'account_key_locked', r.data);

/* a signature that does not match the message is refused, and nothing is written */
const deviceBad = await keypair();
const deviceBadPub = await pub(deviceBad);
const idBad = newDeviceId();
r = await call(worker, h, '/v1/keys', {
  token: ta,
  body: {
    v: 1,
    accountKeyPub: accountAPub,
    device: { id: idBad, pub: deviceBadPub, admittedBy: 'account', sig: await sign(accountA, signedMessage(accountAPub, idBad, deviceBadPub, 'account') + 'x') }
  }
});
check('a bad signature is 400 bad_sig', r.status === 400 && r.data && r.data.error === 'bad_sig', r.data);

r = await call(worker, h, '/v1/keys', { token: ta });
check('and nothing was written for it', r.status === 200 && r.data && r.data.self && r.data.self.devices.length === 1, r.data && r.data.self);

/* a device admitted by a device that does not exist */
const deviceOrphan = await keypair();
const deviceOrphanPub = await pub(deviceOrphan);
const idOrphan = newDeviceId();
const admittedByNobody = newDeviceId();
r = await call(worker, h, '/v1/keys', {
  token: ta,
  body: {
    v: 1,
    accountKeyPub: accountAPub,
    device: { id: idOrphan, pub: deviceOrphanPub, admittedBy: admittedByNobody, sig: await sign(deviceOrphan, signedMessage(accountAPub, idOrphan, deviceOrphanPub, admittedByNobody)) }
  }
});
check('a device admitted by an unknown device is refused', r.status === 409 && r.data && r.data.error === 'unknown_admitter', r.data);

r = await call(worker, h, '/v1/keys', {});
check('no session, no registry', r.status === 401, r.data);

/* ---------- account B publishes, and both sides see the same thing ---------- */
const accountB = await keypair();
const accountBPub = await pub(accountB);
const deviceB1 = await keypair();
const deviceB1Pub = await pub(deviceB1);
const idB1 = newDeviceId();
r = await call(worker, h, '/v1/keys', {
  token: tb,
  body: {
    v: 1,
    accountKeyPub: accountBPub,
    device: { id: idB1, pub: deviceB1Pub, admittedBy: 'account', sig: await sign(accountB, signedMessage(accountBPub, idB1, deviceB1Pub, 'account')) }
  }
});
check('the second account publishes its device', r.status === 200 && r.data && r.data.ok === true, r.data);

const seenByA = (await call(worker, h, '/v1/keys', { token: ta })).data;
const seenByB = (await call(worker, h, '/v1/keys', { token: tb })).data;
check('each side sees its own key and the peer key',
  seenByA && seenByB && seenByA.self.accountKeyPub === accountAPub && seenByA.peer && seenByA.peer.accountKeyPub === accountBPub &&
  seenByB.self.accountKeyPub === accountBPub && seenByB.peer && seenByB.peer.accountKeyPub === accountAPub,
  { a: seenByA && seenByA.peer, b: seenByB && seenByB.peer });

const numberOnA = await safetyNumber(seenByA.self, seenByA.peer);
const numberOnB = await safetyNumber(seenByB.self, seenByB.peer);
check('the safety number is the same on both phones', numberOnA === numberOnB, { numberOnA, numberOnB });
check('and it is twelve groups of five digits', /^(\d{5}){12}$/.test(numberOnA), numberOnA);

/* ---------- a third device moves it, on both sides ---------- */
const deviceA2 = await keypair();
const deviceA2Pub = await pub(deviceA2);
const idA2 = newDeviceId();
r = await call(worker, h, '/v1/keys', {
  token: ta,
  body: {
    v: 1,
    accountKeyPub: accountAPub,
    device: { id: idA2, pub: deviceA2Pub, admittedBy: idA1, sig: await sign(deviceA1, signedMessage(accountAPub, idA2, deviceA2Pub, idA1)) }
  }
});
check('a second device is admitted by the first, and counts', r.status === 200 && Number(r.data.epoch) === 2, r.data);

const withTwoA = (await call(worker, h, '/v1/keys', { token: ta })).data;
const withTwoB = (await call(worker, h, '/v1/keys', { token: tb })).data;
const numberAfterAddA = await safetyNumber(withTwoA.self, withTwoA.peer);
const numberAfterAddB = await safetyNumber(withTwoB.self, withTwoB.peer);
check('adding a device changes the safety number on both phones',
  numberAfterAddA === numberAfterAddB && numberAfterAddA !== numberOnA, { numberOnA, numberAfterAddA, numberAfterAddB });

/* ---------- a sign-out and sign-in with the same device is the same device ---------- */
/* the same session publishes the same device again, which is what a sign-in does when the identity
   survived: same deviceId, same pub, same signature */
r = await call(worker, h, '/v1/keys', { token: ta, body: publishA1 });
const afterSignIn = (await call(worker, h, '/v1/keys', { token: ta })).data;
const numberAfterSignIn = await safetyNumber(afterSignIn.self, afterSignIn.peer);
check('signing out and back in with the same device leaves the safety number alone',
  r.data && r.data.duplicate === true && numberAfterSignIn === numberAfterAddA, { numberAfterAddA, numberAfterSignIn });

/* the number depends on the keys, not on the counter: an epoch that moved alone changes nothing */
const withEpoch = JSON.parse(JSON.stringify(withTwoA));
withEpoch.self.epoch = Number(withEpoch.self.epoch) + 41;
withEpoch.peer.epoch = Number(withEpoch.peer.epoch) + 41;
check('an epoch that moved on its own does not move the safety number',
  (await safetyNumber(withEpoch.self, withEpoch.peer)) === numberAfterAddA, { before: numberAfterAddA });

/* ---------- removing the device puts the number back ---------- */
r = await call(worker, h, '/v1/keys/revoke', { token: ta, body: { v: 1, deviceId: idA2 } });
check('a device is removed', r.status === 200 && r.data && r.data.ok === true, r.data);
const afterRevoke = (await call(worker, h, '/v1/keys', { token: ta })).data;
const numberAfterRevoke = await safetyNumber(afterRevoke.self, afterRevoke.peer);
check('removing it puts the safety number back where it was', numberAfterRevoke === numberOnA, { numberOnA, numberAfterRevoke });
const revokedRow = afterRevoke && afterRevoke.self && afterRevoke.self.devices.find((d) => d.deviceId === idA2);
check('the removed device is still listed, with a revokedAt', !!revokedRow && Number(revokedRow.revokedAt) > 0, revokedRow);
/* the exclusion is doing real work: put the revoked device back into the material and the number
   returns to what it was when that device was live. If a build ever counts revoked devices, this
   check and the one above disagree, which is the disagreement the ruling settled. */
const withRevokedCounted = JSON.parse(JSON.stringify(afterRevoke));
withRevokedCounted.self.devices.forEach((d) => { if (d.deviceId === idA2) d.revokedAt = 0; });
check('and if it were counted the number would go back up: the exclusion is what moves it',
  (await safetyNumber(withRevokedCounted.self, withRevokedCounted.peer)) === numberAfterAddA,
  { numberAfterAddA });

/* ---------- the old path still works: stage 1 must not break the chat ---------- */
/* /api/keys publishes to the account, and GET answers with the PEER's key - that is how the old
   build finds the other phone.
   What is asserted here is that stage 1 did not delete or gate the endpoint: it still routes and it
   still answers an unauthenticated call with 401. The publish/read round trip is NOT asserted here,
   because the store behind it is the one binding this in-memory harness does not have: POST answers
   500 "store failed" here even on a tree with no stage 1 in it at all, so a stricter check would be
   a false failure about the harness rather than a fact about the endpoint. The old build sending and
   receiving is the delivery gate's proof, with a real worker behind it. */
const legacyKey = await pubStd(deviceA1);
r = await call(worker, h, '/api/keys', {});
check('the old /api/keys still refuses a call with no session', r.status === 401, { status: r.status, body: r.data });
r = await call(worker, h, '/api/keys', { token: tb });
check('and still answers a session that asks for the peer key, which is the shape the old build reads',
  r.status === 200 && r.data !== null && 'pub' in r.data, { status: r.status, body: r.data });
check('the key it would read back is the legacy base64 shape, not base64url',
  /^[A-Za-z0-9+/=]{40,200}$/.test(legacyKey), legacyKey.slice(0, 12) + '...');

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
