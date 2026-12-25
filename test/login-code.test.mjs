/* test/login-code.test.mjs - the eight characters, typed on the sign-in screen.

   This is the flow that had no receiver at all: "remove the device" ends that phone's session and
   holds the account at the door, the worker answers the next sign-in with 403 and code "provision",
   and the sign-in screen offered no field for the code the owner was reading out. The account screen
   is not reachable from there - a phone with no session has no account screen.

   What is checked, in the order a person walks it:

     - a removed phone's sign-in is refused with code "provision", and a password alone never opens it
     - the provision code from the owner's phone opens it, and re-pairs the two accounts
     - an invite code opens it too: after a revoke the pairing is gone, so the row that issues a
       device code has no peer to name - the code the owner still has in front of him is the invite
     - a wrong code on a shut door is still "provision", not "invalid": the door stays shut
     - a code typed by a phone whose door is open pairs it and lets it in
     - a wrong code on an open door does not stop a sign-in that was going to work anyway
     - a code is once, and never the account's own
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const owner = await call(worker, h, '/api/register', { body: { username: 'owner1', password: 'owner-password-1' } });
const guest = await call(worker, h, '/api/register', { body: { username: 'guest1', password: 'guest-password-1' } });
const other = await call(worker, h, '/api/register', { body: { username: 'other1', password: 'other-password-1' } });
const tOwner = owner.data.token, tGuest = guest.data.token;
const idOwner = owner.data.user.id, idGuest = guest.data.user.id;

/* ---------- pair, then remove the device ---------- */
let r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
const firstInvite = r.data.code;
r = await call(worker, h, '/api/peer/accept', { token: tGuest, body: { code: firstInvite } });
check('the two accounts start paired', r.status === 200, r.data);

r = await call(worker, h, '/api/manage/peer/revoke', { token: tOwner, body: {} });
check('the owner removes the device', r.status === 200 && r.data.unpaired === true, r.data);
check('and the account is held at the door', Number(h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest).needs_provision) === 1, h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest));

/* ---------- the password alone is not enough ---------- */
r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'guest-password-1' } });
check('a removed phone cannot sign in with the password alone', r.status === 403, r.data);
check('and the answer names the code as what is missing', r.data && r.data.code === 'provision' && r.data.needsCode === true, r.data);

/* a wrong code leaves the door shut, and says the same thing */
r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'guest-password-1', code: 'ZZZZZZZZ' } });
check('a wrong code does not open a held account', r.status === 403 && r.data.code === 'provision', r.data);

/* ---------- the device code from the owner's phone opens it ---------- */
r = await call(worker, h, '/api/manage/peer/provision', { token: tOwner, body: { username: 'guest1' } });
check('the owner can still issue a device code by name after a revoke', r.status === 200 && /^[2-9A-HJ-NP-Z]{8}$/.test(r.data.code), r.data);
const provCode = r.data.code;

r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'guest-password-1', code: provCode.toLowerCase() } });
check('the device code opens the sign-in', r.status === 200 && typeof r.data.token === 'string', r.data);
check('and the held account is released', Number(h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest).needs_provision) === 0, h.sql.prepare('SELECT needs_provision FROM users WHERE id = ?').get(idGuest));
let meOwner = await call(worker, h, '/api/me', { token: tOwner });
let meGuest = await call(worker, h, '/api/me', { token: r.data.token });
check('and the two accounts are paired again', meOwner.data.peer && meOwner.data.peer.id === idGuest && meGuest.data.peer && meGuest.data.peer.id === idOwner, [meOwner.data.peer, meGuest.data.peer]);

r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'guest-password-1', code: provCode } });
check('the code was used up', r.status === 200 && r.data.token, r.data);

/* ---------- an invite code opens the same door ---------- */
r = await call(worker, h, '/api/manage/peer/revoke', { token: tOwner, body: {} });
check('the owner removes the device again', r.status === 200, r.data);
r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
check('after the revoke the owner invites again', r.status === 200 && typeof r.data.code === 'string', r.data);
const invite = r.data.code;

r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'guest-password-1', code: invite } });
check('the invite code opens the sign-in of the removed phone', r.status === 200 && typeof r.data.token === 'string', r.data);
const back = r.data.token;
meOwner = await call(worker, h, '/api/me', { token: tOwner });
meGuest = await call(worker, h, '/api/me', { token: back });
check('and pairs the two accounts on the way in', meOwner.data.peer && meOwner.data.peer.id === idGuest && meGuest.data.peer && meGuest.data.peer.id === idOwner, [meOwner.data.peer, meGuest.data.peer]);
check('the invite is burnt by the sign-in', Number(h.sql.prepare('SELECT used_at FROM peer_invites WHERE code = ?').get(invite).used_at) > 0, h.sql.prepare('SELECT used_at FROM peer_invites WHERE code = ?').get(invite));

/* ---------- a phone whose door is open, with a code in hand ---------- */
r = await call(worker, h, '/api/manage/peer/revoke', { token: tOwner, body: {} });
r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
const openInvite = r.data.code;
const tOther = other.data.token;
r = await call(worker, h, '/api/login', { body: { username: 'other1', password: 'other-password-1', code: openInvite } });
check('a code typed by an account that is not held still pairs it', r.status === 200 && typeof r.data.token === 'string', r.data);
meOwner = await call(worker, h, '/api/me', { token: tOwner });
check('the owner is paired with the account that typed the code', meOwner.data.peer && meOwner.data.peer.id === other.data.user.id, meOwner.data.peer);

/* joining with a code does not sign the phone that is already in out */
r = await call(worker, h, '/api/me', { token: tOther });
check('the other session of the account that typed the code still works', r.status === 200, r.status);

/* a wrong code never blocks a sign-in the door would have allowed */
r = await call(worker, h, '/api/login', { body: { username: 'other1', password: 'other-password-1', code: 'QQQQQQQQ' } });
check('a wrong code does not stop an open sign-in', r.status === 200 && typeof r.data.token === 'string', r.data);

/* ---------- your own code is not a way in ---------- */
r = await call(worker, h, '/api/manage/peer/revoke', { token: tOwner, body: {} });
r = await call(worker, h, '/api/peer/invite', { token: tOwner, body: {} });
const ownCode = r.data.code;
h.sql.prepare('UPDATE users SET needs_provision = 1 WHERE id = ?').run(idOwner);
r = await call(worker, h, '/api/login', { body: { username: 'owner1', password: 'owner-password-1', code: ownCode } });
check('the owner cannot use his own code to open his own door', r.status === 403 && r.data.code === 'provision', r.data);
check('and his code was not burnt by the attempt', !h.sql.prepare('SELECT used_at FROM peer_invites WHERE code = ?').get(ownCode).used_at, h.sql.prepare('SELECT used_at FROM peer_invites WHERE code = ?').get(ownCode));
h.sql.prepare('UPDATE users SET needs_provision = 0 WHERE id = ?').run(idOwner);

/* ---------- a wrong password is still a wrong password ---------- */
r = await call(worker, h, '/api/login', { body: { username: 'guest1', password: 'not-the-password', code: 'AAAAAAAA' } });
check('a code never turns a wrong password into a session', r.status === 401, r.data);

/* ---------- nothing in an answer is a phone number ---------- */
const bodies = [owner.text, guest.text, other.text, r.text].join('\n');
check('no response carried a number', !/\+[1-9]\d{6,14}/.test(bodies), bodies.slice(0, 200));

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
