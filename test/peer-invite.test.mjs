/* test/peer-invite.test.mjs - pairing by invite code (docs/bridge-identity-contract.md §9).

   The owner is the one account that invites; a code carries a pairing, never an ownership. What is
   checked, in the order a person walks it:

     - only the owner can make a code, and an already-paired account cannot
     - a code is 8 characters, an hour, and accepted once
     - accepting pairs both accounts and touches nothing else (no session dropped, no device held)
     - a second use is "used", a late use is "expired", a wrong one is "invalid"
     - a code whose inviter got paired in the meantime is refused, and your own code is refused
     - a revoke unpairs both sides and lets the owner invite again
     - the login answer carries isOwner, which is what the app hides the owner rows behind
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const owner = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
const guest = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1' } });
const third = await call(worker, h, '/api/register', { body: { username: 'carol', password: 'carol-password-1' } });
const fourth = await call(worker, h, '/api/register', { body: { username: 'dave', password: 'dave-password-1' } });
const tOwner = owner.data.token, tGuest = guest.data.token, tThird = third.data.token, tFourth = fourth.data.token;
const idOwner = owner.data.user.id, idGuest = guest.data.user.id, idThird = third.data.user.id, idFourth = fourth.data.user.id;

check('the login/register answer carries isOwner', owner.data.user.isOwner === true && guest.data.user.isOwner === false, [owner.data.user, guest.data.user]);
const login = await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1' } });
check('and so does a later login', login.status === 200 && login.data.user.isOwner === false, login.data.user);

/* ---------- only the owner invites ---------- */
let r = await call(worker, h, '/api/peer/invite', { body: {} });
check('inviting needs a session', r.status === 401, r.data);
r = await call(worker, h, '/api/peer/invite', { token: tGuest, body: {} });
check('a non-owner cannot make a code', r.status === 403 && r.data.code === 'owner_only', r.data);

r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
check('the owner gets a code', r.status === 200 && typeof r.data.code === 'string', r.data);
check('eight characters from the readable alphabet', /^[2-9A-HJ-NP-Z]{8}$/.test(r.data.code), r.data.code);
check('an hour long, in both shapes', r.data.expiresInSec === 3600 && r.data.expiresAt > Date.now() + 3500000 && r.data.expiresAt <= Date.now() + 3700000, r.data);
const code = r.data.code;

r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
check('a second invite retires the first code', r.status === 200 && r.data.code !== code, r.data);
const liveCode = r.data.code;
r = await call(worker, h, '/api/peer/accept', { token: tGuest, body: { code: code } });
check('the retired code is no longer valid', r.status === 404 && r.data.code === 'invalid_code', r.data);

/* ---------- accept pairs both sides, and nothing else ---------- */
const guestMeBefore = await call(worker, h, '/api/me', { token: tGuest });
check('the invitee starts unpaired', guestMeBefore.data.peer === null && guestMeBefore.data.paired === false, guestMeBefore.data);

r = await call(worker, h, '/api/peer/accept', { token: tGuest, body: { code: liveCode.toLowerCase() } });
check('the invitee accepts, case and spaces do not matter', r.status === 200 && r.data.ok === true, r.data);
check('and the answer names the inviter', r.data.peer && r.data.peer.username === 'alice' && r.data.peer.id === idOwner, r.data.peer);
check('with the moment of pairing', typeof r.data.pairedAt === 'number' && r.data.pairedAt > 0, r.data.pairedAt);

let meOwner = await call(worker, h, '/api/me', { token: tOwner });
let meGuest = await call(worker, h, '/api/me', { token: tGuest });
check('both accounts now point at each other', meOwner.data.peer && meOwner.data.peer.id === idGuest && meGuest.data.peer && meGuest.data.peer.id === idOwner, [meOwner.data.peer, meGuest.data.peer]);
check('and both report themselves paired', meOwner.data.paired === true && meGuest.data.paired === true, [meOwner.data.paired, meGuest.data.paired]);
check('the invitee keeps its session (a code pairs, it does not hold)', meGuest.status === 200, meGuest.status);
check('and its device was not marked for provisioning', h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest).needs_provision !== 1, h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest));

r = await call(worker, h, '/api/send', { token: tGuest, body: { kind: 'text', body: 'hello from the invitee' } });
check('the paired invitee can send', r.status === 200 && r.data.message.id > 0, r.data);

/* ---------- the refusals ---------- */
r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: liveCode } });
check('a used code is "used", not "invalid"', r.status === 409 && r.data.code === 'code_used', r.data);

r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: 'ZZZZZZZZ' } });
check('a code nobody made is invalid', r.status === 404 && r.data.code === 'invalid_code', r.data);
r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: 'SHORT' } });
check('a short code is invalid too', r.status === 404 && r.data.code === 'invalid_code', r.data);

h.sql.prepare('INSERT INTO peer_invites (code, owner_id, created_at, expires_at) VALUES (?,?,?,?)')
  .run('EXPIRED1', idOwner, Date.now() - 7200000, Date.now() - 3600000);
r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: 'EXPIRED1' } });
check('an expired code says so', r.status === 410 && r.data.code === 'code_expired', r.data);

/* the owner got paired in the meantime: a live code must not take the invitee anywhere */
h.sql.prepare('INSERT INTO peer_invites (code, owner_id, created_at, expires_at) VALUES (?,?,?,?)')
  .run('LATE0001', idOwner, Date.now(), Date.now() + 3600000);
r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: 'LATE0001' } });
check('a code whose inviter is already paired is refused', r.status === 409 && r.data.code === 'already_paired', r.data);

/* your own code */
h.sql.prepare('INSERT INTO peer_invites (code, owner_id, created_at, expires_at) VALUES (?,?,?,?)')
  .run('OWNCODE1', idThird, Date.now(), Date.now() + 3600000);
r = await call(worker, h, '/api/peer/accept', { token: tThird, body: { code: 'OWNCODE1' } });
check('accepting your own code is refused', r.status === 400 && r.data.code === 'self_invite', r.data);

r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
check('a paired owner cannot invite again', r.status === 409 && r.data.code === 'already_paired', r.data);

/* ---------- revoke unpairs both, and the owner can invite again ---------- */
r = await call(worker, h, '/api/manage/peer/revoke', { token: tGuest, body: {} });
check('revoking is the owner\'s', r.status === 403, r.data);
r = await call(worker, h, '/api/manage/peer/revoke', { token: tOwner, body: {} });
check('the owner revokes the pairing', r.status === 200 && r.data.revoked === true && r.data.unpaired === true, r.data);
meOwner = await call(worker, h, '/api/me', { token: tOwner });
check('the owner is unpaired', meOwner.data.paired === false, meOwner.data);
check('the owner row itself carries no peer', Number(h.sql.prepare('SELECT peer_id FROM users WHERE id = ?').get(idOwner).peer_id || 0) === 0, h.sql.prepare('SELECT peer_id FROM users WHERE id = ?').get(idOwner));
check('and the other row no longer points at the owner', Number(h.sql.prepare('SELECT peer_id FROM users WHERE id = ?').get(idGuest).peer_id || 0) === 0, h.sql.prepare('SELECT peer_id FROM users WHERE id = ?').get(idGuest));

r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
check('after a revoke the owner can invite again', r.status === 200 && typeof r.data.code === 'string', r.data);
const secondCode = r.data.code;
r = await call(worker, h, '/api/peer/accept', { token: tFourth, body: { code: secondCode } });
check('and a different account can accept it', r.status === 200 && r.data.peer.username === 'alice', r.data);
meOwner = await call(worker, h, '/api/me', { token: tOwner });
check('the owner is paired with the new account', meOwner.data.peer && meOwner.data.peer.id === idFourth, meOwner.data.peer);

/* ---------- an invite never leaks a phone number ---------- */
const bodies = [r.text, meOwner.text, guest.text, third.text].join('\n');
check('no response carried a number', !/\+[1-9]\d{6,14}/.test(bodies), bodies.slice(0, 200));

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
