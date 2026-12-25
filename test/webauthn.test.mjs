/* test/webauthn.test.mjs — the four passkey routes against a real SQLite database.

   The authenticator is simulated here: a P-256 key pair stands in for the phone's secure element,
   the attestation object and the authenticator data are built the way a browser builds them, and
   the signature is a real ECDSA signature over authData || SHA-256(clientDataJSON). Nothing is
   stubbed on the verifying side, so a wrong origin, a replayed challenge, a forged signature or a
   counter that goes backwards all have to fail for the right reason.
*/
import { DatabaseSync } from 'node:sqlite';
import crypto from 'node:crypto';
import { passkeyRoutes, bytesToB64u, b64uToBytes } from '../bridge/webauthn.mjs';

const RP_ID = 'phone-health-bridge.studentmailmail28.workers.dev';
const ORIGIN = 'https://phone-health-bridge.studentmailmail28.workers.dev';

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, d === undefined ? '' : JSON.stringify(d).slice(0, 300)); } };

/* ---------- the database ---------- */
const sql = new DatabaseSync(':memory:');
sql.exec(`
  CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL);
  CREATE TABLE sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL);
  CREATE TABLE passkey_credentials (credential_id TEXT PRIMARY KEY, user_id TEXT NOT NULL, public_key TEXT NOT NULL, alg INTEGER NOT NULL, sign_count INTEGER NOT NULL DEFAULT 0, transports TEXT, aaguid TEXT, created_at INTEGER NOT NULL, last_used_at INTEGER);
  CREATE TABLE passkey_challenges (id TEXT PRIMARY KEY, kind TEXT NOT NULL, challenge TEXT NOT NULL, user_id TEXT, expires_at INTEGER NOT NULL, used INTEGER NOT NULL DEFAULT 0);
`);
const DAY = 24 * 3600 * 1000;
/* the app's own accounts and sessions, exactly as /api/register and /api/login write them */
sql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (1,?,?,?,?,?)').run('owner', 'Owner', 's', 'h', Date.now());
sql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (2,?,?,?,?,?)').run('second', 'Second', 's', 'h', Date.now());
const addSession = (token, userId, expiresAt) => sql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)').run(token, userId, Date.now(), expiresAt);
addSession('app-token-1', 1, Date.now() + 90 * DAY);
addSession('app-token-2', 2, Date.now() + 90 * DAY);
addSession('expired-token', 1, Date.now() - DAY);
addSession('orphan-token', 99, Date.now() + 90 * DAY);   /* a session whose account is gone */

/* OURS: rows for a SELECT, changes for a write - the shape the bridge's own q() answers with
   (src/bridge.js: {rows, changes, lastId}). It used to answer only {changes, lastId}, so a route
   that read rows off q() looked correct here and was never exercised: excludeCredentials came back
   empty on every call, which is how an account ended up with two credentials. */
const q = async (text, args) => {
  const st = sql.prepare(text);
  if (/^\s*(select|with)\b/i.test(text)) return { rows: st.all(...(args || [])), changes: 0, lastId: 0 };
  const r = st.run(...(args || []));
  return { rows: [], changes: Number(r.changes), lastId: Number(r.lastInsertRowid) };
};
const one = async (text, args) => { const rows = sql.prepare(text).all(...(args || [])); return rows.length ? rows[0] : null; };

/* OURS: one credential per account is the rule now (register/options and register/verify both
   refuse a second), and each of the sections below registers one. Clear the account's rows between
   them so a section tests the origin it is about, not the rule. */
const clearCredentials = (userId) => sql.prepare('DELETE FROM passkey_credentials WHERE user_id = ?').run(String(userId));
const json = (body, status) => ({ status: status || 200, body });
/* the app database: the bridge reaches it through its D1 binding */
const app = {
  all: async (text, args) => sql.prepare(text).all(...(args || [])),
  run: async (text, args) => { const x = sql.prepare(text).run(...(args || [])); return { changes: Number(x.changes) }; }
};

const wa = passkeyRoutes({ q, one, json, rpId: RP_ID, origin: ORIGIN, app });

/* ---------- a tiny CBOR writer, only for what the test builds ---------- */
function cborHead(major, value) {
  if (value < 24) return Uint8Array.from([(major << 5) | value]);
  if (value < 256) return Uint8Array.from([(major << 5) | 24, value]);
  if (value < 65536) return Uint8Array.from([(major << 5) | 25, value >> 8, value & 0xff]);
  return Uint8Array.from([(major << 5) | 26, (value >>> 24) & 0xff, (value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff]);
}
const cborBytes = b => cat(cborHead(2, b.length), b);
const cborText = s => { const b = new TextEncoder().encode(s); return cat(cborHead(3, b.length), b); };
const cborMap = entries => cat(cborHead(5, entries.length), ...entries.flatMap(([k, v]) => [k, v]));
const cborArr = items => cat(cborHead(4, items.length), ...items);
const cborInt = n => (n >= 0 ? cborHead(0, n) : cborHead(1, -1 - n));
function cat(...parts) { let n = 0; for (const p of parts) n += p.length; const out = new Uint8Array(n); let at = 0; for (const p of parts) { out.set(p, at); at += p.length; } return out; }
const u32 = n => Uint8Array.from([(n >>> 24) & 0xff, (n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff]);

/* ---------- a simulated authenticator ---------- */
function newAuthenticator() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', { namedCurve: 'P-256' });
  const jwk = publicKey.export({ format: 'jwk' });
  const x = b64uToBytes(jwk.x.replace(/\+/g, '-').replace(/\//g, '_'));
  const y = b64uToBytes(jwk.y.replace(/\+/g, '-').replace(/\//g, '_'));
  const cose = cborMap([[cborInt(1), cborInt(2)], [cborInt(3), cborInt(-7)], [cborInt(-1), cborInt(1)], [cborInt(-2), cborBytes(x)], [cborInt(-3), cborBytes(y)]]);
  return { publicKey, privateKey, cose };
}

async function rpHash() { return new Uint8Array(crypto.createHash('sha256').update(RP_ID).digest()); }

function clientData(type, challenge) {
  return bytesToB64u(new TextEncoder().encode(JSON.stringify({ type, challenge, origin: ORIGIN, crossOrigin: false })));
}

async function register(authenticator, challenge, credentialId, signCount) {
  const authData = cat(await rpHash(), Uint8Array.from([0x41]), u32(signCount),
    new Uint8Array(16), Uint8Array.from([(credentialId.length >> 8) & 0xff, credentialId.length & 0xff]), credentialId, authenticator.cose);
  const attestationObject = cborMap([[cborText('fmt'), cborText('none')], [cborText('attStmt'), cborMap([])], [cborText('authData'), cborBytes(authData)]]);
  return { clientDataJSON: clientData('webauthn.create', challenge), attestationObject: bytesToB64u(attestationObject) };
}

async function login(authenticator, challenge, signCount) {
  const authData = cat(await rpHash(), Uint8Array.from([0x01]), u32(signCount));
  const cdj = clientData('webauthn.get', challenge);
  const signed = cat(authData, new Uint8Array(crypto.createHash('sha256').update(b64uToBytes(cdj)).digest()));
  const signature = new Uint8Array(crypto.sign('sha256', signed, { key: authenticator.privateKey, dsaEncoding: 'ieee-p1363' }));
  return { clientDataJSON: cdj, authenticatorData: bytesToB64u(authData), signature: bytesToB64u(signature) };
}

/* ---------- the calls ---------- */
const call = async (path, { method = 'POST', body, token } = {}) => {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = 'Bearer ' + token;
  const req = { method, headers: { get: k => headers[k.toLowerCase()] || null }, json: async () => body || {} };
  return wa(req, {}, new URL('https://x' + path));
};

/* 1. registration needs a verified session */
let r = await call('/v1/passkey/register/options', { body: {} });
check('register options without a session is 401', r.status === 401, r.body);

r = await call('/v1/passkey/register/options', { token: 'app-token-1' });
const options = r.body.publicKey || {};
check('register options come back with a 32-byte challenge', r.status === 200 && b64uToBytes(options.challenge).length === 32, r.body);
check('the rp id is the worker host', options.rp && options.rp.id === RP_ID, options.rp);
check('ES256 and RS256 are offered', JSON.stringify((options.pubKeyCredParams || []).map(p => p.alg)) === '[-7,-257]', options.pubKeyCredParams);
check('a resident key is required and attestation is none', options.authenticatorSelection && options.authenticatorSelection.residentKey === 'required' && options.attestation === 'none', options);
check('nothing is excluded on a first passkey', Array.isArray(options.excludeCredentials) && options.excludeCredentials.length === 0, options.excludeCredentials);

/* the account is the session's, named by its ACI - never the number, and never something the
   client sends */
const uid1 = new TextDecoder().decode(b64uToBytes(options.user.id));
check('user.id is the app account id, not a phone number', uid1 === '1' && !uid1.includes('+'), uid1);
const optionsEcho = (await call('/v1/passkey/register/options', { token: 'app-token-1', body: { e164: '+11111111111', userId: 'someone-else' } })).body;
check('a client-supplied account is ignored', new TextDecoder().decode(b64uToBytes(optionsEcho.publicKey.user.id)) === '1', optionsEcho.publicKey.user.id);
check('and user.id is stable between calls', options.user.id === optionsEcho.publicKey.user.id, null);

/* 2. a real registration */
const auth = newAuthenticator();
const credentialId = new Uint8Array(crypto.randomBytes(16));
let reg = await register(auth, options.challenge, credentialId, 0);
r = await call('/v1/passkey/register/verify', { body: { challengeId: r.body.challengeId, ...reg } });
check('a real attestation registers', r.status === 200 && r.body.credentialId === bytesToB64u(credentialId), r.body);
check('the stored row has the public key', !!(await one('SELECT public_key, alg FROM passkey_credentials WHERE credential_id = ?', [bytesToB64u(credentialId)])), null);

/* 3. the same challenge is burnt */
r = await call('/v1/passkey/register/verify', { body: { challengeId: options.challengeId, ...reg } });
check('the same registration challenge cannot be used twice', r.status === 401, r.body);

/* 4. a wrong origin is refused */
/* one credential per account now, and this section is about the origin: the second account is the
   one that has none */
const options2 = (await call('/v1/passkey/register/options', { token: 'app-token-2' })).body;
const wrongOriginData = bytesToB64u(new TextEncoder().encode(JSON.stringify({ type: 'webauthn.create', challenge: options2.publicKey.challenge, origin: ORIGIN + '.evil.test' })));
const att2 = await register(auth, options2.publicKey.challenge, credentialId, 0);
r = await call('/v1/passkey/register/verify', { body: { challengeId: options2.challengeId, clientDataJSON: wrongOriginData, attestationObject: att2.attestationObject } });
check('a look-alike origin is refused', r.status === 401, r.body);

/* 5. login */
const loginOptions = (await call('/v1/passkey/login/options', { body: {} })).body;
check('login options carry a challenge and no allow list', loginOptions.publicKey && loginOptions.publicKey.challenge && Array.isArray(loginOptions.publicKey.allowCredentials) && loginOptions.publicKey.allowCredentials.length === 0, loginOptions);

const good = await login(auth, loginOptions.publicKey.challenge, 1);
r = await call('/v1/passkey/login/verify', { body: { challengeId: loginOptions.challengeId, credentialId: bytesToB64u(credentialId), ...good } });
check('a real assertion signs in', r.status === 200 && typeof r.body.session === 'string' && r.body.session.length > 10, r.body);
check('the token is in the shape /api/login mints', /^[0-9a-f]{64}$/.test(r.body.session), r.body.session);
const session = sql.prepare('SELECT s.token, s.user_id, s.expires_at, u.username FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?').get(r.body.session);
check('and it is a real row /api/* accepts, for the account the passkey belongs to', !!session && Number(session.user_id) === 1 && Number(session.expires_at) > Date.now(), session);
const minted = r.body.session || 'x';
const st = await call('/v1/passkey/status', { method: 'GET', token: minted });
check('a session minted by a passkey login reads the status', st.status === 200 && st.body.registered === true, st.body);

/* 6. the challenge is burnt for login too */
r = await call('/v1/passkey/login/verify', { body: { challengeId: loginOptions.challengeId, credentialId: bytesToB64u(credentialId), ...good } });
check('the same login challenge cannot be used twice', r.status === 401, r.body);

/* 7. a counter that does not move forward is refused */
const opts3 = (await call('/v1/passkey/login/options', { body: {} })).body;
const stale = await login(auth, opts3.publicKey.challenge, 1);
r = await call('/v1/passkey/login/verify', { body: { challengeId: opts3.challengeId, credentialId: bytesToB64u(credentialId), ...stale } });
check('a sign count that does not increase is refused', r.status === 401, r.body);

/* 8. a forged signature is refused */
const opts4 = (await call('/v1/passkey/login/options', { body: {} })).body;
const other = newAuthenticator();
const forged = await login(other, opts4.publicKey.challenge, 9);
r = await call('/v1/passkey/login/verify', { body: { challengeId: opts4.challengeId, credentialId: bytesToB64u(credentialId), ...forged } });
check('a signature from another key is refused', r.status === 401, r.body);

/* 9. an unknown credential is refused */
const opts5 = (await call('/v1/passkey/login/options', { body: {} })).body;
const unknown = await login(auth, opts5.publicKey.challenge, 2);
r = await call('/v1/passkey/login/verify', { body: { challengeId: opts5.challengeId, credentialId: bytesToB64u(new Uint8Array(16)), ...unknown } });
check('an unknown credential is refused', r.status === 401, r.body);
/* OURS: and it says which refusal it is, because the screen's sentence depends on it: "no passkey
   is registered here, set one up" is not "that passkey did not work". */
check('an unknown credential says so', r.body && r.body.code === 'unknown credential', r.body);

/* 10. an expired challenge is refused */
const opts6 = (await call('/v1/passkey/login/options', { body: {} })).body;
sql.prepare('UPDATE passkey_challenges SET expires_at = ? WHERE id = ?').run(Date.now() - 1000, opts6.challengeId);
const late = await login(auth, opts6.publicKey.challenge, 3);
r = await call('/v1/passkey/login/verify', { body: { challengeId: opts6.challengeId, credentialId: bytesToB64u(credentialId), ...late } });
check('a challenge older than five minutes is refused', r.status === 401, r.body);

/* the wire codes a client may branch on */
check('an expired ceremony is the one 401 that names itself', r.body.code === 'expired', r.body);

/* 11. and a fresh one still works after all that */
const opts7 = (await call('/v1/passkey/login/options', { body: {} })).body;
const last = await login(auth, opts7.publicKey.challenge, 4);
r = await call('/v1/passkey/login/verify', { body: { challengeId: opts7.challengeId, credentialId: bytesToB64u(credentialId), ...last } });
check('a fresh challenge still signs in', r.status === 200 && !!r.body.session, r.body);

/* ---------- Android: apk-key-hash origins and the asset links file ---------- */
const certDer = crypto.randomBytes(64);                       /* stands in for the signing certificate */
const digest = crypto.createHash('sha256').update(certDer).digest();
const hexPrint = digest.toString('hex').toUpperCase().match(/../g).join(':');
const b64Print = bytesToB64u(new Uint8Array(digest));
const otherDigest = crypto.createHash('sha256').update(crypto.randomBytes(64)).digest();
const otherB64 = bytesToB64u(new Uint8Array(otherDigest));

const waAndroid = passkeyRoutes({ q, one, json, rpId: RP_ID, origin: ORIGIN, app,
  android: { packageName: 'com.devicehealth.app', fingerprints: [hexPrint] } });

const callA = async (path, { method = 'POST', body, token } = {}) => {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = 'Bearer ' + token;
  return waAndroid({ method, headers: { get: k => headers[k.toLowerCase()] || null }, json: async () => body || {} }, {}, new URL('https://x' + path));
};

/* the asset links file */
let al = await callA('/.well-known/assetlinks.json', { method: 'GET' });
check('assetlinks names the package and the release fingerprint', Array.isArray(al.body) && al.body.length === 1 &&
  al.body[0].target.package_name === 'com.devicehealth.app' &&
  al.body[0].target.sha256_cert_fingerprints[0] === hexPrint, al.body);
check('and it carries both statements, so the app can also open the domain links', al.body[0] &&
  JSON.stringify(al.body[0].relation) === JSON.stringify(['delegate_permission/common.get_login_creds', 'delegate_permission/common.handle_all_urls']), al.body[0] && al.body[0].relation);
const waNoPrints = passkeyRoutes({ q, one, json, rpId: RP_ID, origin: ORIGIN, app, android: { packageName: 'com.devicehealth.app', fingerprints: [] } });
al = await waNoPrints({ method: 'GET', headers: { get: () => null } }, {}, new URL('https://x/.well-known/assetlinks.json'));
check('an unenrolled deployment serves an empty list', Array.isArray(al.body) && al.body.length === 0, al.body);

/* an android origin, with the right hash, is accepted */
const androidOrigin = 'android:apk-key-hash:' + b64Print;
const androidCdj = (type, ch, origin) => bytesToB64u(new TextEncoder().encode(JSON.stringify({ type, challenge: ch, origin, crossOrigin: false })));
clearCredentials(1);
const optsA = (await callA('/v1/passkey/register/options', { token: 'app-token-1' })).body;
const credA = new Uint8Array(crypto.randomBytes(16));
const authA = newAuthenticator();
const authDataA = cat(await rpHash(), Uint8Array.from([0x41]), u32(0), new Uint8Array(16),
  Uint8Array.from([(credA.length >> 8) & 0xff, credA.length & 0xff]), credA, authA.cose);
const attA = cborMap([[cborText('fmt'), cborText('none')], [cborText('attStmt'), cborMap([])], [cborText('authData'), cborBytes(authDataA)]]);
r = await callA('/v1/passkey/register/verify', { body: { challengeId: optsA.challengeId, clientDataJSON: androidCdj('webauthn.create', optsA.publicKey.challenge, androidOrigin), attestationObject: bytesToB64u(attA) } });
check('an apk-key-hash origin with our certificate is accepted', r.status === 200, r.body);

/* the same shape with another certificate is not */
clearCredentials(1);
const optsB = (await callA('/v1/passkey/register/options', { token: 'app-token-1' })).body;
r = await callA('/v1/passkey/register/verify', { body: { challengeId: optsB.challengeId, clientDataJSON: androidCdj('webauthn.create', optsB.publicKey.challenge, 'android:apk-key-hash:' + otherB64), attestationObject: bytesToB64u(attA) } });
check('an apk-key-hash origin with another certificate is refused', r.status === 401, r.body);

/* and the https origin still works on the same module */
clearCredentials(1);
const optsC = (await callA('/v1/passkey/register/options', { token: 'app-token-1' })).body;
const credC = new Uint8Array(crypto.randomBytes(16));
const authC = newAuthenticator();
const authDataC = cat(await rpHash(), Uint8Array.from([0x41]), u32(0), new Uint8Array(16),
  Uint8Array.from([(credC.length >> 8) & 0xff, credC.length & 0xff]), credC, authC.cose);
const attC = cborMap([[cborText('fmt'), cborText('none')], [cborText('attStmt'), cborMap([])], [cborText('authData'), cborBytes(authDataC)]]);
r = await callA('/v1/passkey/register/verify', { body: { challengeId: optsC.challengeId, clientDataJSON: androidCdj('webauthn.create', optsC.publicKey.challenge, ORIGIN), attestationObject: bytesToB64u(attC) } });
check('the https origin still works with android configured', r.status === 200, r.body);

/* ---------- 5b. the status the settings page reads ---------- */
const get = async (path, token) => call(path, { method: 'GET', token });

r = await get('/v1/passkey/status', 'app-token-1');
check('status with a session is 200', r.status === 200, r.body);
const stored = sql.prepare('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?').get('1').n;
check('the account that registered is registered, and the count is the real one', r.body.registered === true && r.body.count === Number(stored) && r.body.count > 0, { got: r.body, stored });
check('the dates are numbers, not strings', typeof r.body.createdAt === 'number' && typeof r.body.lastUsedAt === 'number' && r.body.createdAt <= r.body.lastUsedAt, r.body);
check('status names nothing but the answer', JSON.stringify(Object.keys(r.body).sort()) === '["count","createdAt","lastUsedAt","registered"]', Object.keys(r.body));

/* an account with no passkey says so, and says nothing else */
r = await get('/v1/passkey/status', 'app-token-2');
check('an account with no passkey is not registered', r.status === 200 && r.body.registered === false && r.body.count === 0 && r.body.createdAt === null && r.body.lastUsedAt === null, r.body);

r = await get('/v1/passkey/status');
check('status without a session is 401', r.status === 401, r.body);
r = await get('/v1/passkey/status', 'not-a-session');
check('status with a made-up session is 401', r.status === 401, r.body);
r = await get('/v1/passkey/status', 'expired-token');
check('status with an expired session is 401', r.status === 401, r.body);
r = await get('/v1/passkey/status', 'orphan-token');
check('status with a session whose account is gone is 401', r.status === 401, r.body);
r = await call('/v1/passkey/register/options', { token: 'expired-token', body: {} });
check('register options with an expired session is 401', r.status === 401, r.body);

/* the answer never carries the credential itself */
const statusBody = JSON.stringify((await get('/v1/passkey/status', 'app-token-1')).body);
check('no credential id or public key in the status', !/credential|publicKey|public_key|aaguid|signCount/i.test(statusBody), statusBody);

/* ---------- 6. a deployment that has the routes but not the tables ---------- */
/* the tables are created on first use: no migration step, no manual SQL on the database */
const bare = new DatabaseSync(':memory:');

bare.exec('CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL)');
bare.exec('CREATE TABLE sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)');
bare.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (1,?,?,?,?,?)').run('owner', 'Owner', 's', 'h', Date.now());
bare.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)').run('bare-token', 1, Date.now(), Date.now() + 90 * 24 * 3600 * 1000);
const bareQ = async (text, args) => { const x = bare.prepare(text).run(...(args || [])); return { changes: Number(x.changes) }; };
const bareOne = async (text, args) => { const rows = bare.prepare(text).all(...(args || [])); return rows.length ? rows[0] : null; };
const bareApp = {
  all: async (text, args) => bare.prepare(text).all(...(args || [])),
  run: async (text, args) => { const x = bare.prepare(text).run(...(args || [])); return { changes: Number(x.changes) }; }
};
const bareWa = passkeyRoutes({ q: bareQ, one: bareOne, json, rpId: RP_ID, origin: ORIGIN, app: bareApp });
const bareCall = async (path, { method = 'POST', body, token } = {}) => {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = 'Bearer ' + token;
  const req = { method, headers: { get: k => headers[k.toLowerCase()] || null }, json: async () => body || {} };
  return bareWa(req, {}, new URL('https://x' + path));
};

const tables = () => bare.prepare("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'passkey_%'").all().map(x => x.name).sort().join(',');
check('a database without the passkey tables starts empty', tables() === '', tables());

r = await bareCall('/v1/passkey/login/options', { body: {} });
check('the first passkey request creates the tables and answers 200', r.status === 200 && !!r.body.challengeId, r.body);
check('both tables exist now', tables() === 'passkey_challenges,passkey_credentials', tables());
check('the challenge row was written', (await bareOne('SELECT challenge FROM passkey_challenges WHERE id = ?', [r.body.challengeId])) !== null, null);

r = await bareCall('/v1/passkey/register/options', { body: {} });
check('register options on a fresh database is 401 without a session, not 503', r.status === 401, r.body);
r = await bareCall('/v1/passkey/register/options', { token: 'bare-token' });
check('and 200 for a real app session, once the tables exist', r.status === 200 && !!r.body.challengeId, r.body);

/* a database that refuses the schema answers "not ready" on every route, and never a 500 */
const brokenQ = async () => { throw new Error('no such database'); };
const brokenApp = { all: async () => { throw new Error('d1 down'); }, run: async () => { throw new Error('d1 down'); } };
const brokenWa = passkeyRoutes({ q: brokenQ, one: bareOne, json, rpId: RP_ID, origin: ORIGIN, app: brokenApp });
const brokenCall = async path => brokenWa({ method: 'POST', headers: { get: () => null }, json: async () => ({}) }, {}, new URL('https://x' + path));
for (const path of ['/v1/passkey/register/options', '/v1/passkey/login/options', '/v1/passkey/login/verify', '/v1/passkey/status']) {
  const br = await brokenCall(path);
  check('an unreachable database is 503 not-ready on ' + path, br.status === 503 && br.body.code === 'not-ready', br.body);
}

/* the asset links never need the database: Android has to be able to read them on a fresh deploy */
const androidWa = passkeyRoutes({ q: brokenQ, one: bareOne, json, rpId: RP_ID, origin: ORIGIN, app: brokenApp, android: { packageName: 'com.devicehealth.app', fingerprints: ['81:BB:37:E6:92:89:18:35:83:06:0D:3E:A4:3D:34:0E:0E:03:D3:AC:C7:B4:34:84:47:33:73:EF:02:72:CC:6E'] } });
const links = await androidWa({ method: 'GET', headers: { get: () => null }, json: async () => ({}) }, {}, new URL('https://x/.well-known/assetlinks.json'));
check('asset links are served without touching the database', links.status === 200 && Array.isArray(links.body) && links.body[0].target.package_name === 'com.devicehealth.app', links.body);


/* ---------- one credential per account, and the way to take one away ----------
   The account this app ran on ended up with two credentials: the phone ignored excludeCredentials,
   and a second row is a second way in that nobody chose. These are the rules that keep it at one,
   and the two routes that let a person see the list and remove an entry. */
const getOwn = async (path, token) => {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = 'Bearer ' + token;
  return wa({ method: 'GET', headers: { get: k => headers[k.toLowerCase()] || null }, json: async () => ({}) }, {}, new URL('https://x' + path));
};

clearCredentials(1);
clearCredentials(2);

/* the account has one credential, so options refuses before a challenge is even minted */
const authD = newAuthenticator();
const credD = new Uint8Array(crypto.randomBytes(16));
const optsD = (await call('/v1/passkey/register/options', { token: 'app-token-1' })).body;
const attD = await register(authD, optsD.publicKey.challenge, credD, 0);
r = await call('/v1/passkey/register/verify', { body: { challengeId: optsD.challengeId, ...attD } });
check('the first credential still registers', r.status === 200, r.body);

const challengesBefore = (await one('SELECT count(*) AS n FROM passkey_challenges', [])).n;
r = await call('/v1/passkey/register/options', { token: 'app-token-1' });
const challengesAfter = (await one('SELECT count(*) AS n FROM passkey_challenges', [])).n;
check('a second registration is refused with already-registered', r.status === 409 && r.body.code === 'already-registered', r.body);
check('and it mints no challenge to burn', Number(challengesAfter) === Number(challengesBefore), { challengesBefore, challengesAfter });

/* the same rule on the way in: a challenge minted before the first credential landed still
   verifies into nothing */
clearCredentials(1);
const optsE = (await call('/v1/passkey/register/options', { token: 'app-token-1' })).body;
await sql.prepare('INSERT INTO passkey_credentials (credential_id, user_id, public_key, alg, sign_count, transports, aaguid, created_at, last_used_at) VALUES (?,?,?,?,?,?,?,?,?)')
  .run('race-credential', '1', 'spki', -7, 0, '', 'aaguid', Date.now(), Date.now());
const authE = newAuthenticator();
const credE = new Uint8Array(crypto.randomBytes(16));
const attE = await register(authE, optsE.publicKey.challenge, credE, 0);
r = await call('/v1/passkey/register/verify', { body: { challengeId: optsE.challengeId, ...attE } });
check('a verify for an account that already has one is refused', r.status === 409 && r.body.code === 'already-registered', r.body);
check('and no second row was written', Number((await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', ['1'])).n) === 1, null);

/* the list is the session's own account, and nothing else */
const listA = await getOwn('/v1/passkey/list', 'app-token-1');
check('the list answers this account\'s credentials', listA.status === 200 && Array.isArray(listA.body.credentials) && listA.body.credentials.length === 1 &&
  listA.body.credentials[0].id === 'race-credential', listA.body);
check('the list carries no public key and no fingerprint', listA.body.credentials.every(c => Object.keys(c).sort().join(',') === 'createdAt,id,lastUsedAt,transports'), listA.body.credentials);
const listB = await getOwn('/v1/passkey/list', 'app-token-2');
check('another account sees none of them', listB.status === 200 && listB.body.credentials.length === 0, listB.body);
check('the list needs a session', (await getOwn('/v1/passkey/list', null)).status === 401, null);

/* removal only ever touches the session's own rows */
r = await call('/v1/passkey/remove', { token: 'app-token-2', body: { credentialId: 'race-credential' } });
check('another account cannot remove it', r.status === 200 && r.body.ok === false && r.body.removed === 0 && r.body.remaining === 0, r.body);
check('and the row is still there', Number((await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', ['1'])).n) === 1, null);
r = await call('/v1/passkey/remove', { token: 'app-token-1', body: { credentialId: 'race-credential' } });
check('its own account can', r.status === 200 && r.body.ok === true && r.body.remaining === 0, r.body);
check('the row is gone', Number((await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', ['1'])).n) === 0, null);
check('removal needs a session', (await call('/v1/passkey/remove', { body: { credentialId: 'race-credential' } })).status === 401, null);
check('and an empty id is a bad request', (await call('/v1/passkey/remove', { token: 'app-token-1', body: {} })).status === 400, null);

/* with the row gone, the account can set a passkey up again */
r = await call('/v1/passkey/register/options', { token: 'app-token-1' });
check('after removal a new registration is offered again', r.status === 200 && !!r.body.challengeId, r.body);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
