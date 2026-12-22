/* Phone Health — bridge worker.
   BRIDGE-DESIGN.md §3, §4. Speaks the request-shaped half of Signal-Server's API
   (the half that carries messages and keys) over plain HTTPS, on its own origin.

   It stores and serves key material and ciphertext. It never holds a message key,
   never decrypts anything, and never reads a body into a log line.

   Deployed as its own worker (`phone-health-bridge`), not on the web app's worker,
   so the disguise's code path is untouched.
*/

const JH = { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' };
const j = (o, s) => new Response(JSON.stringify(o), { status: s || 200, headers: JH });
const empty = (s) => new Response(null, { status: s || 200 });
const now = () => Date.now();

/* ---------- Turso (libSQL over the Hrana HTTP pipeline) ----------
   Same wire shape the web app already uses (src/api.js tursoStmt), kept local so this
   module has no imports: the worker is uploaded as one file. */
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
  if (!isE164(a.username)) return j({ error: 'number required as basic-auth username' }, 400);
  const e164 = a.username;
  const password = a.password;
  const attrs = (body && body.accountAttributes) || {};
  const registrationId = Number(attrs.registrationId);
  const pniRegistrationId = Number(attrs.pniRegistrationId);
  if (!Number.isFinite(registrationId) || !Number.isFinite(pniRegistrationId)) return j({ error: 'registration ids required' }, 422);
  if (!body || !body.aciIdentityKey || !body.pniIdentityKey) return j({ error: 'identity keys required' }, 422);

  let acc = await one(env, 'SELECT * FROM bridge_accounts WHERE e164 = ?', [e164]);
  const reregistration = !!acc;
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

  const token = body.gcmToken && (body.gcmToken.gcmRegistrationId || body.gcmToken.gcmToken);
  if (token) {
    await q(env, 'INSERT INTO bridge_push_tokens (account_id, token, updated_at) VALUES (?,?,?) ON CONFLICT(account_id) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at',
      [acc.id, String(token), now()]);
  }

  return j({
    uuid: acc.aci,
    pni: acc.pni,
    number: acc.e164,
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

async function whoami(req, env) {
  const a = await auth(req, env);
  if (!a) return empty(401);
  await q(env, 'UPDATE bridge_accounts SET last_seen_at = ? WHERE id = ?', [now(), a.acc.id]);

  /* The other account on this server. The bridge is two people and a third registration is
     refused, so "not me" is the whole answer; if more than one ever exists, the one this account
     has received envelopes from wins and the oldest breaks the tie. Additive field: a client that
     does not read `peer` sees exactly the body it saw before. */
  const other = await one(env,
    `SELECT e164 FROM bridge_accounts
      WHERE id != ?
      ORDER BY (SELECT count(*) FROM bridge_envelopes e WHERE e.destination_account = bridge_accounts.id) DESC,
               created_at ASC
      LIMIT 1`, [a.acc.id]);

  return j({ uuid: a.acc.aci, pni: a.acc.pni, number: a.acc.e164, peer: other ? other.e164 : null, usernameHash: null, entitlements: null });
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
  const body = String(pem || '').replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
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

/* ---------- router ---------- */
export default {
  async fetch(req, env, ctx) {
    const url = new URL(req.url);
    const p = url.pathname;
    const m = req.method;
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
