/* test/cycle.test.mjs - pair, talk, revoke, pair again, talk again.

   Revoking a device used to leave both rows pointing at each other, and the code that brings the
   phone back had no way to say who it belongs with - so a re-provisioned phone came back with no
   conversation. The code now carries its issuer and writes the pair on redemption. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';
const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'phone-a' } });
const bob = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b' } });
const carol = await call(worker, h, '/api/register', { body: { username: 'carol', password: 'carol-password-1', deviceId: 'phone-c' } });
const tA = alice.data.token, tB = bob.data.token, tC = carol.data.token;
const idA = alice.data.user.id, idB = bob.data.user.id, idC = carol.data.user.id;

/* 1. the owner pairs himself with bob */
let r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });
check('the owner pairs his own account', r.status === 200 && r.data.peer.id === idB, r.data);
let s = await call(worker, h, '/api/send', { token: tB, body: { kind: 'text', body: 'first message' } });
check('bob sends to the owner', s.status === 200, s.data);

/* 2. the owner may name a pair that is not his own session */
r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', owner: 'bob', username: 'carol', force: true } });
check('the owner can name two accounts that are not his own', r.status === 200 && r.data.owner.id === idB && r.data.peer.id === idC, r.data);
const meB = await call(worker, h, '/api/me', { token: tB });
const meC = await call(worker, h, '/api/me', { token: tC });
check('and both sides point at each other', meB.data.peer && meB.data.peer.id === idC && meC.data.peer && meC.data.peer.id === idB, [meB.data.peer, meC.data.peer]);
const meA = await call(worker, h, '/api/me', { token: tA });
check('naming a pair did not pair the owner with either of them', !(meA.data.peer && meA.data.peer.username === 'carol'), meA.data.peer);
r = await call(worker, h, '/api/manage/peer/pair', { token: tB, body: { confirm: 'PAIR', owner: 'carol', username: 'alice' } });
check('a non-owner cannot name someone else as the first side', r.status === 403 || r.status === 409, r.data);

/* 3. revoke un-pairs both sides, and the phone can come back with a code */
/* the owner's dashboard always has an "other side", paired or not: that is the product's shape,
   and the screens behind it have worked that way from the start */
r = await call(worker, h, '/api/manage/peer/revoke', { token: tA, body: {} });
check('the owner reaches the other side with no pairing at all', r.status === 200 && r.data.revoked === true, r.data);
r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob', force: true } });
check('the owner pairs bob back to himself', r.status === 200 && r.data.peer.id === idB, r.data);
r = await call(worker, h, '/api/manage/peer/revoke', { token: tA, body: {} });
check('revoke answers and says the pair is gone', r.status === 200 && r.data.unpaired === true, r.data);
/* the owner's own screen keeps an "other side" (that is the dashboard's shape); the account that
   was revoked has none, and it is the one that must be refused when it tries to send */
const afterA = await call(worker, h, '/api/me', { token: tA });
const afterB = await call(worker, h, '/api/me', { token: tB });
check('the revoked account has no peer after the revoke', !afterB.data.peer, afterB.data.peer);
check('the owner still sees an other side to manage', !!afterA.data.peer, afterA.data.peer);
const blocked = await call(worker, h, '/api/send', { token: tC, body: { kind: 'text', body: 'after revoke' } });
check('and an unpaired account is refused when it sends', blocked.status === 409 && blocked.data.code === 'unpaired', blocked.data);

/* 4. a new code, and the pairing is written when the phone uses it */
const prov = await call(worker, h, '/api/manage/peer/provision', { token: tA, body: { username: 'bob' } });
check('the owner gets a code for the unpaired account', prov.status === 200 && typeof prov.data.code === 'string' && prov.data.code.length === 8, prov.data);
const login = await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b', code: prov.data.code } });
check('bob comes back with the code', login.status === 200, login.data);
const pairedA = await call(worker, h, '/api/me', { token: tA });
const pairedB = await call(worker, h, '/api/me', { token: login.data.token });
check('the code wrote the pair in both directions', pairedA.data.peer && pairedA.data.peer.id === idB && pairedB.data.peer && pairedB.data.peer.id === idA, [pairedA.data.peer, pairedB.data.peer]);
/* the code was deleted when it was used: once the device is held again, replaying it is refused */
const rev2 = await call(worker, h, '/api/manage/peer/revoke', { token: tA, body: {} });
check('the owner can revoke again', rev2.status === 200, rev2.data);
const replay = await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b', code: prov.data.code } });
check('the burnt code cannot be replayed', replay.status === 403 && replay.data.code === 'provision', replay.data);
const fresh = await call(worker, h, '/api/manage/peer/provision', { token: tA, body: { username: 'bob' } });
const back = await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b', code: fresh.data.code } });
check('a fresh code brings it back again', back.status === 200, back.data);
const talk = await call(worker, h, '/api/send', { token: back.data.token, body: { kind: 'text', body: 'back again' } });
check('and the conversation works again', talk.status === 200, talk.data);
const read = await call(worker, h, '/api/thread?since=0&limit=20', { token: tA });
check('the owner reads it', (read.data.messages || []).some(m => m.body === 'back again'), read.data.messages && read.data.messages.map(m => m.body));

/* 5. the owner can revoke an account that is not his own peer, by name */
const revC = await call(worker, h, '/api/manage/peer/revoke', { token: tA, body: { username: 'carol' } });
check('the owner revokes a named account that is not his peer', revC.status === 200 && revC.data.unpaired === true, revC.data);
const carolAgain = await call(worker, h, '/api/login', { body: { username: 'carol', password: 'carol-password-1', deviceId: 'phone-c' } });
check('and that account is held at the door', carolAgain.status === 403 && carolAgain.data.code === 'provision', carolAgain.data);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
