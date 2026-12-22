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
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('nothing linked -> 409 identity_not_linked', r.status === 409 && r.data.code === 'identity_not_linked', r.data);

/* the bridge worker links both accounts and the app pairs the two people */
h.sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (1, '+201005613464', 'aci-a', 'pni-a', 'secret-a', 1)");
h.sql.exec("INSERT INTO bridge_accounts (id, e164, aci, pni, password, created_at) VALUES (2, '+201111111111', 'aci-b', 'pni-b', 'secret-b', 1)");
h.sql.exec("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (1, 1, 1, 'active', 1, 'app-bearer')");
h.sql.exec("INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via) VALUES (2, 2, 1, 'active', 1, 'app-bearer')");

r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('a linked account reads its identity', r.status === 200 && r.data.link.state === 'active' && r.data.account.e164 === '+201005613464', r.data);
check('the app side is the session user', r.status === 200 && r.data.app.username === 'alice', r.data.app);
check('the identity carries aci, pni and device', r.data.account.aci === 'aci-a' && r.data.account.pni === 'pni-a' && r.data.account.deviceId === 1, r.data.account);
check('the peer is not there yet: the app accounts are not paired', r.data.peer === null && r.data.peerState === 'unpaired', r.data);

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

const rowsBefore = h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n;
r = await call(worker, h, '/api/bridge/identity', { method: 'DELETE', token: tB });
check('revoking twice is not an error', r.status === 200 && r.data.revoked === false, r.data);
check('the revoked row is still there', h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === rowsBefore, [rowsBefore, h.sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n]);

/* the peer of the account that is still linked is now nobody, not a guess */
r = await call(worker, h, '/api/bridge/identity', { token: tA });
check('a revoked peer stops resolving on the other side too', r.status === 200 && r.data.peer === null && r.data.peerState === 'peer_not_linked', r.data);

/* no password ever leaves this route */
const bodies = [r.text, alice.text, bob.text].join('\n');
check('no body carries a bridge password', !bodies.includes('secret-a') && !bodies.includes('secret-b'), bodies.slice(0, 200));

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
