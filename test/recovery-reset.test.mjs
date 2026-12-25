/* test/recovery-reset.test.mjs - the signed-out reset, and the other-devices sign-out.

   What this suite is for:

     1. PUT /v1/recovery/verify takes the proof with the account's session and writes it under the
        account's own slot. No session, no row.
     2. POST /v1/recovery/password replaces the password with the words as the only proof: no
        session, no old password, no envelope opened. Wrong words, an unknown name and an account
        with no proof on file all answer the same thing; the attempt is counted.
     3. The reset leaves the key material alone: the envelope, the history and the proof in KV are
        byte for byte what they were, and the proof is not spent by a reset.
     4. The reset ends every other session and hands this phone a token that works.
     5. POST /api/sessions/revoke-others ends every session but the caller's, and the caller's new
        token works while the old one does not.

   The slot is the account's own (`rec/ver/u<id>`), which is why this suite needs no bridge rows:
   the account is an app account, and its session is the only thing that names it.

   It runs against the built bundle (node build.mjs first), the way the other suites do. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();

/* ---------- an account, made the way the app makes one ---------- */
let r = await call(worker, h, '/api/register', { body: { username: 'mazen', password: 'old-password-1' } });
check('register answers a session', r.status === 200 && !!r.data.token, r.data);
const userId = r.data.user.id;
const slot = 'u' + userId;
const firstToken = r.data.token;

/* a second session, as a second phone would have */
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'old-password-1' } });
check('a second device signs in', r.status === 200 && !!r.data.token, r.data);
const otherToken = r.data.token;

/* ---------- 1. the proof ---------- */
const PROOF = 'A'.repeat(43);          /* 32 bytes base64url, the shape the phone derives */

r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', body: { proof: PROOF } });
check('the proof is refused with no session', r.status === 401, r.data);

r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', token: firstToken, body: { proof: 'short' } });
check('a proof of the wrong shape is refused', r.status === 400, r.data);

r = await call(worker, h, '/v1/recovery/verify', { method: 'PUT', token: firstToken, body: { proof: PROOF } });
check('the proof is stored under the account the session names', r.status === 200 && r.data.stored === true, r.data);
/* the slot holds a one-way hash of the proof, not the proof: `{"h":"<sha256>","at":<ms>}` */
const storedDoc = JSON.parse(await h.env.MEDIA.get('rec/ver/' + slot) || '{}');
check('and it is that account\'s own slot, holding a hash rather than the proof',
  storedDoc.h && storedDoc.h.length === 64 && storedDoc.h !== PROOF, storedDoc);

/* key material and a history snapshot, so the reset can be shown not to touch them */
await h.env.MEDIA.put('rec/env/' + slot + '/1', JSON.stringify({ e164: slot, purpose: 1, items: { 1: { envelope: 'c2VhbGVk', expiresAt: 0, updatedAt: 1 } } }));
await h.env.MEDIA.put('rec/hist/' + slot, JSON.stringify({ items: [{ seq: 3, blob: 'aGlzdG9yeQ' }] }));
const envelopeBefore = await h.env.MEDIA.get('rec/env/' + slot + '/1');
const historyBefore = await h.env.MEDIA.get('rec/hist/' + slot);

/* ---------- 2. the reset ---------- */
r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'mazen', proof: 'B'.repeat(43), next: 'new-password-1' }
});
check('wrong words are refused', r.status === 403 && r.data.code === 'code_mismatch', r.data);

r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'nobody-here', proof: PROOF, next: 'new-password-1' }
});
check('an unknown name is refused the same way', r.status === 403 && r.data.code === 'code_mismatch', r.data);

r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'mazen', proof: PROOF, next: 'short' }
});
check('a short new password is refused', r.status === 400 && r.data.code === 'password_short', r.data);

r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'mazen', proof: '', next: 'new-password-1' }
});
check('a missing proof is refused', r.status === 403, r.data);

r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'MAZEN', proof: PROOF, next: 'new-password-1' }
});
check('the right words set the new password', r.status === 200 && !!r.data.token, r.data);
const resetToken = r.data.token;

/* ---------- 3. nothing the key is sealed with moved, and the proof is not spent ---------- */
check('the envelope is byte for byte what it was',
  (await h.env.MEDIA.get('rec/env/' + slot + '/1')) === envelopeBefore, null);
check('the history is untouched', (await h.env.MEDIA.get('rec/hist/' + slot)) === historyBefore, null);
check('and the proof is still there for the next reset',
  JSON.parse(await h.env.MEDIA.get('rec/ver/' + slot) || '{}').h === storedDoc.h, null);

/* ---------- 4. who can sign in afterwards ---------- */
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'old-password-1' } });
check('the old password no longer signs in', r.status === 401, r.data);

r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'new-password-1' } });
check('the new one does', r.status === 200 && !!r.data.token, r.data);

r = await call(worker, h, '/api/me', { token: resetToken });
check('the phone that reset is signed in', r.status === 200 && r.data.user.username === 'mazen', r.data);

r = await call(worker, h, '/api/me', { token: firstToken });
check('the session from before the reset is over', r.status === 401, r.data);

r = await call(worker, h, '/api/me', { token: otherToken });
check('and so is the other device', r.status === 401, r.data);

/* the proof is not spent by being right either: a second reset with the same words works, which is
   what a person who mistyped the new password twice needs */
r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'mazen', proof: PROOF, next: 'third-password-1' }
});
check('the words still work for a second reset', r.status === 200 && !!r.data.token, r.data);

/* ---------- 5. sign out other devices ---------- */
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'third-password-1' } });
const deviceA = r.data.token;
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'third-password-1' } });
const deviceB = r.data.token;
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'third-password-1' } });
const deviceC = r.data.token;

r = await call(worker, h, '/api/sessions/revoke-others', { method: 'POST', token: deviceA });
check('sign out other devices answers a new token', r.status === 200 && !!r.data.token, r.data);
check('and says how many it ended', r.data.signedOut >= 2, r.data);
const freshA = r.data.token;

r = await call(worker, h, '/api/me', { token: freshA });
check('the device that asked is still signed in', r.status === 200, r.data);

r = await call(worker, h, '/api/me', { token: deviceB });
check('the second device is told on its next request', r.status === 401, r.data);

r = await call(worker, h, '/api/me', { token: deviceC });
check('and so is the third', r.status === 401, r.data);

r = await call(worker, h, '/api/me', { token: deviceA });
check('the token the asking device held before is replaced', r.status === 401, r.data);

r = await call(worker, h, '/api/sessions/revoke-others', { method: 'POST' });
check('and it needs a session at all', r.status === 401, r.data);

/* a password change while signed in is the ordinary path and still asks for the current one */
r = await call(worker, h, '/api/password', { token: freshA, body: { current: 'wrong', next: 'another-password-1' } });
check('the signed-in change refuses a wrong current password', r.status === 403, r.data);
r = await call(worker, h, '/api/password', { token: freshA, body: { current: 'third-password-1', next: 'another-password-1' } });
check('and takes the right one', r.status === 200, r.data);
r = await call(worker, h, '/api/me', { token: freshA });
check('a password change does not end the session that made it', r.status === 200, r.data);

/* OURS: a slot written by the live worker before this merge holds the proof ITSELF, not the hash.
   A phone that uploaded then must still be able to reset, so that shape is exercised here: the same
   proof, the plain string, and the reset has to accept it. */
await h.env.MEDIA.put('rec/ver/' + slot, PROOF);
r = await call(worker, h, '/v1/recovery/password', {
  body: { username: 'mazen', proof: PROOF, next: 'fourth-password-1' }
});
check('a slot holding the proof itself (the live worker\'s shape) also resets',
  r.status === 200 && !!r.data.token, r.data);
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'fourth-password-1' } });
check('and that password signs in', r.status === 200 && !!r.data.token, r.data);

console.log('');
console.log(pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
