/* test/recovery-reset.test.mjs - the two paths a signed-out account has, and the one a signed-in
   account has to end other devices.

   What this suite is for:

     1. /v1/recovery/verify takes the one-way value the 24 words leave, and only from the account
        that owns the row.
     2. /v1/recovery/password replaces the password with the words as the only proof: no session,
        no old password, no envelope opened. Wrong words, an unknown name and a missing verifier
        all answer the same thing; the attempt is counted.
     3. The reset leaves the key material alone: the envelope in KV is byte for byte what it was.
     4. The reset ends every other session and hands this phone a token that works.
     5. /api/sessions/revoke-others ends every session but the caller's, and the caller's new token
        works while the old one does not.

   It runs against the built bundle (node build.mjs first), the way the other suites do. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();
/* one database: bridgeDb falls back to db() with no Turso configured, so the bridge rows this
   suite needs live beside users and sessions, exactly as they do on a standby */
h.sql.exec("CREATE TABLE bridge_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, e164 TEXT UNIQUE NOT NULL, aci TEXT UNIQUE NOT NULL, pni TEXT UNIQUE NOT NULL, password TEXT NOT NULL, created_at INTEGER NOT NULL)");

const E164 = '+201005613464';
const ACI = 'aci-reset-0001';
const BASIC = 'Basic ' + Buffer.from(ACI + ':' + 'service-password-1').toString('base64');

/* ---------- an account, made the way the app makes one ---------- */
let r = await call(worker, h, '/api/register', { body: { username: 'mazen', password: 'old-password-1' } });
check('register answers a session', r.status === 200 && !!r.data.token, r.data);
const userId = r.data.user.id;
const firstToken = r.data.token;

h.sql.prepare('INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (1,?,?,?,?,1)')
  .run(E164, ACI, 'pni-reset-0001', 'service-password-1');
h.sql.prepare("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (?,1,1,'active',1,'app-bearer')")
  .run(userId);

/* a second session, as a second phone would have */
r = await call(worker, h, '/api/login', { body: { username: 'mazen', password: 'old-password-1' } });
check('a second device signs in', r.status === 200 && !!r.data.token, r.data);
const otherToken = r.data.token;

/* ---------- 1. the verifier ---------- */
const PROOF = 'A'.repeat(43);          /* 32 bytes base64url, the shape the phone derives */

r = await call(worker, h, '/v1/recovery/verify', {
  method: 'PUT', body: { e164: E164, aci: ACI, proof: PROOF }
});
check('the verifier is refused with no Basic auth', r.status === 401, r.data);

r = await call(worker, h, '/v1/recovery/verify', {
  method: 'PUT', headers: { authorization: BASIC },
  body: { e164: '+201000000000', aci: ACI, proof: PROOF }
});
check('a verifier for another number is refused', r.status === 403, r.data);

r = await call(worker, h, '/v1/recovery/verify', {
  method: 'PUT', headers: { authorization: BASIC },
  body: { e164: E164, aci: ACI, proof: 'short' }
});
check('a proof of the wrong shape is refused', r.status === 400, r.data);

r = await call(worker, h, '/v1/recovery/verify', {
  method: 'PUT', headers: { authorization: BASIC },
  body: { e164: E164, aci: ACI, proof: PROOF }
});
check('the verifier is stored for the account that owns the row', r.status === 200 && r.data.stored === true, r.data);
const storedVerifier = JSON.parse(await h.env.MEDIA.get('rec/verify/' + E164));
check('and what is stored is not the proof itself', storedVerifier.h && storedVerifier.h !== PROOF && storedVerifier.h.length === 64, storedVerifier);

/* an envelope, so the reset can be shown not to touch it */
r = await call(worker, h, '/v1/recovery/envelope', {
  method: 'PUT', headers: { authorization: BASIC },
  body: { e164: E164, aci: ACI, purpose: 1, suite: 1, envelope: 'c2VhbGVkLWJ5LXRlY29kZQ' }
});
check('an envelope is on file before the reset', r.status === 200, r.data);
const envelopeBefore = await h.env.MEDIA.get('rec/env/' + E164 + '/1');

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

/* ---------- 3. nothing the key is sealed with moved ---------- */
check('the envelope is byte for byte what it was',
  (await h.env.MEDIA.get('rec/env/' + E164 + '/1')) === envelopeBefore, null);
check('the verifier is unchanged too',
  JSON.parse(await h.env.MEDIA.get('rec/verify/' + E164)).h === storedVerifier.h, null);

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

/* the proof is spent by being wrong, not by being right: a second reset with the same words works,
   which is what a person who mistyped the new password twice needs */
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

console.log('');
console.log(pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
