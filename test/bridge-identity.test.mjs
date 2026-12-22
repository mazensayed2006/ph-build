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
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const ROOT = path.resolve(new URL('..', import.meta.url).pathname);

/* ---------- the database the worker will see ---------- */
const sql = new DatabaseSync(':memory:');

function statementsOf(file) {
  return fs.readFileSync(file, 'utf8')
    .split('\n').filter(l => !l.trim().startsWith('--')).join('\n')
    .split(';').map(s => s.trim()).filter(Boolean);
}

/* the bridge's own tables, from the schema the deploy applies */
for (const s of statementsOf(path.join(ROOT, 'schema-bridge.sql'))) sql.exec(s);

/* The app's tables are a *different* database on purpose: users and sessions live in D1, and the
   bridge's bridge_* tables live in Turso. Two in-memory databases make a read from the wrong store
   fail loudly instead of quietly finding the row. */
const appSql = new DatabaseSync(':memory:');
appSql.exec('CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL, peer_id INTEGER, sess_after INTEGER)');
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

/* ---------- the Hrana shim ---------- */
function fromArg(a) {
  if (!a || a.type === 'null') return null;
  if (a.type === 'integer' || a.type === 'float') return Number(a.value);
  if (a.type === 'text') return a.value;
  if (a.type === 'blob') return Buffer.from(a.base64 || '', 'base64');
  return null;
}
function cell(v) {
  if (v === null || v === undefined) return { type: 'null' };
  if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
  if (typeof v === 'bigint') return { type: 'integer', value: String(v) };
  if (typeof v === 'string') return { type: 'text', value: v };
  if (v instanceof Uint8Array || Buffer.isBuffer(v)) return { type: 'blob', base64: Buffer.from(v).toString('base64') };
  return { type: 'text', value: String(v) };
}

const realFetch = globalThis.fetch;
globalThis.fetch = async (url, init) => {
  const u = String(url);
  if (!u.includes('/v2/pipeline')) throw new Error('the bridge tried to reach ' + u);
  const body = JSON.parse(String(init.body));
  const results = [];
  for (const req of body.requests || []) {
    if (req.type === 'close') continue;
    const st = req.stmt || {};
    const args = (st.args || []).map(fromArg);
    try {
      const prepared = sql.prepare(String(st.sql));
      const isRead = /^\s*(select|with|pragma)\b/i.test(String(st.sql));
      if (isRead) {
        const rows = prepared.all(...args);
        const cols = prepared.columns().map(c => c.name);
        results.push({ type: 'ok', response: { type: 'execute', result: {
          cols: cols.map(n => ({ name: n })),
          rows: rows.map(r => cols.map(c => cell(r[c]))),
          affected_row_count: 0, last_insert_rowid: 0
        } } });
      } else {
        const r = prepared.run(...args);
        results.push({ type: 'ok', response: { type: 'execute', result: {
          cols: [], rows: [],
          affected_row_count: Number(r.changes),
          last_insert_rowid: Number(r.lastInsertRowid)
        } } });
      }
    } catch (e) {
      results.push({ type: 'error', error: { message: String(e && e.message || e) } });
    }
  }
  return new Response(JSON.stringify({ results }), { status: 200, headers: { 'content-type': 'application/json' } });
};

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
r = await call('POST', '/v1/identity/session', { bearer: OWNER });
check('and a bare bearer cannot bring it back', r.status === 409 && r.data.code === 'identity_link_revoked', r.data);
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

/* ---------- 10. the password is never in a response ---------- */
const bodies = seen.join('\n');
check('no response ever carried a bridge password', !bodies.includes('pw-owner-9f2c') && !bodies.includes('pw-peer-4a71') && !bodies.includes('pw-owner-new-3d90'), bodies.slice(0, 300));
check('no response ever carried a password field', !/"password"\s*:/.test(bodies), bodies.slice(0, 300));

/* ---------- 11. the device and key tables are untouched by every route above ---------- */
check('the three accounts still have their one device each', sql.prepare('SELECT count(*) AS n FROM bridge_devices').get().n === 3, sql.prepare('SELECT count(*) AS n FROM bridge_devices').get());
check('and the prekeys uploaded after the re-link are still there', sql.prepare('SELECT count(*) AS n FROM bridge_prekeys').get().n === 3, sql.prepare('SELECT count(*) AS n FROM bridge_prekeys').get());

console.log('\n' + pass + ' passed, ' + fail + ' failed');
globalThis.fetch = realFetch;
process.exit(fail ? 1 : 0);
