/* test/pair.test.mjs - pairing two accounts, and the refusal that replaced the guess.

   Until this route existed nothing wrote users.peer_id, so peerRow() fell back to "the first other
   account by id" and a message from any unpaired account landed in that stranger's conversation.
   The checks below are the route (owner only, symmetric, refuses to overwrite) and the fallback
   being gone. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';

const owner = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
const bob = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1' } });
const carol = await call(worker, h, '/api/register', { body: { username: 'carol', password: 'carol-password-1' } });
check('three accounts registered', owner.status === 200 && bob.status === 200 && carol.status === 200, [owner.data, bob.data, carol.data]);
check('the first account is the owner', owner.data.user.isOwner === true && bob.data.user.isOwner === false, [owner.data.user, bob.data.user]);
const tA = owner.data.token, tB = bob.data.token, tC = carol.data.token;
const idA = owner.data.user.id, idB = bob.data.user.id, idC = carol.data.user.id;

const before = await call(worker, h, '/api/send', { token: tA, body: { kind: 'text', body: 'nobody to send to' } });
check('an unpaired account refuses to send', before.status === 409 && before.data.code === 'unpaired', before.data);
const thread = await call(worker, h, '/api/thread?since=0&limit=20', { token: tB });
check('and nothing was written into anyone else thread', (thread.data.messages || []).length === 0, thread.data.messages);
check('an unpaired account has no peer at all', (await call(worker, h, '/api/me', { token: tB })).data.peer === null, null);

let r = await call(worker, h, '/api/manage/peer/pair', { token: tB, body: { confirm: 'PAIR', username: 'carol' } });
check('a non-owner cannot pair', r.status === 403, r.data);
r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { username: 'bob' } });
check('pairing needs the confirm word', r.status === 400, r.data);
r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'nobody' } });
check('an unknown account is 404', r.status === 404, r.data);
r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'alice' } });
check('pairing an account with itself is refused', r.status === 400, r.data);
r = await call(worker, h, '/api/manage/peer/pair', { body: { confirm: 'PAIR', username: 'bob' } });
check('pairing without a session is 401', r.status === 401, r.data);

r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });
check('the owner pairs the other account', r.status === 200 && r.data.ok === true, r.data);
check('the answer names both sides and nothing else', JSON.stringify(Object.keys(r.data).sort()) === '["ok","owner","peer"]' && r.data.owner.username === 'alice' && r.data.peer.username === 'bob', r.data);

const meA = await call(worker, h, '/api/me', { token: tA });
const meB = await call(worker, h, '/api/me', { token: tB });
check('the pair is written in both directions', meA.data.peer && meA.data.peer.id === idB && meB.data.peer && meB.data.peer.id === idA, [meA.data.peer, meB.data.peer]);

r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'carol' } });
check('pairing over an existing one is 409', r.status === 409 && r.data.code === 'already-paired', r.data);
r = await call(worker, h, '/api/manage/peer/pair', { token: tC, body: { confirm: 'PAIR', username: 'bob' } });
check('and the other side is protected too', r.status === 409 || r.status === 403, r.data);
const stillB = await call(worker, h, '/api/me', { token: tB });
check('the existing pair survived the refused writes', stillB.data.peer && stillB.data.peer.id === idA, stillB.data.peer);

r = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'carol', force: true } });
check('force overwrites the pairing', r.status === 200 && r.data.peer.username === 'carol', r.data);
const forced = await call(worker, h, '/api/me', { token: tC });
check('and the new side points back', forced.data.peer && forced.data.peer.id === idA, forced.data.peer);
const leftB = await call(worker, h, '/api/me', { token: tB });
check('the account that was dropped no longer has a peer', leftB.data.peer === null || leftB.data.peer.id !== idA, leftB.data.peer);

const sent = await call(worker, h, '/api/send', { token: tA, body: { kind: 'text', body: 'paired hello' } });
check('a paired account sends', sent.status === 200 && sent.data.message.id > 0, sent.data);
const mid = sent.data.message.id;
const got = await call(worker, h, '/api/thread?since=0&limit=20', { token: tC });
check('the paired account reads it', (got.data.messages || []).some(m => m.id === mid && m.body === 'paired hello'), got.data.messages);
const rx = await call(worker, h, '/api/msg/react', { token: tC, body: { id: mid, emoji: '❤' } });
check('and reacts to it', rx.status === 200 && (rx.data.reactions || []).some(x => x.e === '❤' && x.n === 1), rx.data.reactions);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
