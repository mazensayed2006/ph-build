/* test/bridge-identity.test.mjs - the server-proven link between an app account and a bridge
   account (docs/bridge-identity-contract.md), exercised against the real src/bridge.js.

   The bridge worker talks to Turso over the Hrana HTTP pipeline, so the test stands a shim in
   front of global fetch that runs the same pipeline on an in-memory SQLite database. That keeps
   the worker's own SQL - the joins, the partial unique indexes, the revoke updates - under test
   instead of a rewrite of it.

   What is checked, in the order a real pair of phones goes through it:
     - no bearer / bad bearer / no link yet answer with the contract's own codes
     - a link needs both proofs: the app session AND the bridge account's password
     - a stranger's bearer cannot read, create or revoke someone else's link
     - whoami's peer comes from the link chain, and from nothing else
     - the send guard refuses a destination that is not this account's peer
     - a revoke is state, not a delete, and it closes the peer on both sides
     - a re-registration revokes the link its new password invalidates
     - the password never appears in any response body
*/
import { DatabaseSync } from 'node:sqlite';
import { installHranaShim, statementsOf as splitStatements } from './hrana-shim.mjs';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const ROOT = path.resolve(new URL('..', import.meta.url).pathname);

/* ---------- the database the worker will see ---------- */
const sql = new DatabaseSync(':memory:');

/* the bridge's own tables, from the schema the deploy applies */
for (const s of splitStatements(path.join(ROOT, 'schema-bridge.sql'))) sql.exec(s);

/* The app's tables are a *different* database on purpose: users and sessions live in D1, and the
   bridge's bridge_* tables live in Turso. Two in-memory databases make a read from the wrong store
   fail loudly instead of quietly finding the row. */
const appSql = new DatabaseSync(':memory:');
appSql.exec('CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL, peer_id INTEGER, sess_after INTEGER, phone TEXT)');
appSql.exec('CREATE TABLE sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)');

/* the D1 binding's shape, as the worker sees it: prepare().bind().all() / .run() */
const appDB = {
  prepare(sqlText) {
    return {
      bind() {
        const args = Array.prototype.slice.call(arguments);
        return {
          all: async () => ({ results: appSql.prepare(sqlText).all(...args), meta: {} }),
          first: async () => { const rows = appSql.prepare(sqlText).all(...args); return rows.length ? rows[0] : null; },
          run: async () => { const r = appSql.prepare(sqlText).run(...args); return { results: [], meta: { changes: Number(r.changes) } }; }
        };
      }
    };
  }
};

/* ---------- the Hrana shim (shared with the bootstrap suite) ---------- */
const restoreFetch = installHranaShim(sql);

const worker = (await import(pathToFileURL(path.join(ROOT, 'src/bridge.js')).href)).default;

/* ---------- the worker's env and a call helper ---------- */
const env = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: appDB };
const seen = [];

async function call(method, pathname, opts) {
  opts = opts || {};
  const headers = {};
  if (opts.bearer) headers.authorization = 'Bearer ' + opts.bearer;
  if (opts.basic) headers.authorization = 'Basic ' + Buffer.from(opts.basic).toString('base64');
  if (opts.body) headers['content-type'] = 'application/json';
  const req = new Request('https://bridge.local' + pathname, {
    method: method,
    headers: headers,
    body: opts.body ? JSON.stringify(opts.body) : undefined
  });
  const res = await worker.fetch(req, opts.env || env, {});
  const text = await res.text();
  seen.push(text);
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (e) { data = null; }
  return { status: res.status, data: data, text: text };
}

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

/* ---------- the people and their numbers ---------- */
const A = { e164: '+201005613464', password: 'pw-owner-9f2c' };
const B = { e164: '+201111111111', password: 'pw-peer-4a71' };
const C = { e164: '+201222222222', password: 'pw-stranger-77bd' };

async function register(who) {
  const r = await call('POST', '/v1/registration', {
    basic: who.e164 + ':' + who.password,
    body: {
      sessionId: crypto.randomUUID(),
      accountAttributes: { registrationId: 1111, pniRegistrationId: 2222, fetchesMessages: true },
      aciIdentityKey: 'aci-key-' + who.e164,
      pniIdentityKey: 'pni-key-' + who.e164
    }
  });
  return r;
}

const regA = await register(A);
const regB = await register(B);
const regC = await register(C);
check('three bridge accounts register', regA.status === 200 && regB.status === 200 && regC.status === 200, [regA.data, regB.data, regC.data]);

/* The app's own setup finishes with no SMS step: BridgeOnboarding.kt:82 calls
   RegistrationRepository.registerAccount(context, null, registrationData), so the request carries
   neither a sessionId nor a recoveryPassword. The ported client used to refuse that before sending;
   this proves the server side never wanted it. */
const N = { e164: '+201444444444', password: 'pw-nosession-2b6e' };
const regN = await call('POST', '/v1/registration', {
  basic: N.e164 + ':' + N.password,
  body: {
    accountAttributes: { registrationId: 3333, pniRegistrationId: 4444, fetchesMessages: true },
    aciIdentityKey: 'aci-key-' + N.e164,
    pniIdentityKey: 'pni-key-' + N.e164
  }
});
check('registration with no session id and no recovery password succeeds', regN.status === 200, regN.data);
check('and it created the account', sql.prepare('SELECT count(*) AS n FROM bridge_accounts WHERE e164 = ?').get(N.e164).n === 1, regN.data);
check('with its device row', sql.prepare('SELECT count(*) AS n FROM bridge_devices WHERE account_id = (SELECT id FROM bridge_accounts WHERE e164 = ?)').get(N.e164).n === 1, regN.data);
check('and an aci the client never had to supply', !!regN.data && typeof regN.data.uuid === 'string' && regN.data.uuid.length > 10, regN.data);

/* ---------- app accounts, and the bearer the app holds ---------- */
const t0 = Date.now();
appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?,?,?,?,?,?)').run(1, 'mazen', 'Mazen', 's', 'h', t0);
appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?,?,?,?,?,?)').run(2, 'peer', 'Peer', 's', 'h', t0);
appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?,?,?,?,?,?)').run(3, 'stranger', 'Stranger', 's', 'h', t0);
function giveSession(token, userId) {
  appSql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)').run(token, userId, t0, Date.now() + 86400000);
}
giveSession('tok-owner-aaaaaaaaaaaa', 1);
giveSession('tok-peer-bbbbbbbbbbbb', 2);
giveSession('tok-stranger-cccccc', 3);
const OWNER = 'tok-owner-aaaaaaaaaaaa', PEER = 'tok-peer-bbbbbbbbbbbb', STRANGER = 'tok-stranger-cccccc';

/* ---------- 1. the bearer is the first proof ---------- */
let r = await call('GET', '/v1/identity/session');
check('no bearer -> 401 app_session_invalid', r.status === 401 && r.data.code === 'app_session_invalid', r.data);
r = await call('GET', '/v1/identity/session', { bearer: 'tok-nobody-at-all-000' });
check('a token the server never issued -> 401', r.status === 401 && r.data.code === 'app_session_invalid', r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('a valid bearer with no link -> 409 identity_not_linked', r.status === 409 && r.data.code === 'identity_not_linked', r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER, env: { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim' } });
check('without the app database the bridge says 503, not 401 and not a link', r.status === 503 && r.data.code === 'identity_unavailable', r.data);

/* ---------- 2. whoami does not guess before any link exists ---------- */
r = await call('GET', '/v1/accounts/whoami', { basic: A.e164 + ':' + A.password });
check('whoami on an unlinked account names no peer', r.status === 200 && r.data.peer === null && r.data.link.state === 'none', r.data);
check('whoami still answers the Signal contract', r.status === 200 && r.data.uuid === regA.data.uuid && r.data.number === A.e164, r.data);
const peerBeforeLink = r.data.peer;

/* ---------- 3. a link needs the second proof ---------- */
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164, password: 'wrong-password' } });
check('a wrong bridge password -> 403 identity_proof_invalid', r.status === 403 && r.data.code === 'identity_proof_invalid', r.data);
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: '+201999999999', password: 'whatever' } });
check('an unknown number -> 404 bridge_account_unknown', r.status === 404 && r.data.code === 'bridge_account_unknown', r.data);
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: 'not-a-number', password: 'x' } });
check('a malformed proof -> 400 bad_body', r.status === 400 && r.data.code === 'bad_body', r.data);
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164 } });
check('half a proof is not a proof -> 400', r.status === 400 && r.data.code === 'bad_body', r.data);
check('and none of that wrote a link', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === 0, sql.prepare('SELECT count(*) AS n FROM bridge_links').get());

r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164, password: A.password } });
check('both proofs -> 200 and an active link', r.status === 200 && r.data.link.state === 'active' && r.data.account.e164 === A.e164, r.data);
check('the identity is the registered account', r.status === 200 && r.data.account.aci === regA.data.uuid && r.data.account.pni === regA.data.pni && r.data.account.deviceId === 1, r.data.account);
check('and the app side is the bearer user', r.status === 200 && r.data.app.id === 1 && r.data.app.username === 'mazen', r.data.app);
check('no peer yet: the app account is not paired', r.data.peer === null && r.data.peerState === 'unpaired', r.data);
const ownerLinkId = r.data.link.id;

r = await call('POST', '/v1/identity/session', { bearer: OWNER });
check('a bare bearer resumes the same link', r.status === 200 && r.data.link.id === ownerLinkId, r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('GET reads the same link back', r.status === 200 && r.data.link.id === ownerLinkId && r.data.link.state === 'active', r.data);

/* ---------- 4. a stranger cannot take, read or drop that link ---------- */
r = await call('POST', '/v1/identity/session', { bearer: STRANGER, body: { e164: A.e164, password: A.password } });
check('another app account cannot claim a linked bridge account', r.status === 409 && r.data.code === 'identity_link_conflict', r.data);
r = await call('GET', '/v1/identity/session', { bearer: STRANGER });
check('and cannot read it', r.status === 409 && r.data.code === 'identity_not_linked', r.data);
r = await call('DELETE', '/v1/identity/session', { bearer: STRANGER });
check('and cannot revoke it', r.status === 200 && r.data.revoked === false, r.data);
const stillThere = sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE user_id = 1 AND state = 'active'").get().n;
check('the owner link survived all three', stillThere === 1, stillThere);
r = await call('POST', '/v1/identity/session', { bearer: STRANGER, body: { e164: A.e164, password: A.password } });
check('a second proof on the same account does not overwrite the first', r.status === 409, r.data);

/* ---------- 5. both sides link, then whoami names the peer ---------- */
r = await call('POST', '/v1/identity/session', { bearer: PEER, body: { e164: B.e164, password: B.password } });
check('the peer links its own account', r.status === 200 && r.data.link.state === 'active', r.data);
appSql.prepare('UPDATE users SET peer_id = 2 WHERE id = 1').run();
appSql.prepare('UPDATE users SET peer_id = 1 WHERE id = 2').run();

r = await call('GET', '/v1/accounts/whoami', { basic: A.e164 + ':' + A.password });
check('whoami now names the linked peer', r.status === 200 && r.data.peer === B.e164 && r.data.peerState === 'ok', r.data);
check('and says the link is active', r.data.link.state === 'active' && r.data.link.appUserId === 1, r.data.link);
const peerAfterLink = r.data.peer;
check('the peer changed from the old guess to the link', peerBeforeLink === null && peerAfterLink === B.e164, [peerBeforeLink, peerAfterLink]);
r = await call('GET', '/v1/accounts/whoami', { basic: B.e164 + ':' + B.password });
check('and the other side names it back', r.status === 200 && r.data.peer === A.e164, r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('the identity body carries the peer too', r.status === 200 && r.data.peer && r.data.peer.e164 === B.e164 && r.data.peer.appUserId === 2 && r.data.peerState === 'ok', r.data);

/* ---------- 6. the send guard ---------- */
const destA = encodeURIComponent(A.e164), destB = encodeURIComponent(B.e164), destC = encodeURIComponent(C.e164);
const msg = { messages: [{ destinationDeviceId: 1, type: 1, content: Buffer.from('hello').toString('base64') }], timestamp: Date.now() };
r = await call('PUT', '/v1/messages/' + destB, { basic: A.e164 + ':' + A.password, body: msg });
check('a linked account sends to its peer', r.status === 200, r.data);
r = await call('PUT', '/v1/messages/' + destC, { basic: A.e164 + ':' + A.password, body: msg });
check('and is refused for anyone else', r.status === 403 && r.data.code === 'peer_not_authorized', r.data);
r = await call('PUT', '/v1/messages/' + destA, { basic: C.e164 + ':' + C.password, body: msg });
check('a stranger cannot write into a linked account', r.status === 403 && r.data.code === 'peer_not_authorized', r.data);
const leaked = sql.prepare('SELECT count(*) AS n FROM bridge_envelopes WHERE destination_account = (SELECT id FROM bridge_accounts WHERE e164 = ?)').get(B.e164).n;
check('nothing was queued by the refused sends', leaked === 1, leaked);

/* ---------- 7. revoke: state, not a delete ---------- */
const rowsBefore = sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n;
r = await call('DELETE', '/v1/identity/session', { bearer: OWNER });
check('revoke answers ok', r.status === 200 && r.data.ok === true && r.data.revoked === true, r.data);
check('and reports the link revoked', r.data.link && r.data.link.state === 'revoked' && r.data.link.revokedAt > 0, r.data.link);
check('the row was not deleted', sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n === rowsBefore, [rowsBefore, sql.prepare('SELECT count(*) AS n FROM bridge_links').get().n]);
r = await call('DELETE', '/v1/identity/session', { bearer: OWNER });
check('revoking twice is not an error', r.status === 200 && r.data.revoked === false, r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('after a revoke the identity route says so', r.status === 409 && r.data.code === 'identity_link_revoked', r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: A.e164 + ':' + A.password });
check('whoami on the revoked account names no peer', r.status === 200 && r.data.peer === null && r.data.link.state === 'revoked', r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: B.e164 + ':' + B.password });
check('and the other side loses it too', r.status === 200 && r.data.peer === null && r.data.peerState === 'peer_not_linked', r.data);
r = await call('PUT', '/v1/messages/' + destB, { basic: A.e164 + ':' + A.password, body: msg });
check('a revoked account cannot keep sending as if linked', r.status === 403, r.data);
const accRow = sql.prepare('SELECT user_id FROM bridge_accounts WHERE e164 = ?').get(A.e164);
check('the bridge account itself is untouched (its mirror row stays for a human)', Number(accRow.user_id) === 1, accRow);

/* ---------- 8. re-link with the proof, then a re-registration closes it again ---------- */
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164, password: A.password } });
check('the proof re-links a revoked account', r.status === 200 && r.data.link.state === 'active' && r.data.peer && r.data.peer.e164 === B.e164, r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: A.e164 + ':' + A.password });
check('and the peer is back', r.data.peer === B.e164, r.data);

A.password = 'pw-owner-new-3d90';
const reReg = await register(A);
check('a re-registration succeeds', reReg.status === 200 && reReg.data.reregistration === true, reReg.data);
r = await call('GET', '/v1/accounts/whoami', { basic: A.e164 + ':' + A.password });
check('a re-registration revokes the link it invalidates', r.status === 200 && r.data.link.state === 'revoked' && r.data.peer === null, r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('the app is told to link again', r.status === 409 && r.data.code === 'identity_link_revoked', r.data);
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164, password: 'pw-owner-9f2c' } });
check('the old password no longer links anything', r.status === 403 && r.data.code === 'identity_proof_invalid', r.data);
r = await call('POST', '/v1/identity/session', { bearer: OWNER, body: { e164: A.e164, password: A.password } });
check('the new password does', r.status === 200 && r.data.link.state === 'active', r.data);

/* keys go up the normal route, so the last check can prove the identity routes never touched them */
r = await call('PUT', '/v2/keys?identity=aci', { basic: A.e164 + ':' + A.password, body: {
  signedPreKey: { keyId: 7, publicKey: 'c2lnbmVk', signature: 'c2ln' },
  preKeys: [{ keyId: 100, publicKey: 'cGsx' }, { keyId: 101, publicKey: 'cGsy' }]
} });
check('a linked account still uploads its own prekeys', r.status === 200, r.data);

/* ---------- 9. a signed session with no row still works when SESSION_KEY is bound ---------- */
const enc = new TextEncoder();
const b64u = (b) => Buffer.from(b).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
async function mint(key, uid) {
  const raw = await crypto.subtle.digest('SHA-256', enc.encode('ph-session:' + key));
  const k = await crypto.subtle.importKey('raw', raw, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const body = b64u(enc.encode(JSON.stringify({ u: uid, e: Date.now() + 86400000, i: Date.now() })));
  const sig = await crypto.subtle.sign('HMAC', k, enc.encode(body));
  return body + '.' + b64u(new Uint8Array(sig));
}
appSql.prepare("DELETE FROM sessions WHERE token = ?").run(OWNER);
r = await call('GET', '/v1/identity/session', { bearer: OWNER });
check('with no row and no key the bearer is refused', r.status === 401, r.data);
const signed = await mint('test-session-key', 1);
r = await call('GET', '/v1/identity/session', { bearer: signed, env: Object.assign({}, env, { SESSION_KEY: 'test-session-key' }) });
check('a signed token is accepted by its signature', r.status === 200 && r.data.app.id === 1, r.data);
r = await call('GET', '/v1/identity/session', { bearer: signed });
check('and refused when the key is not bound', r.status === 401, r.data);


/* ---------- 12. the session is the identity: creation with no number at all ---------- */
function addUser(id, username, token) {
  appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?,?,?,?,?,?)').run(id, username, username, 's', 'h', t0);
  appSql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)').run(token, id, t0, Date.now() + 86400000);
  return token;
}
const NEWBIE = addUser(4, 'newbie', 'tok-newbie-dddddddddd');
const PARTNER = addUser(5, 'partner', 'tok-partner-eeeeeeeee');
const OWN_PW = addUser(7, 'ownpw', 'tok-ownpw-gggggggggg');

/* registration, presented with the ACI when the account has no number */
function registerKeys(who, password, tag) {
  return call('POST', '/v1/registration', {
    basic: who + ':' + password,
    body: {
      sessionId: crypto.randomUUID(),
      accountAttributes: { registrationId: 777, pniRegistrationId: 888, fetchesMessages: true },
      aciIdentityKey: 'aci-' + tag, pniIdentityKey: 'pni-' + tag
    }
  });
}

r = await call('POST', '/v1/identity/session', { bearer: NEWBIE });
check('a user with no number at all still gets an account', r.status === 200 && r.data.created === true && r.data.link.state === 'active', r.data);
check('and no number is invented for it', r.data.account.e164 === null, r.data.account);
check('the identity is the aci and the pni', !!r.data.account.aci && !!r.data.account.pni, r.data.account);
check('with the password the native client will need, once', typeof r.data.account.password === 'string' && r.data.account.password.length >= 32, r.data.account);
check('and no peer yet', r.data.peer === null && r.data.peerState === 'unpaired', r.data);
const mintedPw = r.data.account.password, mintedAci = r.data.account.aci;

r = await call('POST', '/v1/identity/session', { bearer: NEWBIE });
check('the second call resumes the same account, it does not create another', r.status === 200 && r.data.created === false && r.data.account.aci === mintedAci, r.data);
check('and the password is not handed out again', r.data.account.password === undefined, r.data.account);
check('there is exactly one link for it', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE user_id = 4 AND state = 'active'").get().n === 1);

/* the account exists, but it has no device yet: the client uploads its identity keys with the
   registration it already knows, presenting its ACI because there is no number to present */
r = await call('GET', '/v1/accounts/whoami', { basic: mintedAci + ':' + mintedPw });
check('whoami refuses until the device exists', r.status === 401, r.status);

r = await registerKeys(mintedAci, mintedPw, 'newbie');
check('registration by ACI completes the setup', r.status === 200 && r.data.reregistration === true, r.data);
check('and creates the device row', sql.prepare("SELECT count(*) AS n FROM bridge_devices WHERE account_id = (SELECT id FROM bridge_accounts WHERE aci = ?)").get(mintedAci).n === 1);
r = await call('GET', '/v1/accounts/whoami', { basic: mintedAci + ':' + mintedPw });
check('whoami answers with number null, not a placeholder', r.status === 200 && r.data.uuid === mintedAci && r.data.number === null, r.data);
check('and the link survived the setup registration', r.data.link.state === 'active', r.data.link);

/* the other side, also with no number, and the peer resolved from the links alone */
r = await call('POST', '/v1/identity/session', { bearer: PARTNER });
check('the other user gets its own account', r.status === 200 && r.data.created === true && r.data.account.aci !== mintedAci, r.data);
const partnerAci = r.data.account.aci, partnerPw = r.data.account.password;
check('two creations are two accounts', sql.prepare("SELECT count(*) AS n FROM bridge_accounts WHERE aci IN (?,?)").get(mintedAci, partnerAci).n === 2);
check('a second app account cannot take an account that already exists', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE user_id = 5 AND account_id = (SELECT id FROM bridge_accounts WHERE aci = ?)").get(mintedAci).n === 0);

r = await registerKeys(partnerAci, partnerPw, 'partner');
check('the partner completes its setup too', r.status === 200, r.data);

appSql.prepare('UPDATE users SET peer_id = 5 WHERE id = 4').run();
appSql.prepare('UPDATE users SET peer_id = 4 WHERE id = 5').run();

r = await call('GET', '/v1/identity/session', { bearer: NEWBIE });
check('the peer now resolves with no number on either side', r.status === 200 && r.data.peer && r.data.peer.aci === partnerAci && r.data.peer.e164 === null && r.data.peerState === 'ok', r.data);
r = await call('GET', '/v1/identity/session', { bearer: PARTNER });
check('and back the other way', r.status === 200 && r.data.peer && r.data.peer.aci === mintedAci && r.data.peer.e164 === null, r.data);

r = await call('GET', '/v1/accounts/whoami', { basic: mintedAci + ':' + mintedPw });
check('whoami names the peer by ACI when there is no number', r.status === 200 && r.data.peer === null && r.data.peerAci === partnerAci && r.data.peerState === 'ok', r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: partnerAci + ':' + partnerPw });
check('and the same on the other side', r.status === 200 && r.data.number === null && r.data.peerAci === mintedAci, r.data);

/* the send guard still works with no numbers: the destination is resolved by ACI */
const destAci = encodeURIComponent(partnerAci);
const msgNoNumber = { messages: [{ destinationDeviceId: 1, type: 1, content: Buffer.from('hello').toString('base64') }], timestamp: Date.now() };
r = await call('PUT', '/v1/messages/' + destAci, { basic: mintedAci + ':' + mintedPw, body: msgNoNumber });
check('a numberless account sends to its peer by ACI', r.status === 200, r.data);

/* a client that brings its own password gets nothing back */
r = await call('POST', '/v1/identity/session', { bearer: OWN_PW, body: { password: 'client-generated-secret' } });
check('a client-supplied password creates the account too', r.status === 200 && r.data.created === true, r.data);
check('and nothing secret comes back', r.data.account.password === undefined, r.data.account);
const ownAci = r.data.account.aci, ownPni = r.data.account.pni;
r = await registerKeys(ownAci, 'client-generated-secret', 'own');
check('the setup registration takes the client password', r.status === 200, r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: ownAci + ':client-generated-secret' });
check('the client-supplied password is the one that works', r.status === 200 && r.data.uuid === ownAci, r.data);

/* a revoke is kept: the account comes back, it is not thrown away and it is not replaced */
r = await call('DELETE', '/v1/identity/session', { bearer: OWN_PW });
check('revoking works on a numberless account', r.status === 200 && r.data.revoked === true, r.data);
r = await call('GET', '/v1/identity/session', { bearer: OWN_PW });
check('and the read says so', r.status === 409 && r.data.code === 'identity_link_revoked', r.data);

r = await call('POST', '/v1/identity/session', { bearer: OWN_PW });
check('a bare POST after a revoke re-opens the same account', r.status === 200 && r.data.created === false, r.data);
check('same aci, same pni', r.data.account.aci === ownAci && r.data.account.pni === ownPni, r.data.account);
check('the link is active again', r.data.link.state === 'active', r.data.link);
check('and no password is handed out on a relink', r.data.account.password === undefined, r.data.account);
check('the revoked row is still there as history', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE account_id = (SELECT id FROM bridge_accounts WHERE aci = ?) AND state = 'revoked'").get(ownAci).n === 1);
check('and exactly one active link now', sql.prepare("SELECT count(*) AS n FROM bridge_links WHERE account_id = (SELECT id FROM bridge_accounts WHERE aci = ?) AND state = 'active'").get(ownAci).n === 1);
check('there is still only one account for it', sql.prepare('SELECT count(*) AS n FROM bridge_accounts WHERE aci = ?').get(ownAci).n === 1);
r = await call('GET', '/v1/identity/session', { bearer: OWN_PW });
check('the read answers again after the relink', r.status === 200 && r.data.link.state === 'active' && r.data.account.aci === ownAci, r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: ownAci + ':client-generated-secret' });
check('and whoami still knows the account', r.status === 200 && r.data.uuid === ownAci, r.data);

/* a different app account still starts from nothing */
const STRANGER2 = addUser(11, 'stranger2', 'tok-stranger2-kkkkkkkkk');
r = await call('POST', '/v1/identity/session', { bearer: STRANGER2 });
check('an app account with no history still gets a new account', r.status === 200 && r.data.created === true && r.data.account.aci !== ownAci, r.data);

/* ---------- 14. a revoke does not lose the conversation ---------- */
const queued = { messages: [{ destinationDeviceId: 1, type: 1, content: Buffer.from('before the revoke').toString('base64') }], timestamp: Date.now() };
r = await call('PUT', '/v1/messages/' + encodeURIComponent(mintedAci), { basic: partnerAci + ':' + partnerPw, body: queued });
check('the partner queues a message for the newbie', r.status === 200, r.data);

r = await call('DELETE', '/v1/identity/session', { bearer: NEWBIE });
check('the newbie revokes', r.status === 200 && r.data.revoked === true, r.data);
r = await call('POST', '/v1/identity/session', { bearer: NEWBIE });
check('and comes straight back to the same account', r.status === 200 && r.data.account.aci === mintedAci && r.data.created === false, r.data);
r = await call('GET', '/v1/queue?timeout=0', { basic: mintedAci + ':' + mintedPw });
check('the message queued before the revoke is still there after it', r.status === 200 && r.data && r.data.id > 0, r.data);

/* ---------- 10. the password is never in a response ---------- */
const bodies = seen.join('\n');
check('no response ever carried a bridge password', !bodies.includes('pw-owner-9f2c') && !bodies.includes('pw-peer-4a71') && !bodies.includes('pw-owner-new-3d90') && !bodies.includes('pw-replaced-51ab'), bodies.slice(0, 300));
const mintedHits = bodies.match(/"password":"([0-9a-f]{32})"/g) || [];
check('a password only ever leaves the server on a creation that asked it to mint one', mintedHits.length === 3 && (bodies.match(/"password":/g) || []).length === mintedHits.length, [mintedHits.length, (bodies.match(/"password":/g) || []).length]);
check('the internal account placeholder never appears in any response', !/app:\d+:/.test(bodies), (bodies.match(/app:\d+:[0-9a-f]+/g) || []).slice(0, 3));
check('a resume never carries a password', !/"password"/.test((await call('POST', '/v1/identity/session', { bearer: NEWBIE })).text));
check('a read never carries a password', !/"password"/.test((await call('GET', '/v1/identity/session', { bearer: NEWBIE })).text));
check('whoami never carries a password', !/"password"/.test((await call('GET', '/v1/accounts/whoami', { basic: mintedAci + ':' + mintedPw })).text));

/* ---------- 11. the device and key tables are untouched by every route above ---------- */
/* a literal here went stale the moment a fourth person registered: the shape is what matters */
const devCount = sql.prepare('SELECT count(*) AS n FROM bridge_devices').get().n;
const accCount = sql.prepare('SELECT count(*) AS n FROM bridge_accounts').get().n;
const devDupes = sql.prepare('SELECT count(*) AS n FROM (SELECT account_id FROM bridge_devices GROUP BY account_id HAVING count(*) > 1) x').get().n;
const devOrphans = sql.prepare('SELECT count(*) AS n FROM bridge_devices d WHERE NOT EXISTS (SELECT 1 FROM bridge_accounts a WHERE a.id = d.account_id)').get().n;
/* an account created by the identity path has no number and no device until it registers; one with a
   real number always does */
const numberNoDevice = sql.prepare("SELECT count(*) AS n FROM bridge_accounts a WHERE a.e164 NOT LIKE 'app:%' AND NOT EXISTS (SELECT 1 FROM bridge_devices d WHERE d.account_id = a.id)").get().n;
check('every account that registered has its one device', devCount > 0 && devDupes === 0 && devOrphans === 0 && numberNoDevice === 0, [devCount, accCount, devDupes, devOrphans, numberNoDevice]);
check('and the prekeys uploaded after the re-link are still there', sql.prepare('SELECT count(*) AS n FROM bridge_prekeys').get().n === 3, sql.prepare('SELECT count(*) AS n FROM bridge_prekeys').get());


/* ---------- 16. a phone that lost its password sets a new one on its own link ----------
   The case that closed the chat for good: a reinstall wipes the store the password lived in while the
   link stays on the server, so the link is active and every registration needs a password nobody has.
   The bearer owns the link, so the bearer may replace the credential - and nothing else moves. This
   runs on its own account so nothing above it is disturbed. */
const D = { e164: '+201333333333', password: 'pw-lost-4c19' };
const regD = await register(D);
check('an account for the lost-password case registers', regD.status === 200, regD.data);
appSql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?,?,?,?,?,?)').run(40, 'forgetful', 'Forgetful', 's', 'h', t0);
giveSession('tok-forgetful-dddddd', 40);
const FORGETFUL = 'tok-forgetful-dddddd';

r = await call('POST', '/v1/identity/session', { bearer: FORGETFUL, body: { e164: D.e164, password: D.password } });
check('its link is made with the password it had', r.status === 200 && r.data.link.state === 'active', r.data);
const lostLinkId = r.data.link.id;
const beforeReplace = sql.prepare('SELECT id, aci, pni, password FROM bridge_accounts WHERE e164 = ?').get(D.e164);

r = await call('POST', '/v1/identity/session', { bearer: FORGETFUL, body: { password: 'pw-wrong-0000' } });
check('a wrong password on a live link is still a refusal', r.status === 403 && r.data.code === 'identity_proof_invalid', r.data);
check('and it changed nothing', sql.prepare('SELECT password FROM bridge_accounts WHERE id = ?').get(beforeReplace.id).password === beforeReplace.password);

const REPLACED = 'pw-replaced-51ab';
r = await call('POST', '/v1/identity/session', { bearer: FORGETFUL, body: { password: REPLACED, replacePassword: true } });
check('the bearer that owns the link sets a new password', r.status === 200 && r.data.link.state === 'active', r.data);
check('and it is the same identity: same aci, same pni, same number',
  r.data.account.aci === beforeReplace.aci && r.data.account.pni === beforeReplace.pni && r.data.account.e164 === D.e164, r.data.account);
check('the link is the same row', r.data.link.id === lostLinkId, r.data.link);
check('the stored credential is the new one', sql.prepare('SELECT password FROM bridge_accounts WHERE id = ?').get(beforeReplace.id).password === REPLACED);
const events = sql.prepare('SELECT * FROM bridge_credential_events WHERE account_id = ?').all(beforeReplace.id);
check('the replacement is written down once, with the account and the link', events.length === 1 && Number(events[0].user_id) === 40 && Number(events[0].link_id) === lostLinkId, events);

r = await call('POST', '/v1/identity/session', { bearer: FORGETFUL, body: { password: REPLACED } });
check('the new password is the one that works now', r.status === 200 && r.data.link.id === lostLinkId, r.data);
r = await call('POST', '/v1/identity/session', { bearer: FORGETFUL, body: { password: beforeReplace.password } });
check('the old one is gone', r.status === 403, r.data);
r = await call('GET', '/v1/accounts/whoami', { basic: D.e164 + ':' + REPLACED });
check('and whoami accepts the new credential', r.status === 200 && r.data.uuid === beforeReplace.aci, r.data);
r = await call('POST', '/v1/identity/session', { bearer: STRANGER, body: { e164: D.e164, password: 'pw-theirs-9999', replacePassword: true } });
check('another app account cannot replace it', r.status === 409 || r.status === 403, r.data);
check('and the credential is still the owner one', sql.prepare('SELECT password FROM bridge_accounts WHERE id = ?').get(beforeReplace.id).password === REPLACED);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
restoreFetch();
process.exit(fail ? 1 : 0);
