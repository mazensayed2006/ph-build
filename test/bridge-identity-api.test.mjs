/* test/bridge-identity-api.test.mjs - the app-facing half of the identity contract.

   The bridge worker owns the link itself (test/bridge-identity.test.mjs). The api worker only reads
   it and can revoke it, so the settings screen has something to show and a button that actually
   closes the chat. These checks cover that half:

     - no session -> 401, nothing linked -> 409 identity_not_linked
     - a linked pair -> the identity body, with the peer from the link chain
     - revoke -> state, not a delete; a second revoke is not an error
     - one account cannot revoke or read another's link
     - the password never appears in a body
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';

/* the bridge's tables: in production these live in Turso and the bridge worker writes them. Here
   they are rows in the same database, which is the one-database case (tests, standby). */
h.sql.exec('CREATE TABLE bridge_accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, e164 TEXT UNIQUE NOT NULL, aci TEXT UNIQUE NOT NULL, pni TEXT UNIQUE NOT NULL, password TEXT NOT NULL, created_at INTEGER NOT NULL)');

const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
const bob = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1' } });
const tA = alice.data.token, tB = bob.data.token;
check('two accounts register', alice.status === 200 && bob.status === 200, [alice.data, bob.data]);

let r = await call(worker, h, '/api/bridge/identity');
check('no session -> 401', r.status === 401, r.data);
check('and the error is the contract shape, not a bare unauthorized', r.data && r.data.error === 'app_session_invalid'
  && r.data.code === 'app_session_invalid' && typeof r.data.message === 'string' && r.data.message.length > 0, r.data);
check('the body has exactly error, code and message', JSON.stringify(Object.keys(r.data).sort()) === '["code","error","message"]', Object.keys(r.data));
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('nothing linked -> 409 identity_not_linked', r.status === 409 && r.data.code === 'identity_not_linked', r.data);
check('with the same three fields as the bridge', JSON.stringify(Object.keys(r.data).sort()) === '["code","error","message"]' && r.data.message.length > 0, r.data);

/* the bridge worker links both accounts and the app pairs the two people */
h.sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (1, '+201005613464', 'aci-a', 'pni-a', 'secret-a', 1)");
h.sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (2, '+201111111111', 'aci-b', 'pni-b', 'secret-b', 1)");
h.sql.exec("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (1, 1, 1, 'active', 1, 'app-bearer')");
h.sql.exec("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (2, 2, 1, 'active', 1, 'app-bearer')");

r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('a linked account reads its identity', r.status === 200 && r.data.link.state === 'active' && r.data.account.e164 === '+201005613464', r.data);
check('and the body says it was not created here', r.data.created === false, r.data.created);

check('the app side is the session user', r.status === 200 && r.data.app.username === 'alice', r.data.app);
check('the identity carries aci, pni and device', r.data.account.aci === 'aci-a' && r.data.account.pni === 'pni-a' && r.data.account.deviceId === 1, r.data.account);
check('the peer is not there yet: the app accounts are not paired', r.data.peer === null && r.data.peerState === 'unpaired', r.data);
/* the number a bridge account would be created on */
r = await call(worker, h, '/api/account/phone', { body: { e164: '+201005613464' } });
check('setting the number needs a session', r.status === 401, r.data);
r = await call(worker, h, '/api/account/phone', { token: tA, body: { e164: '0100' } });
check('a number that is not E164 is refused', r.status === 400, r.data);
r = await call(worker, h, '/api/account/phone', { token: tA, body: { e164: '+201005613464' } });
check('a valid number is stored', r.status === 200 && r.data.phone === '+201005613464', r.data);
r = await call(worker, h, '/api/me', { token: tA });
check('and the app can read it back', r.data.phone === '+201005613464', r.data.phone);

let pair = await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });
check('the owner pairs the two accounts', pair.status === 200, pair.data);
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('now the peer resolves through the link chain', r.status === 200 && r.data.peer && r.data.peer.e164 === '+201111111111' && r.data.peerState === 'ok', r.data);
r = await call(worker, h, '/api/bridge/identity', { token: tB });
check('and the other side resolves back', r.status === 200 && r.data.peer && r.data.peer.e164 === '+201005613464', r.data);

/* one account cannot touch another's link */
r = await call(worker, h, '/api/bridge/identity', { method: 'DELETE', token: tB });
check('bob revokes his own link', r.status === 200 && r.data.revoked === true, r.data);
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check("alice's link is untouched by that", r.status === 200 && r.data.link.state === 'active', r.data);
check('but her peer is gone with bob\'s link, not guessed', r.data.peer === null && r.data.peerState === 'peer_not_linked', r.data);
r = await call(worker, h, '/api/bridge/identity', { token: tB });
check('bob is told his link was revoked', r.status === 409 && r.data.code === 'identity_link_revoked', r.data);
check('and that error is the contract shape too', r.data.error === 'identity_link_revoked' && r.data.message.length > 0, r.data);

const rowsBefore = h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n;
r = await call(worker, h, '/api/bridge/identity', { method: 'DELETE', token: tB });
check('revoking twice is not an error', r.status === 200 && r.data.revoked === false, r.data);
check('the revoked row is still there', h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === rowsBefore, [rowsBefore, h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n]);

/* the peer of the account that is still linked is now nobody, not a guess */
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('a revoked peer stops resolving on the other side too', r.status === 200 && r.data.peer === null && r.data.peerState === 'peer_not_linked', r.data);

/* a numberless account never shows its internal placeholder through this worker either */
h.sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (3, 'app:2:9f3c', 'aci-c', 'pni-c', 'secret-c', 1)");
h.sql.exec("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (2, 3, 1, 'active', 2, 'app-session')");
r = await call(worker, h, '/api/bridge/identity', { token: tB });
check('a numberless account answers e164 null', r.status === 200 && r.data.account.e164 === null, r.data.account);
check('and its internal placeholder never appears', !/app:\d+:/.test(r.text), r.text.slice(0, 200));

/* a store that refuses the read is identity_unavailable, not identity_not_linked: the two mean
   different things and a client branches on the code. Dropped here, last, because the worker's
   schema bootstrap is cached after the first request. */
h.sql.exec('DROP TABLE bridge_links');
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('an unreachable bridge store -> 503 identity_unavailable', r.status === 503 && r.data.code === 'identity_unavailable', r.data);
check('and it is not reported as "nothing linked"', r.data.code !== 'identity_not_linked', r.data);
r = await call(worker, h, '/api/bridge/identity', { method: 'DELETE', token: tA });
check('DELETE says the same thing rather than revoking nothing', r.status === 503 && r.data.code === 'identity_unavailable', r.data);

/* no password ever leaves this route */
const bodies = [r.text, alice.text, bob.text].join('\n');
check('no body carries a bridge password', !bodies.includes('secret-a') && !bodies.includes('secret-b'), bodies.slice(0, 200));

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
