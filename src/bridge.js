/* Phone Health — bridge worker.
   BRIDGE-DESIGN.md §3, §4. Speaks the request-shaped half of Signal-Server's API
   (the half that carries messages and keys) over plain HTTPS, on its own origin.

   It stores and serves key material and ciphertext. It never holds a message key,
   never decrypts anything, and never reads a body into a log line.

   Deployed as its own worker (`phone-health-bridge`), not on the web app's worker,
   so the disguise's code path is untouched.

   Two modules: this one and `webauthn.mjs` (the passkey routes), uploaded together. The import is
   what makes the deployed bundle buildable from source: before it was added, the live worker served
   /v1/passkey/* and /.well-known/assetlinks.json from code that existed only in the bundle.
*/

import { passkeyRoutes } from './webauthn.mjs';

const JH = { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' };
const j = (o, s) => new Response(JSON.stringify(o), { status: s || 200, headers: JH });
const empty = (s) => new Response(null, { status: s || 200 });
const now = () => Date.now();

/* ---------- Turso (libSQL over the Hrana HTTP pipeline) ----------
   Same wire shape the web app already uses (src/api.js tursoStmt), kept local so the
   worker needs no shared module for it. */
function tursoArg(v) {
  if (v === null || v === undefined) return { type: 'null' };
  if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
  if (typeof v === 'boolean') return { type: 'integer', value: v ? '1' : '0' };
  if (v && v.byteLength !== undefined && typeof v !== 'string') {
    const u = new Uint8Array(v);
    let bin = '';
    for (let i = 0; i < u.length; i++) bin += String.fromCharCode(u[i]);
    return { type: 'blob', base64: btoa(bin) };
  }
  return { type: 'text', value: String(v) };
}
function tursoCell(c) {
  if (!c || c.type === 'null') return null;
  if (c.type === 'integer' || c.type === 'float') return Number(c.value);
  if (c.type === 'text') return c.value;
  if (c.type === 'blob') {
    const bin = atob(c.base64 || '');
    const u = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
    return u;
  }
  return null;
}
function dbBase(env) {
  return String(env.TURSO_URL).trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
}
/* one statement; rows, changes and the last inserted id come back together so callers
   never have to guess which one they need. */
async function q(env, sql, args) {
  const res = await fetch(dbBase(env) + '/v2/pipeline', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + env.TURSO_TOKEN },
    body: JSON.stringify({
      requests: [
        { type: 'execute', stmt: { sql: sql, args: (args || []).map(tursoArg), want_rows: true } },
        { type: 'close' }
      ]
    })
  });
  const txt = await res.text();
  let d = null;
  try { d = JSON.parse(txt); } catch (e) { throw new Error('db: ' + String(txt).slice(0, 200)); }
  const first = (d && d.results && d.results[0]) || null;
  if (!first) throw new Error('db: empty response');
  if (first.type === 'error') throw new Error((first.error && first.error.message) || 'db error');
  const r = (first.response && first.response.result) || {};
  const cols = (r.cols || []).map(c => c.name);
  const rows = (r.rows || []).map(row => {
    const o = {};
    (row || []).forEach((c, i) => { o[cols[i]] = tursoCell(c); });
    return o;
  });
  return { rows: rows, changes: Number(r.affected_row_count || 0), lastId: Number(r.last_insert_rowid || 0) };
}
async function one(env, sql, args) { const r = await q(env, sql, args); return r.rows.length ? r.rows[0] : null; }

/* Many statements in one request. A Worker gets 50 subrequests per invocation on the free plan,
   and a prekey upload is one statement per key, so they travel together. */
async function batch(env, stmts) {
  const res = await fetch(dbBase(env) + '/v2/pipeline', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + env.TURSO_TOKEN },
    body: JSON.stringify({
      requests: stmts.map(s => ({ type: 'execute', stmt: { sql: s.sql, args: (s.args || []).map(tursoArg), want_rows: !!s.rows } }))
        .concat([{ type: 'close' }])
    })
  });
  const txt = await res.text();
  let d = null;
  try { d = JSON.parse(txt); } catch (e) { throw new Error('db: ' + String(txt).slice(0, 200)); }
  const out = [];
  for (const r of d.results || []) {
    if (r.type === 'error') throw new Error((r.error && r.error.message) || 'db error');
    const x = (r.response && r.response.result) || {};
    const cols = (x.cols || []).map(c => c.name);
    const rows = (x.rows || []).map(row => {
      const o = {};
      (row || []).forEach((c, i) => { o[cols[i]] = tursoCell(c); });
      return o;
    });
    out.push({ rows: rows, changes: Number(x.affected_row_count || 0), lastId: Number(x.last_insert_rowid || 0) });
  }
  return out;
}

/* ---------- base64 / bytes ---------- */
function b64ToBytes(s) {
  const bin = atob(String(s || '').replace(/-/g, '+').replace(/_/g, '/'));
  const u = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
  return u;
}
function bytesToB64(u) {
  const a = new Uint8Array(u);
  let bin = '';
  for (let i = 0; i < a.length; i++) bin += String.fromCharCode(a[i]);
  return btoa(bin);
}
function eqStr(a, b) {
  a = String(a == null ? '' : a);
  b = String(b == null ? '' : b);
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}
const isUuid = (s) => /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(String(s || ''));
const isE164 = (s) => /^\+[1-9]\d{6,14}$/.test(String(s || ''));

/* ---------- envelope protobuf (SignalService.proto, fields we set) ---------- */
function varint(n) {
  let v = Math.floor(Number(n) || 0);
  const out = [];
  while (v >= 128) { out.push((v % 128) | 0x80); v = Math.floor(v / 128); }
  out.push(v);
  return out;
}
function tag(field, wire) { return varint((field << 3) | wire); }
function pbVarint(field, n) { return tag(field, 0).concat(varint(n)); }
function pbBytes(field, bytes) { return tag(field, 2).concat(varint(bytes.length), Array.from(bytes)); }
function pbString(field, s) { return pbBytes(field, new TextEncoder().encode(String(s))); }

/* BRIDGE-DESIGN.md §3.6: type, sourceServiceId, sourceDeviceId, destinationServiceId,
   clientTimestamp, content, serverGuid, serverTimestamp, ephemeral, urgent. */
function encodeEnvelope(row, destinationServiceId) {
  let b = [];
  b = b.concat(pbVarint(1, row.type));
  if (row.source_aci) b = b.concat(pbString(11, row.source_aci));
  b = b.concat(pbVarint(7, row.source_device || 1));
  if (destinationServiceId) b = b.concat(pbString(13, destinationServiceId));
  b = b.concat(pbVarint(5, row.client_timestamp));
  const content = row.content instanceof Uint8Array ? row.content : b64ToBytes(row.content);
  b = b.concat(pbBytes(8, content));
  b = b.concat(pbString(9, row.server_guid));
  b = b.concat(pbVarint(10, row.server_timestamp));
  b = b.concat(pbVarint(12, 0));
  b = b.concat(pbVarint(14, row.urgent ? 1 : 0));
  return new Uint8Array(b);
}

/* ---------- auth (BRIDGE-DESIGN.md §3) ----------
   HTTP Basic: username {aci}, {e164} or {aci}.{deviceId}; password the account password.
   The source identity of a send comes from here, never from the body. */
async function auth(req, env) {
  const h = req.headers.get('authorization') || '';
  const m = /^Basic\s+([A-Za-z0-9+/=_-]+)$/i.exec(h);
  if (!m) return null;
  let dec = '';
  try { dec = atob(m[1]); } catch (e) { return null; }
  const i = dec.indexOf(':');
  if (i < 0) return null;
  let user = dec.slice(0, i);
  const pass = dec.slice(i + 1);
  let deviceId = 1;
  const dot = /^(.*)\.(\d+)$/.exec(user);
  if (dot && isUuid(dot[1])) { user = dot[1]; deviceId = Number(dot[2]) || 1; }
  if (!user || !pass) return null;
  const acc = isE164(user)
    ? await one(env, 'SELECT * FROM bridge_accounts WHERE e164 = ?', [user])
    : await one(env, 'SELECT * FROM bridge_accounts WHERE aci = ? OR pni = ?', [user, user]);
  if (!acc) return null;
  if (!eqStr(acc.password, pass)) return null;
  const dev = await one(env, 'SELECT * FROM bridge_devices WHERE account_id = ? AND device_id = ?', [acc.id, deviceId]);
  if (!dev) return null;
  return { acc: acc, dev: dev, deviceId: deviceId, username: user, password: pass };
}

async function accountByServiceId(env, s) {
  s = String(s || '');
  if (!s) return null;
  const pni = /^PNI:(.+)$/i.exec(s);
  if (pni) return { acc: await one(env, 'SELECT * FROM bridge_accounts WHERE pni = ?', [pni[1]]), identity: 'pni' };
  if (isE164(s)) return { acc: await one(env, 'SELECT * FROM bridge_accounts WHERE e164 = ?', [s]), identity: 'aci' };
  let acc = await one(env, 'SELECT * FROM bridge_accounts WHERE aci = ?', [s]);
  if (acc) return { acc: acc, identity: 'aci' };
  acc = await one(env, 'SELECT * FROM bridge_accounts WHERE pni = ?', [s]);
  if (acc) return { acc: acc, identity: 'pni' };
  return { acc: null, identity: 'aci' };
}

/* ---------- keys ---------- */
/* BRIDGE-DESIGN.md §4: consumption is a write, not a read. UPDATE ... AND used_at IS NULL,
   check changes() = 1, otherwise pick another row. */
async function takePrekey(env, deviceRowId, identity, kind) {
  for (let i = 0; i < 6; i++) {
    const row = await one(env,
      'SELECT id, key_id, public_key, signature FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ? AND used_at IS NULL ORDER BY id LIMIT 1',
      [deviceRowId, identity, kind]);
    if (!row) return null;
    const u = await q(env, 'UPDATE bridge_prekeys SET used_at = ? WHERE id = ? AND used_at IS NULL', [now(), row.id]);
    if (u.changes === 1) return row;
  }
  return null;
}
async function putKey(env, dev, identity, kind, key) {
  if (!key || key.keyId === undefined || key.keyId === null) return;
  await q(env, 'DELETE FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ?', [dev.id, identity, kind]);
  await q(env, 'INSERT INTO bridge_prekeys (device_row_id, identity, kind, key_id, public_key, signature, created_at) VALUES (?,?,?,?,?,?,?)',
    [dev.id, identity, kind, Number(key.keyId), String(key.publicKey || ''), key.signature ? String(key.signature) : null, now()]);
}

async function upsertDevice(env, accId, deviceId, aciKey, pniKey, aciSigned, pniSigned, aciPq, pniPq) {
  const existing = await one(env, 'SELECT * FROM bridge_devices WHERE account_id = ? AND device_id = ?', [accId, deviceId]);
  let dev;
  if (existing) {
    await q(env, 'UPDATE bridge_devices SET aci_identity_key = ?, pni_identity_key = ?, signed_pre_key = ?, pq_last_resort_key = ? WHERE id = ?',
      [aciKey, pniKey, aciSigned ? JSON.stringify(aciSigned) : existing.signed_pre_key, aciPq ? JSON.stringify(aciPq) : existing.pq_last_resort_key, existing.id]);
    dev = await one(env, 'SELECT * FROM bridge_devices WHERE id = ?', [existing.id]);
  } else {
    const r = await q(env, 'INSERT INTO bridge_devices (account_id, device_id, aci_identity_key, pni_identity_key, signed_pre_key, pq_last_resort_key, created_at) VALUES (?,?,?,?,?,?,?)',
      [accId, deviceId, aciKey, pniKey, aciSigned ? JSON.stringify(aciSigned) : null, aciPq ? JSON.stringify(aciPq) : null, now()]);
    dev = await one(env, 'SELECT * FROM bridge_devices WHERE id = ?', [r.lastId]);
  }
  /* the PNI's signed and last-resort keys live as bridge_prekeys rows: the device row keeps
     one signed_pre_key column as the design draws it, and both identities still keep their own. */
  await putKey(env, dev, 'aci', 'signed', aciSigned);
  await putKey(env, dev, 'pni', 'signed', pniSigned);
  await putKey(env, dev, 'aci', 'pq_last_resort', aciPq);
  await putKey(env, dev, 'pni', 'pq_last_resort', pniPq);
  return dev;
}

async function signedPrekeyFor(env, dev, identity) {
  const row = await one(env, 'SELECT key_id, public_key, signature FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ? ORDER BY id DESC LIMIT 1',
    [dev.id, identity, 'signed']);
  if (row) return { keyId: row.key_id, publicKey: row.public_key, signature: row.signature };
  if (identity === 'aci' && dev.signed_pre_key) { try { return JSON.parse(dev.signed_pre_key); } catch (e) { return null; } }
  return null;
}
async function pqLastResortFor(env, dev, identity) {
  const row = await one(env, 'SELECT key_id, public_key, signature FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ? ORDER BY id DESC LIMIT 1',
    [dev.id, identity, 'pq_last_resort']);
  if (row) return { keyId: row.key_id, publicKey: row.public_key, signature: row.signature };
  if (identity === 'aci' && dev.pq_last_resort_key) { try { return JSON.parse(dev.pq_last_resort_key); } catch (e) { return null; } }
  return null;
}

/* ---------- handlers ---------- */

/* BRIDGE-DESIGN.md §3.2 — the registration session, the client's first call.
   The shapes are the client's own (RegistrationApiV2.SessionMetadata and the three request
   bodies). No SMS is sent: the session records that a code was requested and accepts any
   well-formed code, which is temporary until a real code has somewhere to come from. */
function sessionJson(row) {
  return {
    id: row.id,
    nextSms: 0,
    nextCall: 0,
    nextVerificationAttempt: 0,
    allowedToRequestCode: true,
    requestedInformation: [],
    verified: !!row.verified
  };
}

async function createSession(req, env) {
  let body = null;
  try { body = await req.json(); } catch (e) { body = null; }
  const number = body && body.number ? String(body.number) : '';
  if (!isE164(number)) return j({ error: 'number required' }, 422);
  const id = crypto.randomUUID();
  await q(env, 'INSERT INTO bridge_registration_sessions (id, e164, created_at, updated_at, verified, code_requested) VALUES (?,?,?,?,0,0)', [id, number, now(), now()]);
  const row = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  return j(sessionJson(row));
}

async function getSession(env, id) {
  const row = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  if (!row) return empty(404);
  return j(sessionJson(row));
}

/* PATCH carries a captcha or push-challenge token. We never ask for either (requestedInformation
   is empty), so there is nothing to check; answering 200 with the metadata keeps the client's
   screen moving if it ever calls this. */
async function patchSession(req, env, id) {
  const row = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  if (!row) return empty(404);
  await q(env, 'UPDATE bridge_registration_sessions SET updated_at = ? WHERE id = ?', [now(), id]);
  return j(sessionJson(row));
}

async function requestCode(env, id) {
  const row = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  if (!row) return empty(404);
  if (row.verified) return j(sessionJson(row), 409);          /* already verified */
  await q(env, 'UPDATE bridge_registration_sessions SET code_requested = 1, updated_at = ? WHERE id = ?', [now(), id]);
  const after = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  return j(sessionJson(after));
}

async function submitCode(req, env, id) {
  const row = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  if (!row) return empty(404);
  let body = null;
  try { body = await req.json(); } catch (e) { body = null; }
  const code = body && body.verificationCode != null ? String(body.verificationCode) : '';
  if (!/^\d{4,8}$/.test(code)) return j({ error: 'verification code is malformed' }, 400);
  if (row.verified || !row.code_requested) return j(sessionJson(row), 409);
  await q(env, 'UPDATE bridge_registration_sessions SET verified = 1, updated_at = ? WHERE id = ?', [now(), id]);
  const after = await one(env, 'SELECT * FROM bridge_registration_sessions WHERE id = ?', [id]);
  return j(sessionJson(after));
}

/* BRIDGE-DESIGN.md §3.3 — POST /v1/registration.
   The four verification-session endpoints (§3.2) are not part of this phase; the client's
   sessionId is accepted and not checked. Everything else the client must get back is here. */
async function registration(req, env) {
  let body = null;
  try { body = await req.json(); } catch (e) { return j({ error: 'bad body' }, 400); }
  const a = await authNoDevice(req, env);
  if (!a) return empty(401);
  const password = a.password;
  const attrs = (body && body.accountAttributes) || {};
  const registrationId = Number(attrs.registrationId);
  const pniRegistrationId = Number(attrs.pniRegistrationId);
  if (!Number.isFinite(registrationId) || !Number.isFinite(pniRegistrationId)) return j({ error: 'registration ids required' }, 422);
  if (!body || !body.aciIdentityKey || !body.pniIdentityKey) return j({ error: 'identity keys required' }, 422);

  /* The Basic username is the number for a new account, and either the number or the ACI for an
     existing one: an account created by the identity path has no number at all, so the client that
     finishes its setup presents its ACI instead. */
  let acc = null;
  let e164 = '';
  if (isE164(a.username)) {
    e164 = a.username;
    acc = await one(env, 'SELECT * FROM bridge_accounts WHERE e164 = ?', [e164]);
  } else if (isUuid(a.username)) {
    acc = await one(env, 'SELECT * FROM bridge_accounts WHERE aci = ? OR pni = ?', [a.username, a.username]);
    if (acc) e164 = String(acc.e164);
  }
  if (!acc && !isE164(e164)) return j({ error: 'number required as basic-auth username' }, 400);

  const reregistration = !!acc;
  /* the credential the link was proven with is the password on the row: a registration that sends
     the same one is the same owner finishing its setup (an account this server just created has no
     device row and no identity keys until this call), so the link survives. A registration that
     replaces the password invalidates the proof, and the link is revoked below. */
  const sameCredential = acc ? eqStr(String(acc.password), password) : false;
  if (!acc) {
    const aci = crypto.randomUUID();
    const pni = crypto.randomUUID();
    const r = await q(env, 'INSERT INTO bridge_accounts (e164, aci, pni, password, registration_id, pni_registration_id, fetches_messages, discoverable, created_at, last_seen_at) VALUES (?,?,?,?,?,?,?,?,?,?)',
      [e164, aci, pni, password, registrationId, pniRegistrationId, attrs.fetchesMessages === false ? 0 : 1, attrs.discoverableByPhoneNumber === false ? 0 : 1, now(), now()]);
    acc = await one(env, 'SELECT * FROM bridge_accounts WHERE id = ?', [r.lastId]);
  } else {
    await q(env, 'UPDATE bridge_accounts SET password = ?, registration_id = ?, pni_registration_id = ?, fetches_messages = ?, discoverable = ?, last_seen_at = ? WHERE id = ?',
      [password, registrationId, pniRegistrationId, attrs.fetchesMessages === false ? 0 : 1, attrs.discoverableByPhoneNumber === false ? 0 : 1, now(), acc.id]);
    acc = await one(env, 'SELECT * FROM bridge_accounts WHERE id = ?', [acc.id]);
  }

  await upsertDevice(env, acc.id, 1,
    String(body.aciIdentityKey), String(body.pniIdentityKey),
    body.aciSignedPreKey || null, body.pniSignedPreKey || null,
    body.aciPqLastResortPreKey || null, body.pniPqLastResortPreKey || null);

  /* a re-registration replaces the password the link was proven with, so the link it invalidates
     is revoked rather than left standing: the new client has to prove itself again with its app
     session. Nothing is deleted; the account keeps its keys, devices and envelopes. */
  if (reregistration && !sameCredential) {
    try {
      await ensureLinks(env);
      await q(env, "UPDATE bridge_links SET state = 'revoked', revoked_at = ?, revoked_reason = ? WHERE account_id = ? AND state = 'active'", [now(), 'reregistration', acc.id]);
    } catch (e) {
      if (!/no such table/i.test(String(e && e.message || ''))) throw e;
    }
  }

  const token = body.gcmToken && (body.gcmToken.gcmRegistrationId || body.gcmToken.gcmToken);
  if (token) {
    await q(env, 'INSERT INTO bridge_push_tokens (account_id, token, updated_at) VALUES (?,?,?) ON CONFLICT(account_id) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at',
      [acc.id, String(token), now()]);
  }

  return j({
    uuid: acc.aci,
    pni: acc.pni,
    /* null for an account created by the identity path: the internal placeholder is not a number */
    number: shownNumber(acc.e164),
    usernameHash: null,
    usernameLinkHandle: null,
    storageCapable: false,
    entitlements: null,
    reregistration: reregistration
  });
}

/* the registration call carries its own device row, so auth must not require one to exist yet */
async function authNoDevice(req, env) {
  const h = req.headers.get('authorization') || '';
  const m = /^Basic\s+([A-Za-z0-9+/=_-]+)$/i.exec(h);
  if (!m) return null;
  let dec = '';
  try { dec = atob(m[1]); } catch (e) { return null; }
  const i = dec.indexOf(':');
  if (i < 0) return null;
  const username = dec.slice(0, i);
  const password = dec.slice(i + 1);
  if (!username || !password) return null;
  return { username: username, password: password };
}

/* ---------- identity: the app account behind a bridge account ----------
   docs/bridge-identity-contract.md. A link (bridge_links) says "app user U owns bridge account A",
   and it is only written when two independent proofs arrive together: the app's bearer session
   (which resolves to users.id) and the bridge account's own password (which proves the caller can
   already act as A). Neither alone creates one.

   Everything that answers "who is the other person" reads the link chain below. The old query that
   named "any account but mine" is gone, not disabled by a flag: an unlinked account gets
   peer = null, which is the honest answer. */
const SESS_TOKEN = /^Bearer\s+([A-Za-z0-9._-]{16,4096})$/i;

/* ---------- the app's database ----------
   users and sessions live in the app's D1 database, not in Turso: Turso holds bridge_*. The passkey
   routes take this same object as `app` (bridge/webauthn.mjs: app.all / app.run), so there is one
   way into the app's tables, not two. The D1 binding is the normal path (one hop); the REST API is
   for a deployment that has the three D1_* values instead of the binding. */
function d1RestApp(env) {
  const url = 'https://api.cloudflare.com/client/v4/accounts/' + env.D1_ACCOUNT_ID +
              '/d1/database/' + env.D1_DATABASE_ID + '/query';
  async function call(sql, params) {
    const r = await fetch(url, {
      method: 'POST',
      headers: { authorization: 'Bearer ' + env.D1_TOKEN, 'content-type': 'application/json' },
      body: JSON.stringify({ sql: sql, params: params || [] })
    });
    const txt = await r.text();
    let d = null;
    try { d = JSON.parse(txt); } catch (e) { d = null; }
    if (!r.ok || !d || d.success === false) throw new Error('D1_ERROR');
    const first = (d.result && d.result[0]) || {};
    return { rows: first.results || [], changes: Number((first.meta || {}).changes || 0) };
  }
  return {
    all: async (sql, params) => (await call(sql, params)).rows,
    run: async (sql, params) => ({ changes: (await call(sql, params)).changes })
  };
}

function appDb(env) {
  if (!env) return null;
  if (env.__appdb !== undefined) return env.__appdb;
  const d = env.DB;
  const wrap = (st, args) => (args && args.length ? st.bind.apply(st, args) : st);
  if (d && typeof d.prepare === 'function') {
    env.__appdb = {
      all: async (sql, args) => {
        const r = await wrap(d.prepare(sql), args).all();
        return (r && r.results) || [];
      },
      run: async (sql, args) => {
        const r = await wrap(d.prepare(sql), args).run();
        return { changes: Number(r && r.meta && r.meta.changes) || 0 };
      }
    };
    return env.__appdb;
  }
  if (env.D1_ACCOUNT_ID && env.D1_DATABASE_ID && env.D1_TOKEN) { env.__appdb = d1RestApp(env); return env.__appdb; }
  env.__appdb = null;
  return null;
}

/* one row from the app's database, and the difference between "no row" and "no database" kept,
   because one is a 401 and the other is a 503. */
async function appRow(env, sql, args) {
  const a = appDb(env);
  if (!a) return { ok: false, row: null };
  try {
    const rows = await a.all(sql, args || []);
    return { ok: true, row: rows && rows.length ? rows[0] : null };
  } catch (e) { return { ok: false, row: null }; }
}

/* a link read that survives a database the migration has not reached yet: a missing table means
   "nothing is linked", which is exactly what the old worker answered, so whoami keeps working
   through a deploy that lands the worker before the migration. */
/* ---------- the link table creates itself ----------
   Nobody can be asked to run a migration by hand: the deployer has no Turso token, and a bridge
   whose first request 500s because a table is missing is worse than one that creates it. This is
   the same pattern the passkey module uses (bridge/webauthn.mjs ensureSchema): CREATE ... IF NOT
   EXISTS on first use, cached per isolate, retried on the next request if it failed.

   It is additive only. IF NOT EXISTS means an existing table is left exactly as it is - no drop, no
   column change, no data touched - so a database that already has bridge_links from the migration
   file (migrations/2026-12-22-bridge-links.sql, kept as the reference DDL) takes the same path. */
const LINK_SCHEMA = [
  'CREATE TABLE IF NOT EXISTS bridge_links (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, account_id INTEGER NOT NULL REFERENCES bridge_accounts(id), device_id INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT \'active\', created_at INTEGER NOT NULL, created_via TEXT NOT NULL DEFAULT \'app-bearer\', last_verified_at INTEGER, revoked_at INTEGER, revoked_reason TEXT)',
  "CREATE UNIQUE INDEX IF NOT EXISTS idx_link_user_active ON bridge_links (user_id) WHERE state = 'active'",
  "CREATE UNIQUE INDEX IF NOT EXISTS idx_link_account_active ON bridge_links (account_id) WHERE state = 'active'",
  'CREATE INDEX IF NOT EXISTS idx_link_user ON bridge_links (user_id, state)',
  'CREATE INDEX IF NOT EXISTS idx_link_account ON bridge_links (account_id, state)',
  /* every time a client sets the credential of an account it is already linked to. The account row
     keeps its aci, its pni and its keys: only the password changes, so the other phone sees nothing.
     The row is here so a replacement can be read back afterwards instead of guessed at. */
  'CREATE TABLE IF NOT EXISTS bridge_credential_events (id INTEGER PRIMARY KEY AUTOINCREMENT, account_id INTEGER NOT NULL, user_id INTEGER NOT NULL, link_id INTEGER, device_id INTEGER, at INTEGER NOT NULL, via TEXT NOT NULL DEFAULT \'app-bearer\')',
  'CREATE INDEX IF NOT EXISTS idx_cred_account ON bridge_credential_events (account_id, at)'
];

async function ensureLinks(env) {
  if (!env) return false;
  if (env.__links) return env.__links;
  env.__links = (async () => {
    for (const stmt of LINK_SCHEMA) await q(env, stmt, []);
    return true;
  })().catch(() => { env.__links = null; return false; });
  return env.__links;
}

/* a link read that survives a database the table has not reached yet: the first read creates it, and
   a database whose bridge_links has a shape this code does not recognise answers "nothing is
   linked" rather than 500. A whoami that 500s takes the whole native chat down; "no peer" keeps it
   closed, which is the safe answer, and the deployer still sees it in the identity routes. Writes
   are not covered by this: an explicit link that cannot be written fails loudly. */
/* One row per replacement of a linked account's password, and one line in the log. A credential that
   changed without a trace is a credential nobody can explain later; the row carries which account,
   which app user, which link, which device and when, and nothing that is a secret. */
async function credentialEvent(env, user, accountId, linkId, deviceId) {
  const at = now();
  try {
    await ensureLinks(env);
    await q(env, 'INSERT INTO bridge_credential_events (account_id, user_id, link_id, device_id, at, via) VALUES (?,?,?,?,?,?)',
      [accountId, user.id, linkId, deviceId, at, 'app-bearer']);
  } catch (e) {
    /* the replacement already happened: a table that cannot take the row must not turn a working
       login into a 500, and the log line below is still written */
  }
  try {
    console.log('identity: credential replaced account=' + Number(accountId) + ' user=' + Number(user.id) +
      ' link=' + Number(linkId) + ' device=' + Number(deviceId) + ' at=' + Number(at));
  } catch (e) {}
}

async function linkRead(env, sql, args) {
  await ensureLinks(env);
  try { return await one(env, sql, args); } catch (e) {
    if (/no such table|no such column/i.test(String(e && e.message || ''))) return null;
    throw e;
  }
}

function b64urlBytes(s) {
  let t = String(s || '').replace(/-/g, '+').replace(/_/g, '/');
  const pad = t.length % 4;
  if (pad) t += '===='.slice(0, 4 - pad);
  const bin = atob(t);
  const u = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
  return u;
}

/* The same signed token the web worker mints (src/api.js sessionToken/sessionClaim): the row is
   the normal path, and this is the fallback for a deployment that never saw the sign-in. It needs
   SESSION_KEY bound to the bridge worker; without it the row is the only way in. */
async function sessionClaim(env, token) {
  const base = String(env.SESSION_KEY || '');
  if (!base) return null;
  const i = token.indexOf('.');
  if (i < 1 || i > token.length - 10) return null;
  try {
    const body = token.slice(0, i);
    const raw = await crypto.subtle.digest('SHA-256', new TextEncoder().encode('ph-session:' + base));
    const k = await crypto.subtle.importKey('raw', raw, { name: 'HMAC', hash: 'SHA-256' }, false, ['verify']);
    const ok = await crypto.subtle.verify('HMAC', k, b64urlBytes(token.slice(i + 1)), new TextEncoder().encode(body));
    if (!ok) return null;
    const p = JSON.parse(new TextDecoder().decode(b64urlBytes(body)));
    if (!(Number(p.e) > now())) return null;
    return { uid: Number(p.u), iat: Number(p.i) || 0 };
  } catch (e) { return null; }
}

/* the app user behind a bearer session, or null. Reads the app's own sessions/users rows, so
   signing out or a sess_after revoke takes effect here too. The row is the normal path; the signed
   token is the fallback for a deployment that never stored it (src/api.js sessionClaim). */
async function bearerUser(req, env) {
  const m = SESS_TOKEN.exec(req.headers.get('authorization') || '');
  if (!m) return { state: 'unauthorized' };
  const token = m[1];
  const hit = await appRow(env, 'SELECT s.expires_at, s.created_at, u.id, u.username, u.peer_id, u.sess_after FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?', [token]);
  if (!hit.ok) return { state: 'unavailable' };
  if (hit.row) {
    const row = hit.row;
    if (Number(row.expires_at) < now()) return { state: 'unauthorized' };
    if (Number(row.sess_after || 0) > Number(row.created_at || 0)) return { state: 'unauthorized' };
    return { state: 'ok', user: { id: Number(row.id), username: String(row.username || ''), peerId: Number(row.peer_id) || 0 } };
  }
  const claim = await sessionClaim(env, token);
  if (!claim) return { state: 'unauthorized' };
  const u = await appRow(env, 'SELECT id, username, peer_id, sess_after FROM users WHERE id = ?', [claim.uid]);
  if (!u.ok || !u.row) return { state: 'unauthorized' };
  if (Number(u.row.sess_after || 0) > Number(claim.iat || 0)) return { state: 'unauthorized' };
  return { state: 'ok', user: { id: Number(u.row.id), username: String(u.row.username || ''), peerId: Number(u.row.peer_id) || 0 } };
}

const LINK_COLS = `l.id AS link_id, l.user_id, l.account_id, l.device_id, l.state, l.created_at,
    l.last_verified_at, l.revoked_at, a.aci, a.pni, a.e164`;

async function activeLinkForUser(env, userId) {
  return await linkRead(env,
    `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id
      WHERE l.user_id = ? AND l.state = 'active' ORDER BY l.id DESC LIMIT 1`, [userId]);
}
async function latestLinkForUser(env, userId) {
  return await linkRead(env,
    `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id
      WHERE l.user_id = ? ORDER BY l.id DESC LIMIT 1`, [userId]);
}
async function activeLinkForAccount(env, accountId) {
  return await linkRead(env,
    `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id
      WHERE l.account_id = ? AND l.state = 'active' ORDER BY l.id DESC LIMIT 1`, [accountId]);
}
async function latestLinkForAccount(env, accountId) {
  return await linkRead(env,
    `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id
      WHERE l.account_id = ? ORDER BY l.id DESC LIMIT 1`, [accountId]);
}

/* the bridge account of this user's app-side peer, or 0. The only path to a `peer`. */
async function peerAccountIdForUser(env, userId) {
  const u = await appRow(env, 'SELECT peer_id FROM users WHERE id = ?', [userId]);
  const peerId = Number(u.row && u.row.peer_id) || 0;
  if (!peerId) return 0;
  const l = await activeLinkForUser(env, peerId);
  return l ? Number(l.account_id) : 0;
}

/* the pair this account is allowed to talk to, and why it is not there */
async function peerForUser(env, userId, ownAccountId) {
  const u = await appRow(env, 'SELECT peer_id FROM users WHERE id = ?', [userId]);
  const peerId = Number(u.row && u.row.peer_id) || 0;
  if (!peerId) return { peer: null, peerState: 'unpaired' };
  const l = await activeLinkForUser(env, peerId);
  if (!l) return { peer: null, peerState: 'peer_not_linked' };
  if (Number(l.account_id) === Number(ownAccountId)) return { peer: null, peerState: 'self' };
  return {
    peer: { e164: shownNumber(l.e164), aci: String(l.aci), deviceId: Number(l.device_id) || 1, appUserId: peerId },
    peerState: 'ok'
  };
}

function linkJson(row) {
  return {
    id: Number(row.link_id),
    state: String(row.state),
    createdAt: Number(row.created_at) || 0,
    lastVerifiedAt: Number(row.last_verified_at) || 0,
    revokedAt: Number(row.revoked_at) || null
  };
}

async function identityBody(env, user, link) {
  const p = await peerForUser(env, user.id, link.account_id);
  return {
    ok: true,
    /* false on every read: only the creation path sets it true, and it is the one thing a client
       needs to tell "I just made this account" from "I am resuming the one I had" */
    created: false,
    link: linkJson(link),
    app: { id: user.id, username: user.username },
    /* e164 is null for an account with no number, and the internal placeholder never appears here */
    account: { aci: String(link.aci), pni: String(link.pni), e164: shownNumber(link.e164), deviceId: Number(link.device_id) || 1 },
    peer: p.peer,
    peerState: p.peerState
  };
}

/* every error in this section carries a stable `code` next to the human `error`, so a client can
   branch on the code and never on a sentence. `extra` adds a machine-readable detail without
   changing the shape: details is the field a client may read to pick a screen. */
function codeError(code, status, message, extra) {
  const body = { error: code, code: code, message: message || code };
  if (extra) Object.keys(extra).forEach(function (k) { body[k] = extra[k]; });
  return j(body, status);
}

function randomHex(n) {
  const u = new Uint8Array(n);
  crypto.getRandomValues(u);
  let s = '';
  for (let i = 0; i < u.length; i++) s += (u[i] < 16 ? '0' : '') + u[i].toString(16);
  return s;
}

/* The account's number, when it is one a person could recognise. An account created by the identity
   path has no number at all: bridge_accounts.e164 is NOT NULL and UNIQUE, so it carries an internal
   placeholder instead (app:<userId>:<hex>), and that placeholder must never leave this file - not in
   a response, not on a screen, not in a comparison that decides who may talk to whom. */
function internalNumber(userId) { return 'app:' + Number(userId) + ':' + randomHex(4); }
function shownNumber(v) { return isE164(v) ? String(v) : null; }

/* The creation path: the app session is the identity, so a user with no bridge account gets one.

   No number is asked for and none is invented that could reach a phone: the account is keyed by an
   internal placeholder that is never shown, and the peer comes from bridge_links, never from a
   number. It creates and links in one step, once.

   What it deliberately does NOT do: create a device row (a device row holds the identity keys, and a
   placeholder there would make every message to this account undecryptable - the client uploads its
   real keys with POST /v1/registration, which keeps this link when the password is unchanged), or
   touch users.phone, which stays in the schema for a deployment that wants numbers and plays no part
   here. */
async function identityCreate(env, user, password, deviceId) {
  await ensureLinks(env);
  const minted = !password;
  const pass = minted ? randomHex(16) : password;
  const aci = crypto.randomUUID();
  const pni = crypto.randomUUID();
  const registrationId = 1 + Math.floor(Math.random() * 16000);
  const pniRegistrationId = 1 + Math.floor(Math.random() * 16000);

  let acc = null;
  try {
    const r = await q(env,
      'INSERT INTO bridge_accounts (e164, aci, pni, password, registration_id, pni_registration_id, fetches_messages, discoverable, created_at, last_seen_at) VALUES (?,?,?,?,?,?,?,?,?,?)',
      [internalNumber(user.id), aci, pni, pass, registrationId, pniRegistrationId, 1, 1, now(), now()]);
    acc = await one(env, 'SELECT * FROM bridge_accounts WHERE id = ?', [r.lastId]);
  } catch (e) {
    if (/unique|constraint/i.test(String(e && e.message || ''))) return codeError('identity_link_conflict', 409, 'could not allocate an account; try again');
    throw e;
  }

  let linkId = 0;
  try {
    const l = await q(env,
      'INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via, last_verified_at) VALUES (?,?,?,?,?,?,?)',
      [user.id, acc.id, deviceId, 'active', now(), 'app-session', now()]);
    linkId = l.lastId;
  } catch (e) {
    /* two creations raced: the partial unique index decides, not the read above. The account this
       request just made stays behind with no link and no device - unreachable, and never deleted,
       because deleting is not this route's business. */
    if (/unique|constraint/i.test(String(e && e.message || ''))) return codeError('identity_link_conflict', 409, 'this app account is already linked');
    throw e;
  }
  try { await q(env, 'UPDATE bridge_accounts SET user_id = ? WHERE id = ?', [user.id, acc.id]); } catch (e) {}

  const fresh = await activeLinkForUser(env, user.id);
  const made = fresh || await one(env, `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id WHERE l.id = ?`, [linkId]);
  const out = await identityBody(env, user, made);
  out.created = true;
  /* The one time a bridge password leaves this server, and only when the client did not bring its
     own: the native client authenticates with Basic and the app has to seed it into the store. It
     is minted here, belongs to the account this session just created, and is never returned again
     (no read, no resume, no whoami). A client that sends its own password gets nothing back. */
  if (minted) out.account.password = pass;
  return j(out);
}

/* The way back: a revoked link is re-opened on the account it named. Nothing is copied, nothing is
   minted, and no password is handed out - the client that revoked still holds the one it proved with,
   and a client that lost it lost the device keys with it, so a fresh password would open nothing. */
async function identityRelink(env, user, latest, deviceId) {
  const accountId = Number(latest.account_id);
  if (!accountId) return await identityCreate(env, user, '', deviceId);
  await ensureLinks(env);
  let linkId = 0;
  try {
    const r = await q(env,
      'INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via, last_verified_at) VALUES (?,?,?,?,?,?,?)',
      [user.id, accountId, deviceId, 'active', now(), 'app-session', now()]);
    linkId = r.lastId;
  } catch (e) {
    /* the partial unique index decides: someone re-linked in the same moment */
    if (/unique|constraint/i.test(String(e && e.message || ''))) return codeError('identity_link_conflict', 409, 'this app account is already linked');
    throw e;
  }
  try { await q(env, 'UPDATE bridge_accounts SET user_id = ? WHERE id = ?', [user.id, accountId]); } catch (e) {}
  const fresh = await activeLinkForUser(env, user.id);
  if (fresh) return j(await identityBody(env, user, fresh));
  const made = await one(env, `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id WHERE l.id = ?`, [linkId]);
  return j(await identityBody(env, user, made));
}

/* POST /v1/identity/session - resume, link with proof, or create. Idempotent. */
async function identityLink(req, env) {
  const who = await bearerUser(req, env);
  if (who.state === 'unavailable') return codeError('identity_unavailable', 503, 'the bridge cannot reach the app database');
  if (who.state !== 'ok') return codeError('app_session_invalid', 401, 'the app session is missing, expired or revoked');
  const user = who.user;

  let body = null;
  try { body = await req.json(); } catch (e) { body = null; }
  if (body === null || body === undefined) body = {};
  if (typeof body !== 'object' || Array.isArray(body)) return codeError('bad_body', 400, 'body must be an object');
  const e164 = body.e164 === undefined || body.e164 === null ? '' : String(body.e164).trim();
  const password = body.password === undefined || body.password === null ? '' : String(body.password);
  const deviceId = Number(body.deviceId) > 0 ? Math.floor(Number(body.deviceId)) : 1;
  /* the client is saying "the credential I had is gone, set this one". It only ever means anything
     on a link that already exists, and only the bearer's own link is read below. */
  const replacePassword = body.replacePassword === true;
  const hasE164 = !!e164;
  const hasPassword = !!password;
  if (hasE164 && !isE164(e164)) return codeError('bad_body', 400, 'e164 must be + and 7 to 15 digits');
  if (hasE164 && !hasPassword) return codeError('bad_body', 400, 'a proof is e164 and password together');
  /* two different things a password can be here: half of a proof (with an e164, for an account that
     already exists), or the credential a client brings for the account it is asking this server to
     create. The second one never needs an e164 - the number comes from the app account. */
  const hasProof = hasE164 && hasPassword;

  const active = await activeLinkForUser(env, user.id);
  if (active) {
    if (!hasPassword) {
      await q(env, 'UPDATE bridge_links SET last_verified_at = ? WHERE id = ?', [now(), active.link_id]);
      const fresh = await activeLinkForUser(env, user.id);
      return j(await identityBody(env, user, fresh || active));
    }
    if (hasE164 && String(active.e164) !== e164) return codeError('identity_account_mismatch', 409, 'this app account is linked to a different bridge account');
    const acc = await one(env, 'SELECT id, password FROM bridge_accounts WHERE id = ?', [active.account_id]);
    if (!acc || !eqStr(String(acc.password), password)) {
      /* The password is gone from the phone - a reinstall wipes the store it was kept in, while the
         link stays on the server - and without this the chat could never open again: the link is
         active, so the client is never asked to create one, and every registration needs a password
         nobody has.

         What authorizes it: the bearer, not the body. `active` was read for THIS app account
         (`activeLinkForUser(env, user.id)`), so the session that owns the link is the one account
         allowed to set its credential again. An e164 in the body proves nothing and is not read
         here. Nothing else moves: same row, same aci, same pni, same keys, so the other phone sees
         no change at all. A request without the flag is still a refusal. */
      if (!replacePassword || !acc) return codeError('identity_proof_invalid', 403, 'the bridge password does not match that account');
      await ensureLinks(env);
      await q(env, 'UPDATE bridge_accounts SET password = ? WHERE id = ?', [password, acc.id]);
      await credentialEvent(env, user, acc.id, active.link_id, deviceId);
      await q(env, 'UPDATE bridge_links SET last_verified_at = ? WHERE id = ?', [now(), active.link_id]);
      const replaced = await activeLinkForUser(env, user.id);
      return j(await identityBody(env, user, replaced || active));
    }
    await q(env, 'UPDATE bridge_links SET last_verified_at = ? WHERE id = ?', [now(), active.link_id]);
    const fresh = await activeLinkForUser(env, user.id);
    return j(await identityBody(env, user, fresh || active));
  }

  const latest = await latestLinkForUser(env, user.id);
  if (!hasPassword) {
    /* No active link and no proof. If this account has ever been linked, the link that was revoked is
       the account: it comes back exactly as it was (same aci, same pni, same device, same keys, same
       conversation), because a revoke says "this app account no longer names it", not "throw it
       away". A brand new account is made only when there is nothing to come back to. */
    if (latest) return await identityRelink(env, user, latest, deviceId);
    return await identityCreate(env, user, '', deviceId);
  }
  /* a password but no number: the client brought its own credential and wants an account made */
  if (!hasE164) return await identityCreate(env, user, password, deviceId);

  const acc = await one(env, 'SELECT * FROM bridge_accounts WHERE e164 = ?', [e164]);
  if (!acc) return codeError('bridge_account_unknown', 404, 'no bridge account for that number');
  if (!eqStr(String(acc.password), password)) return codeError('identity_proof_invalid', 403, 'the bridge password does not match that account');
  const taken = await activeLinkForAccount(env, acc.id);
  if (taken && Number(taken.user_id) !== Number(user.id)) return codeError('identity_link_conflict', 409, 'that bridge account is linked to another app account');

  let linkId = 0;
  try {
    await ensureLinks(env);
    const r = await q(env,
      'INSERT INTO bridge_links (user_id, account_id, device_id, state, created_at, created_via, last_verified_at) VALUES (?,?,?,?,?,?,?)',
      [user.id, acc.id, deviceId, 'active', now(), 'app-bearer', now()]);
    linkId = r.lastId;
  } catch (e) {
    /* two requests can race the two proofs; the partial unique indexes are what decide, not a read
       that happened a moment earlier */
    if (/unique|constraint/i.test(String(e && e.message || ''))) return codeError('identity_link_conflict', 409, 'that bridge account or this app account is already linked');
    throw e;
  }
  /* the mirror column is for a human reading the table; nothing authorizes on it */
  try { await q(env, 'UPDATE bridge_accounts SET user_id = ? WHERE id = ?', [user.id, acc.id]); } catch (e) {}
  const fresh = await activeLinkForUser(env, user.id);
  if (fresh) return j(await identityBody(env, user, fresh));
  const made = await one(env, `SELECT ${LINK_COLS} FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id WHERE l.id = ?`, [linkId]);
  return j(await identityBody(env, user, made));
}

/* GET /v1/identity/session - the state, no proof, one query. */
async function identityState(req, env) {
  const who = await bearerUser(req, env);
  if (who.state === 'unavailable') return codeError('identity_unavailable', 503, 'the bridge cannot reach the app database');
  if (who.state !== 'ok') return codeError('app_session_invalid', 401, 'the app session is missing, expired or revoked');
  const user = who.user;
  const active = await activeLinkForUser(env, user.id);
  if (active) return j(await identityBody(env, user, active));
  const latest = await latestLinkForUser(env, user.id);
  return latest
    ? codeError('identity_link_revoked', 409, 'the link was revoked; link again with the bridge password')
    : codeError('identity_not_linked', 409, 'no bridge account is linked to this app account yet');
}

/* DELETE /v1/identity/session - revoke. State, never a deleted row; the bridge account itself is
   not touched, so its keys, devices, envelopes and password stay exactly where they were. */
async function identityRevoke(req, env) {
  const who = await bearerUser(req, env);
  if (who.state === 'unavailable') return codeError('identity_unavailable', 503, 'the bridge cannot reach the app database');
  if (who.state !== 'ok') return codeError('app_session_invalid', 401, 'the app session is missing, expired or revoked');
  const user = who.user;
  const active = await activeLinkForUser(env, user.id);
  if (!active) return j({ ok: true, revoked: false });
  await ensureLinks(env);
  const r = await q(env, "UPDATE bridge_links SET state = 'revoked', revoked_at = ?, revoked_reason = ? WHERE id = ? AND state = 'active'", [now(), 'app-revoke', active.link_id]);
  const after = await one(env, 'SELECT id, state, created_at, last_verified_at, revoked_at FROM bridge_links WHERE id = ?', [active.link_id]);
  return j({ ok: true, revoked: r.changes === 1, link: after ? linkJson({ link_id: after.id, state: after.state, created_at: after.created_at, last_verified_at: after.last_verified_at, revoked_at: after.revoked_at }) : null });
}

async function whoami(req, env) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  await q(env, 'UPDATE bridge_accounts SET last_seen_at = ? WHERE id = ?', [now(), a.acc.id]);

  /* The other account, now read from the link chain instead of guessed. `peer` is the e164 the
     conversation may open on, and it is null unless: this account is actively linked to an app
     user, that user has a paired peer, and the peer's app account has an active link to a
     different bridge account. Anything less is "no conversation", never "some account". */
  let peer = null;
  let peerState = 'unpaired';
  let linkOut = { state: 'none', appUserId: null, linkId: null };
  const link = await activeLinkForAccount(env, a.acc.id);
  if (link) {
    linkOut = { state: 'active', appUserId: Number(link.user_id), linkId: Number(link.link_id) };
    const p = await peerForUser(env, Number(link.user_id), a.acc.id);
    peer = p.peer;
    peerState = p.peerState;
  } else {
    const revoked = await latestLinkForAccount(env, a.acc.id);
    if (revoked) {
      linkOut = { state: 'revoked', appUserId: Number(revoked.user_id), linkId: Number(revoked.link_id) };
      peerState = 'unpaired';
    }
  }

  return j({
    uuid: a.acc.aci, pni: a.acc.pni,
    /* an account created by the identity path has no number: null, never the internal placeholder */
    number: shownNumber(a.acc.e164),
    peer: peer ? shownNumber(peer.e164) : null,
    /* the peer's ACI, so a client can open the conversation when neither side has a number */
    peerAci: peer ? String(peer.aci) : null,
    link: linkOut,
    peerState: peerState,
    usernameHash: null, entitlements: null
  });
}

/* BRIDGE-DESIGN.md §3.4 — PUT /v2/keys?identity=aci|pni */
async function putKeys(req, env, url) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  const identity = (url.searchParams.get('identity') || 'aci').toLowerCase();
  if (identity !== 'aci' && identity !== 'pni') return j({ error: 'identity must be aci or pni' }, 400);
  let body = null;
  try { body = await req.json(); } catch (e) { return j({ error: 'bad body' }, 400); }
  const dev = a.dev;
  const signed = body.signedPreKey || null;
  const pqLast = body.pqLastResortPreKey || null;
  if (signed && identity === 'aci') {
    await q(env, 'UPDATE bridge_devices SET signed_pre_key = ? WHERE id = ?', [JSON.stringify(signed), dev.id]);
  }
  if (pqLast && identity === 'aci') {
    await q(env, 'UPDATE bridge_devices SET pq_last_resort_key = ? WHERE id = ?', [JSON.stringify(pqLast), dev.id]);
  }
  await putKey(env, dev, identity, 'signed', signed);
  await putKey(env, dev, identity, 'pq_last_resort', pqLast);
  /* one-time prekeys: replace the unused set for this identity and kind */
  const ec = Array.isArray(body.preKeys) ? body.preKeys : [];
  const pq = Array.isArray(body.pqPreKeys) ? body.pqPreKeys : [];
  const stmts = [];
  if (ec.length) {
    stmts.push({ sql: 'DELETE FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ? AND used_at IS NULL', args: [dev.id, identity, 'ec'] });
    for (const k of ec) {
      stmts.push({ sql: 'INSERT INTO bridge_prekeys (device_row_id, identity, kind, key_id, public_key, signature, created_at) VALUES (?,?,?,?,?,?,?)',
        args: [dev.id, identity, 'ec', Number(k.keyId), String(k.publicKey || ''), null, now()] });
    }
  }
  if (pq.length) {
    stmts.push({ sql: 'DELETE FROM bridge_prekeys WHERE device_row_id = ? AND identity = ? AND kind = ? AND used_at IS NULL', args: [dev.id, identity, 'pq'] });
    for (const k of pq) {
      stmts.push({ sql: 'INSERT INTO bridge_prekeys (device_row_id, identity, kind, key_id, public_key, signature, created_at) VALUES (?,?,?,?,?,?,?)',
        args: [dev.id, identity, 'pq', Number(k.keyId), String(k.publicKey || ''), k.signature ? String(k.signature) : null, now()] });
    }
  }
  if (stmts.length) await batch(env, stmts);
  return empty(200);
}

/* BRIDGE-DESIGN.md §3.4 — GET /v2/keys/{identifier}/{deviceSpecifier} */
async function getKeys(req, env, identifier, deviceSpecifier) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  const found = await accountByServiceId(env, decodeURIComponent(identifier || ''));
  const acc = found.acc;
  if (!acc) return empty(404);
  const identity = found.identity;
  const devices = deviceSpecifier === '*'
    ? (await q(env, 'SELECT * FROM bridge_devices WHERE account_id = ? ORDER BY device_id', [acc.id])).rows
    : (await q(env, 'SELECT * FROM bridge_devices WHERE account_id = ? AND device_id = ?', [acc.id, Number(deviceSpecifier) || 1])).rows;
  if (!devices.length) return empty(404);

  const out = [];
  for (const dev of devices) {
    const signed = await signedPrekeyFor(env, dev, identity);
    const ec = await takePrekey(env, dev.id, identity, 'ec');
    const pq = await takePrekey(env, dev.id, identity, 'pq');
    const entry = { deviceId: dev.device_id, registrationId: identity === 'pni' ? acc.pni_registration_id : acc.registration_id };
    if (signed) entry.signedPreKey = signed;
    if (ec) entry.preKey = { keyId: ec.key_id, publicKey: ec.public_key };
    if (pq) entry.pqPreKey = { keyId: pq.key_id, publicKey: pq.public_key, signature: pq.signature };
    out.push(entry);
  }
  return j({
    identityKey: identity === 'pni' ? devices[0].pni_identity_key : devices[0].aci_identity_key,
    devices: out
  });
}

/* BRIDGE-DESIGN.md §3.5 — PUT /v1/messages/{destination}?story=false */
async function sendMessage(req, env, url, destination, ctx) {
  const a = await auth(req, env);
  if (!a) return empty(401);   /* also the trigger for the client's sealed-sender fallback */
  let body = null;
  try { body = await req.json(); } catch (e) { return j({ error: 'bad body' }, 400); }
  const found = await accountByServiceId(env, decodeURIComponent(destination || ''));
  const dest = found.acc;
  if (!dest) return empty(404);

  /* the destination has to be this account's peer once a link exists on either side. Before any
     link exists this is the old behaviour exactly, so a deployment that has not linked yet does
     not lose its sends; after the first link, an account can only reach the person it is paired
     with, and a linked account cannot be reached by a stranger. */
  if (Number(dest.id) !== Number(a.acc.id)) {
    const myLink = await activeLinkForAccount(env, a.acc.id);
    const destLink = await activeLinkForAccount(env, dest.id);
    if (myLink || destLink) {
      const allowed = !!myLink
        && (await peerAccountIdForUser(env, Number(myLink.user_id))) === Number(dest.id)
        && !!destLink;
      if (!allowed) return codeError('peer_not_authorized', 403, 'the destination is not this account\'s peer');
    }
  }
  const destDevices = (await q(env, 'SELECT device_id FROM bridge_devices WHERE account_id = ?', [dest.id])).rows.map(r => Number(r.device_id));
  const messages = Array.isArray(body && body.messages) ? body.messages : [];
  if (!messages.length) return j({ error: 'no messages' }, 400);
  const extra = [];
  for (const m of messages) {
    const d = Number(m.destinationDeviceId) || 1;
    if (destDevices.indexOf(d) < 0 && extra.indexOf(d) < 0) extra.push(d);
  }
  if (extra.length) return j({ missingDevices: [], extraDevices: extra }, 409);

  const ts = Number(body.timestamp) || now();
  const stmts = [];
  for (const m of messages) {
    const type = Number(m.type) || 1;
    const content = b64ToBytes(m.content || '');
    if (!content.length) return j({ error: 'empty content' }, 400);
    stmts.push({ sql: 'INSERT INTO bridge_envelopes (destination_account, destination_device, source_aci, source_device, type, content, client_timestamp, server_timestamp, server_guid, urgent, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)',
      args: [dest.id, Number(m.destinationDeviceId) || 1, a.acc.aci, a.deviceId, type, content, ts, now(), crypto.randomUUID(), (body && body.urgent === false) ? 0 : 1, now()] });
  }
  stmts.push({ sql: 'UPDATE bridge_accounts SET last_seen_at = ? WHERE id = ?', args: [now(), a.acc.id] });
  const done = await batch(env, stmts);
  /* the envelopes are stored; the push is a hint and must never fail the send */
  const lastEnvelopeId = done.length >= messages.length ? done[messages.length - 1].lastId : 0;
  const push = pushToAccount(env, dest.id, lastEnvelopeId).catch(() => 0);
  if (ctx && typeof ctx.waitUntil === 'function') ctx.waitUntil(push); else await push;
  return j({ needsSync: false });
}

/* ---------- push (BRIDGE-DESIGN.md §7.1) ----------
   Data-only and content-free: one push per send, carrying no text, no sender and no id the phone
   needs. The phone wakes, pulls the queue and decrypts, so the server still never knows what a
   message says, and a lost push costs latency, never a message - the queue is the source of truth
   and nothing leaves it before an ack.

   Firebase's HTTP v1 API wants an OAuth2 access token from a service account: a JWT signed RS256
   with that account's private key. WebCrypto signs it, so there is no library and no npm step. */
let fcmCache = { token: '', exp: 0 };

function pemToPkcs8(pem) {
  /* a key that was pasted into a dashboard arrives with literal backslash-n where the newlines
     were; both shapes have to reach the same bytes */
  const body = String(pem || '').replace(/-----[^-]+-----/g, '').replace(/\\n/g, '').replace(/\s+/g, '');
  const bin = atob(body);
  const u = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
  return u.buffer;
}
function b64url(u) {
  return bytesToB64(u).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function fcmAccessToken(env) {
  if (!env.FCM_PROJECT_ID || !env.FCM_CLIENT_EMAIL || !env.FCM_PRIVATE_KEY) return '';
  if (fcmCache.token && fcmCache.exp > now() + 60000) return fcmCache.token;
  const iat = Math.floor(now() / 1000);
  const header = b64url(new TextEncoder().encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = b64url(new TextEncoder().encode(JSON.stringify({
    iss: env.FCM_CLIENT_EMAIL,
    scope: 'https://www.googleapis.com/auth/firebase.messaging',
    aud: 'https://oauth2.googleapis.com/token',
    iat: iat,
    exp: iat + 3600
  })));
  const key = await crypto.subtle.importKey('pkcs8', pemToPkcs8(env.FCM_PRIVATE_KEY),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(header + '.' + claims));
  const assertion = header + '.' + claims + '.' + b64url(new Uint8Array(sig));
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=' + encodeURIComponent(assertion)
  });
  const d = await res.json().catch(() => ({}));
  if (!d || !d.access_token) return '';
  fcmCache = { token: d.access_token, exp: now() + (Number(d.expires_in) || 3600) * 1000 };
  return fcmCache.token;
}

/* one push per destination account per send, whatever the number of envelopes */
async function pushToAccount(env, accountId, envelopeId) {
  if (!env.FCM_PROJECT_ID) return 0;
  const row = await one(env, 'SELECT token FROM bridge_push_tokens WHERE account_id = ?', [accountId]);
  if (!row || !row.token) return 0;
  const at = await fcmAccessToken(env);
  if (!at) return 0;
  const res = await fetch('https://fcm.googleapis.com/v1/projects/' + encodeURIComponent(env.FCM_PROJECT_ID) + '/messages:send', {
    method: 'POST',
    headers: { authorization: 'Bearer ' + at, 'content-type': 'application/json' },
    body: JSON.stringify({
      message: {
        token: row.token,
        data: { type: 'message', envelopeId: String(envelopeId || '') },
        /* normal, not high: a high-priority push makes Android wake the app harder, and it also
           unlocks the client's "you may have messages" fallback notification, which a health app
           must never show. Delivery still works; the queue long-poll is the safety net. */
        android: { priority: 'normal' }
      }
    })
  });
  if (res.status !== 200) {
    let txt = '';
    try { txt = await res.text(); } catch (e) { txt = ''; }
    /* a token Firebase no longer knows is worse than none: it costs a round trip on every send */
    if (res.status === 404 || /UNREGISTERED|INVALID_ARGUMENT/.test(txt)) {
      await q(env, 'DELETE FROM bridge_push_tokens WHERE account_id = ?', [accountId]);
    }
  }
  return res.status;
}

const sleep = (ms) => new Promise(r => setTimeout(r, ms));

/* BRIDGE-DESIGN.md §3.6 — GET /v1/queue?timeout=… : the socket, replaced by a long poll. */
async function queue(req, env, url) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  let secs = Number(url.searchParams.get('timeout'));
  if (!Number.isFinite(secs) || secs < 0) secs = 0;
  secs = Math.min(secs, 25);           /* the Worker's subrequest budget is the cap */
  const deadline = now() + secs * 1000;
  for (;;) {
    const row = await one(env, 'SELECT * FROM bridge_envelopes WHERE destination_account = ? AND destination_device = ? AND acked_at IS NULL ORDER BY id LIMIT 1',
      [a.acc.id, a.deviceId]);
    if (row) {
      if (!row.delivered_at) await q(env, 'UPDATE bridge_envelopes SET delivered_at = ? WHERE id = ? AND delivered_at IS NULL', [now(), row.id]);
      const body = encodeEnvelope(row, a.acc.aci);
      return j({
        id: row.id,
        verb: 'PUT',
        path: '/api/v1/message',
        headers: { 'X-Signal-Timestamp': String(row.server_timestamp) },
        body: bytesToB64(body)
      });
    }
    if (now() >= deadline) return empty(204);
    await sleep(1000);
  }
}

/* BRIDGE-DESIGN.md §3.6 — POST /v1/queue/ack */
async function ack(req, env) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  let body = null;
  try { body = await req.json(); } catch (e) { return j({ error: 'bad body' }, 400); }
  const id = Number(body && body.id);
  if (!Number.isFinite(id)) return j({ error: 'id required' }, 400);
  await q(env, 'UPDATE bridge_envelopes SET acked_at = ? WHERE id = ? AND destination_account = ? AND acked_at IS NULL', [now(), id, a.acc.id]);
  return j({});
}

/* The client's FCM token can rotate (FcmRefreshJob). Registration stores one; this is the refresh
   route, so a new token does not need a re-registration. */
async function putPushToken(req, env) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  let body = null;
  try { body = await req.json(); } catch (e) { return j({ error: 'bad body' }, 400); }
  const token = body && (body.token || body.gcmRegistrationId);
  if (!token || String(token).length > 4096) return j({ error: 'token required' }, 400);
  await q(env, 'INSERT INTO bridge_push_tokens (account_id, token, updated_at) VALUES (?,?,?) ON CONFLICT(account_id) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at',
    [a.acc.id, String(token), now()]);
  return j({ ok: true });
}

/* ---------- attachments (docs/bridge-identity-contract.md §11) ----------
   The client encrypts a file, uploads the bytes, and sends the key inside the message it already
   sends. Nothing here reads the bytes: they arrive encrypted and leave byte for byte as they came,
   and no route in this file ever deletes one - an attachment goes away when its owner's client says
   so, not when a timer or a request says so.

   Where they live: R2 when the deployment binds a bucket, KV otherwise. KV tops out at 25 MiB per
   value, so the ceiling follows the store; ATTACH_MAX_BYTES overrides it either way. */
const ATT_KEY = /^[0-9a-f]{64}$/;
const ATT_KV_MAX = 25 * 1024 * 1024;
const ATT_R2_MAX = 100 * 1024 * 1024;

function attachStore(env) {
  const r2 = env && (env.ATTACHMENTS || env.R2 || env.BUCKET);
  if (r2 && typeof r2.put === 'function' && typeof r2.get === 'function' && typeof r2.head === 'function') {
    return {
      kind: 'r2',
      max: Number(env.ATTACH_MAX_BYTES) || ATT_R2_MAX,
      get: async (k) => { const o = await r2.get(k); return o ? { bytes: await o.arrayBuffer(), size: Number(o.size) } : null; },
      head: async (k) => { const o = await r2.head(k); return o ? Number(o.size) : null; },
      put: async (k, v) => { await r2.put(k, v); },
      del: async (k) => { await r2.delete(k); }
    };
  }
  const kv = env && env.MEDIA;
  if (kv && typeof kv.put === 'function' && typeof kv.get === 'function') {
    return {
      kind: 'kv',
      max: Number(env.ATTACH_MAX_BYTES) || ATT_KV_MAX,
      get: async (k) => { const v = await kv.get(k, 'arrayBuffer'); return v ? { bytes: v, size: (v.byteLength || v.length || 0) } : null; },
      head: async (k) => { const v = await kv.get(k, 'arrayBuffer'); return v ? (v.byteLength || v.length || 0) : null; },
      put: async (k, v) => { await kv.put(k, v); },
      del: async (k) => { await kv.delete(k); }
    };
  }
  return null;
}

/* the key is the address of two objects: the bytes, and the row that says how long they are and
   whose upload this is. Nothing else about an attachment is stored. */
const attBytesKey = (k) => 'att/' + k + '/b';
const attMetaKey = (k) => 'att/' + k + '/m';
const attEnc = new TextEncoder();

async function attMeta(store, key) {
  const o = await store.get(attMetaKey(key));
  if (!o) return null;
  try { return JSON.parse(new TextDecoder().decode(new Uint8Array(o.bytes))); } catch (e) { return null; }
}
async function attMetaPut(store, key, meta) {
  await store.put(attMetaKey(key), attEnc.encode(JSON.stringify(meta)));
}

/* 1. the form: the client says how many bytes it has, and gets a key back. The key is ours, not the
   client's: 256 random bits, so a URL is unguessable and no request can choose one. */
async function attForm(req, env, url) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  const store = attachStore(env);
  if (!store) return codeError('storage_unavailable', 503, 'no attachment store is bound');
  const raw = url.searchParams.get('uploadLength');
  const len = Number(raw);
  if (!raw || !Number.isFinite(len) || Math.floor(len) !== len || len <= 0) {
    return codeError('upload_length_invalid', 400, 'uploadLength must be a positive whole number of bytes');
  }
  if (len > store.max) return codeError('attachment_too_large', 413, 'attachment over the ' + store.max + ' byte limit', { max: store.max });
  const key = randomHex(32);
  await attMetaPut(store, key, { len: len, owner: Number(a.acc.id), aci: a.acc.aci, created: now(), done: 0 });
  return j({ cdn: 2, key: key, headers: {}, signedUploadLocation: '/v1/cdn/' + key });
}

/* the upload is the account's own: the password proves it, and the key must be one this account
   asked for. A key that belongs to somebody else answers 403 whether or not it exists. */
async function attOwned(req, env, key) {
  const a = await auth(req, env);
  if (!a) return { error: empty(401) };
  const store = attachStore(env);
  if (!store) return { error: codeError('storage_unavailable', 503, 'no attachment store is bound') };
  if (!ATT_KEY.test(key)) return { error: empty(404) };
  const meta = await attMeta(store, key);
  if (!meta) return { error: empty(404) };
  if (Number(meta.owner) !== Number(a.acc.id)) return { error: empty(403) };
  return { store: store, meta: meta, acc: a.acc };
}

/* 2. starting the upload: the app posts with an empty body and follows Location. A client that
   posts the bytes straight to this address instead is not left thinking it uploaded something: when
   a body is there, it is the upload, and it is stored the same way the resume PUT stores it. */
async function cdnStart(req, env, key) {
  const o = await attOwned(req, env, key);
  if (o.error) return o.error;
  const total = Number(o.meta.len);
  const clHeader = req.headers.get('content-length');
  const hasBody = clHeader === null ? !!req.body : Number(clHeader) > 0;
  if (hasBody) {
    if (clHeader !== null && Number(clHeader) > total) return codeError('attachment_length_mismatch', 400, 'body is longer than uploadLength');
    const buf = await req.arrayBuffer();
    if (!buf || buf.byteLength !== total) return codeError('attachment_length_mismatch', 400, 'body length does not match uploadLength');
    await o.store.put(attBytesKey(key), buf);
    await attMetaPut(o.store, key, Object.assign({}, o.meta, { done: now() }));
  }
  return new Response(null, { status: 200, headers: { location: '/v1/cdn/' + key + '/resume', 'cache-control': 'no-store' } });
}

/* 3. the upload itself: the query form (bytes, an asterisk, a slash, the length) asks how much
   arrived; the span form (bytes 0-(len-1)/len) sends it.
   This client sends the file in one PUT, so a span that does not start at zero is refused with the
   length we hold - the honest answer for a store that keeps whole objects, not fragments. */
async function cdnResume(req, env, key) {
  const o = await attOwned(req, env, key);
  if (o.error) return o.error;
  const store = o.store, meta = o.meta, total = Number(meta.len);

  const cr = String(req.headers.get('content-range') || '').trim();
  const ask = /^bytes\s+\*\/(\d+)$/i.exec(cr);
  if (ask) {
    const have = await store.head(attBytesKey(key));
    if (have !== null && have === total) return empty(200);
    const h = { 'cache-control': 'no-store' };
    /* nothing has arrived yet: no Range, which is how a client knows to start at zero */
    if (have && have > 0) h.range = 'bytes=0-' + (have - 1);
    return new Response(null, { status: 308, headers: h });
  }

  const span = /^bytes\s+(\d+)-(\d+)\/(\d+)$/i.exec(cr);
  if (!span) return codeError('content_range_invalid', 400, 'Content-Range must be bytes */len or bytes a-b/len');
  const start = Number(span[1]), end = Number(span[2]), declared = Number(span[3]);
  if (declared !== total) return new Response(null, { status: 416, headers: { 'content-range': 'bytes */' + total } });
  if (start !== 0 || end !== total - 1) {
    const have = await store.head(attBytesKey(key));
    const h = { 'content-range': 'bytes */' + total };
    if (have && have > 0) h.range = 'bytes=0-' + (have - 1);
    return new Response(null, { status: 416, headers: h });
  }
  /* a body bigger than the form declared is refused before it is read into memory */
  const cl = Number(req.headers.get('content-length') || 0);
  if (cl && cl > total) return codeError('attachment_length_mismatch', 400, 'body is longer than uploadLength');

  const buf = await req.arrayBuffer();
  if (!buf || buf.byteLength !== total) return codeError('attachment_length_mismatch', 400, 'body length does not match uploadLength');
  await store.put(attBytesKey(key), buf);
  await attMetaPut(store, key, Object.assign({}, meta, { done: now() }));
  return empty(200);
}

/* 4. download: the key in the URL is the whole proof. The app fetches with no headers at all, so
   the capability has to be the URL; 256 random bits is what makes that safe, and a key that was
   never issued answers 404 rather than an empty body. The bytes are handed back untouched. */
async function attDownload(req, env, key) {
  const store = attachStore(env);
  if (!store) return codeError('storage_unavailable', 503, 'no attachment store is bound');
  if (!ATT_KEY.test(key)) return new Response('Not found', { status: 404, headers: { 'content-type': 'text/plain' } });
  const meta = await attMeta(store, key);
  if (!meta) return new Response('Not found', { status: 404, headers: { 'content-type': 'text/plain' } });
  const o = await store.get(attBytesKey(key));
  if (!o) return new Response('Not found', { status: 404, headers: { 'content-type': 'text/plain' } });
  const bytes = new Uint8Array(o.bytes);
  const len = bytes.byteLength;
  const headers = {
    'content-type': 'application/octet-stream',
    'accept-ranges': 'bytes',
    'cache-control': 'private, no-store',
    'x-content-type-options': 'nosniff'
  };
  const rh = String(req.headers.get('range') || '').trim();
  const r = /^bytes=(\d*)-(\d*)$/.exec(rh);
  if (r && (r[1] !== '' || r[2] !== '')) {
    let start, end;
    if (r[1] === '') {
      const n = Number(r[2]);
      if (!n) return new Response(null, { status: 416, headers: { 'content-range': 'bytes */' + len } });
      start = Math.max(0, len - n); end = len - 1;
    } else {
      start = Number(r[1]); end = r[2] === '' ? len - 1 : Math.min(Number(r[2]), len - 1);
    }
    if (!(start >= 0) || start >= len || end < start) {
      return new Response(null, { status: 416, headers: { 'content-range': 'bytes */' + len } });
    }
    headers['content-range'] = 'bytes ' + start + '-' + end + '/' + len;
    headers['content-length'] = String(end - start + 1);
    return new Response(bytes.slice(start, end + 1), { status: 206, headers: headers });
  }
  headers['content-length'] = String(len);
  return new Response(bytes, { status: 200, headers: headers });
}

/* ---------- router ---------- */
export default {
  async fetch(req, env, ctx) {
    const url = new URL(req.url);
    const p = url.pathname;
    const m = req.method;

    /* passkeys: the four /v1/passkey routes, and the asset links file Android checks before it will
       hand a credential to the app. Both are answered before the database guard: the file is static
       and a deployment without a database should still be able to say who its app is. */
    if (p.startsWith('/v1/passkey/') || p === '/.well-known/assetlinks.json') {
      if (!env || !env.RP_ID || !env.RP_ORIGIN) return j({ error: 'passkeys not configured' }, 503);
      /* the app's own database (D1): the account a passkey belongs to is the account whose session
         issued the request, and those sessions live there, not in the bridge's Turso database.
         appDb is the same accessor the identity routes use - one way into the app's tables. */
      const app = appDb(env) || {
        /* an unbound deployment keeps the block's own behaviour: the throw happens inside a query,
           where webauthn's handler turns it into 503 not-ready, not at mount time */
        all: async () => { throw new Error('app database not bound'); },
        run: async () => { throw new Error('app database not bound'); }
      };
      const passkeys = passkeyRoutes({
        q: (sql, args) => q(env, sql, args),
        one: (sql, args) => one(env, sql, args),
        json: j,
        app: app,
        rpId: env.RP_ID,
        origin: env.RP_ORIGIN,
        android: {
          packageName: env.ANDROID_PACKAGE,
          fingerprints: String(env.ANDROID_SHA256_RELEASE || '').split(',').map(x => x.trim()).filter(Boolean)
        }
      });
      return await passkeys(req, env, url);
    }

    if (!env || !env.TURSO_URL || !env.TURSO_TOKEN) return j({ error: 'database not configured' }, 500);
    try {
      if (p === '/ping') return new Response('OK', { status: 200, headers: { 'content-type': 'text/plain' } });
      if (p === '/v1/keepalive') return empty(200);

      if (p === '/v1/verification/session' && m === 'POST') return await createSession(req, env);
      let vs = /^\/v1\/verification\/session\/([^/]+)$/.exec(p);
      if (vs && m === 'GET') return await getSession(env, decodeURIComponent(vs[1]));
      if (vs && m === 'PATCH') return await patchSession(req, env, decodeURIComponent(vs[1]));
      let vc = /^\/v1\/verification\/session\/([^/]+)\/code$/.exec(p);
      if (vc && m === 'POST') return await requestCode(env, decodeURIComponent(vc[1]));
      if (vc && m === 'PUT') return await submitCode(req, env, decodeURIComponent(vc[1]));

      if (p === '/v1/registration' && m === 'POST') return await registration(req, env);
      if (p === '/v1/identity/session') {
        if (m === 'POST') return await identityLink(req, env);
        if (m === 'GET') return await identityState(req, env);
        if (m === 'DELETE') return await identityRevoke(req, env);
        return codeError('method_not_allowed', 405, 'use GET, POST or DELETE');
      }
      if (p === '/v1/accounts/whoami' && m === 'GET') return await whoami(req, env);
      if (p === '/v1/accounts/attributes' && m === 'PUT') {
        const a = await auth(req, env);
        if (!a) return empty(401);
        return empty(200);
      }
      if (p === '/v1/devices/capabilities' && m === 'PUT') {
        const a = await auth(req, env);
        if (!a) return empty(401);
        return empty(200);
      }
      if (p === '/v2/keys' && m === 'PUT') return await putKeys(req, env, url);
      let km = /^\/v2\/keys\/([^/]+)\/([^/]+)$/.exec(p);
      if (km && m === 'GET') return await getKeys(req, env, km[1], km[2]);

      if (p === '/v1/messages/multi_recipient') return j({ error: 'groups are out of scope' }, 400);
      let sm = /^\/v1\/messages\/(.+)$/.exec(p);
      if (sm && m === 'PUT') return await sendMessage(req, env, url, sm[1], ctx);

      if (p === '/v1/push/token' && m === 'POST') return await putPushToken(req, env);
      /* attachments: the form, the upload, the download (docs/bridge-identity-contract.md §11) */
      if (p === '/v4/attachments/form/upload' && m === 'POST') return await attForm(req, env, url);
      let cdn = /^\/v1\/cdn\/([^/]+)$/.exec(p);
      if (cdn && m === 'POST') return await cdnStart(req, env, decodeURIComponent(cdn[1]));
      let cdnR = /^\/v1\/cdn\/([^/]+)\/resume$/.exec(p);
      if (cdnR && m === 'PUT') return await cdnResume(req, env, decodeURIComponent(cdnR[1]));
      let dl = /^\/attachments\/([^/]+)$/.exec(p);
      if (dl && (m === 'GET' || m === 'HEAD')) return await attDownload(req, env, decodeURIComponent(dl[1]));
      if (p === '/v1/queue' && m === 'GET') return await queue(req, env, url);
      if (p === '/v1/queue/ack' && m === 'POST') return await ack(req, env);

      if (/^\/v1\/profile\/.+/.test(p)) return empty(404);
      if (p === '/v1/storage/auth' && m === 'GET') {
        const a = await auth(req, env);
        if (!a) return empty(401);
        return j({ username: a.acc.aci, password: a.acc.password });
      }
      if (p === '/v1/storage/manifest') return empty(404);

      if (p.startsWith('/v1/') || p.startsWith('/v2/') || p.startsWith('/v3/') || p.startsWith('/v4/')) return j({ error: 'not found' }, 404);
      return new Response('Not found', { status: 404, headers: { 'content-type': 'text/plain' } });
    } catch (e) {
      /* BRIDGE-DESIGN.md §7.3 / B11: a status and nothing else. No body, no ids, no source. */
      return j({ error: 'server error' }, 500);
    }
  }
};
