/* bridge/test/e2e.mjs — the proof from BRIDGE-DESIGN.md §5, run offline.

   Two servers, both real HTTP:
     :tursoPort  a Hrana /v2/pipeline endpoint backed by node:sqlite, so the worker's own
                 Turso client code (URL building, JSON encoding, blob cells) is exercised
                 exactly as it runs against Turso.
     :workerPort the bridge worker's fetch handler, served over HTTP like the deployed one.

   Then: two accounts registered, one prekey message A → B, one row in bridge_envelopes,
   B pulls it from /v1/queue and acks it. Every assertion prints its number.

   usage: node bridge/test/e2e.mjs            (exit 0 = all passed)
*/
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const bridge = (await import(path.join(ROOT, 'src/bridge.js'))).default;

let pass = 0, fail = 0, n = 0;
function check(name, ok, detail) {
  n++;
  if (ok) pass++; else fail++;
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${String(n).padStart(2)}  ${name}${detail ? '   [' + detail + ']' : ''}`);
}

/* ---------- fake Turso: Hrana pipeline over node:sqlite ---------- */
const db = new DatabaseSync(':memory:');
const schema = fs.readFileSync(path.join(ROOT, 'schema-bridge.sql'), 'utf8')
  .split('\n').filter(l => !l.trim().startsWith('--')).join('\n');
for (const stmt of schema.split(';')) {
  if (stmt.trim()) db.exec(stmt);
}

function toCell(v) {
  if (v === null || v === undefined) return { type: 'null' };
  if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
  if (typeof v === 'bigint') return { type: 'integer', value: String(v) };
  if (typeof v === 'string') return { type: 'text', value: v };
  const buf = Buffer.from(v);
  return { type: 'blob', base64: buf.toString('base64') };
}
function fromArg(a) {
  if (!a || a.type === 'null') return null;
  if (a.type === 'integer') return Number(a.value);
  if (a.type === 'float') return Number(a.value);
  if (a.type === 'blob') return Buffer.from(a.base64 || '', 'base64');
  return a.value;
}
function runStmt(stmt) {
  const params = (stmt.args || []).map(fromArg);
  const prepared = db.prepare(stmt.sql);
  const wantRows = stmt.want_rows !== false;
  const isWrite = /^\s*(insert|update|delete|replace|create|drop|alter|pragma\s+\w+\s*=)/i.test(stmt.sql);
  if (isWrite) {
    const info = prepared.run(...params);
    return { cols: [], rows: [], affected_row_count: Number(info.changes || 0), last_insert_rowid: Number(info.lastInsertRowid || 0) };
  }
  if (wantRows) {
    const rows = prepared.all(...params);
    let cols = [];
    try { cols = prepared.columns().map(c => ({ name: c.name })); } catch (e) { cols = []; }
    if (!cols.length && rows.length) cols = Object.keys(rows[0]).map(name => ({ name }));
    return {
      cols,
      rows: rows.map(r => cols.map(c => toCell(r[c.name]))),
      affected_row_count: 0,
      last_insert_rowid: 0
    };
  }
  const info = prepared.run(...params);
  return {
    cols: [], rows: [],
    affected_row_count: Number(info.changes || 0),
    last_insert_rowid: Number(info.lastInsertRowid || 0)
  };
}
const tursoServer = http.createServer((req, res) => {
  let raw = '';
  req.on('data', d => { raw += d; });
  req.on('end', () => {
    let out;
    try {
      const body = JSON.parse(raw || '{}');
      const results = [];
      for (const r of body.requests || []) {
        if (r.type === 'close') { results.push({ type: 'ok', response: { type: 'close' } }); continue; }
        if (r.type !== 'execute') { results.push({ type: 'error', error: { message: 'unsupported request' } }); continue; }
        results.push({ type: 'ok', response: { type: 'execute', result: runStmt(r.stmt || {}) } });
      }
      out = { results };
    } catch (e) {
      out = { results: [{ type: 'error', error: { message: String(e && e.message || e) } }] };
    }
    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(JSON.stringify(out));
  });
});
await new Promise(r => tursoServer.listen(0, '127.0.0.1', r));
const tursoPort = tursoServer.address().port;

/* ---------- the worker, over HTTP ---------- */
const env = { TURSO_URL: `http://127.0.0.1:${tursoPort}`, TURSO_TOKEN: 'test-token' };
const workerServer = http.createServer((req, res) => {
  const chunks = [];
  req.on('data', c => chunks.push(c));
  req.on('end', async () => {
    const body = chunks.length ? Buffer.concat(chunks) : undefined;
    const request = new Request('http://worker' + req.url, {
      method: req.method,
      headers: req.headers,
      body: (req.method === 'GET' || req.method === 'HEAD') ? undefined : body
    });
    try {
      const out = await bridge.fetch(request, env);
      const buf = Buffer.from(await out.arrayBuffer());
      const headers = {};
      out.headers.forEach((v, k) => { headers[k] = v; });
      res.writeHead(out.status, headers);
      res.end(buf);
    } catch (e) {
      res.writeHead(500); res.end(String(e && e.message || e));
    }
  });
});
await new Promise(r => workerServer.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${workerServer.address().port}`;

/* ---------- helpers ---------- */
const basic = (user, pass) => 'Basic ' + Buffer.from(user + ':' + pass).toString('base64');
async function call(method, p, { user, pass, body, headers } = {}) {
  const h = Object.assign({}, headers || {});
  if (user) h.authorization = basic(user, pass);
  if (body !== undefined) h['content-type'] = 'application/json';
  const res = await fetch(base + p, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
  return { status: res.status, text, json };
}
const randB64 = (n) => Buffer.from(Array.from({ length: n }, () => Math.floor(Math.random() * 256))).toString('base64');
const b64NoPad = (n) => Buffer.from(Array.from({ length: n }, () => Math.floor(Math.random() * 256))).toString('base64').replace(/=+$/, '');
const dbRows = (sql, ...args) => db.prepare(sql).all(...args);

/* minimal protobuf reader, enough to read the Envelope the queue returns */
function pbParse(buf) {
  const out = {};
  let i = 0;
  const varint = () => { let v = 0, s = 0; for (;;) { const b = buf[i++]; v += (b & 0x7f) * Math.pow(2, s); s += 7; if (!(b & 0x80)) return v; } };
  while (i < buf.length) {
    const key = varint();
    const field = key >> 3, wire = key & 7;
    if (wire === 0) out[field] = varint();
    else if (wire === 2) { const len = varint(); out[field] = buf.subarray(i, i + len); i += len; }
    else if (wire === 5) { i += 4; }
    else if (wire === 1) { i += 8; }
    else break;
  }
  return out;
}

/* ---------- 1. registration, both accounts ---------- */
const A_NUMBER = '+201005613464';
const B_NUMBER = '+201005610000';
const A_PASS = 'pw-a-' + randB64(6).replace(/[^A-Za-z0-9]/g, '');
const B_PASS = 'pw-b-' + randB64(6).replace(/[^A-Za-z0-9]/g, '');
const A_IDENTITY = b64NoPad(33), B_IDENTITY = b64NoPad(33);

const regBody = (identity, regId, pniRegId) => ({
  sessionId: '00000000-0000-4000-8000-000000000000',
  accountAttributes: {
    signalingKey: null, registrationId: regId, voice: true, video: true,
    fetchesMessages: true, registrationLock: null, unidentifiedAccessKey: null,
    unrestrictedUnidentifiedAccess: false, discoverableByPhoneNumber: true,
    capabilities: { storage: false, versionedExpirationTimer: true, attachmentBackfill: false, spqr: false },
    name: null, pniRegistrationId: pniRegId, recoveryPassword: null
  },
  aciIdentityKey: identity,
  pniIdentityKey: identity,
  aciSignedPreKey: { keyId: 1, publicKey: b64NoPad(33), signature: b64NoPad(64) },
  pniSignedPreKey: { keyId: 1, publicKey: b64NoPad(33), signature: b64NoPad(64) },
  aciPqLastResortPreKey: { keyId: 1, publicKey: b64NoPad(100), signature: b64NoPad(64) },
  pniPqLastResortPreKey: { keyId: 1, publicKey: b64NoPad(100), signature: b64NoPad(64) },
  gcmToken: null, skipDeviceTransfer: true, requireAtomic: true
});

const regA = await call('POST', '/v1/registration', { user: A_NUMBER, pass: A_PASS, body: regBody(A_IDENTITY, 11111, 22222) });
check('POST /v1/registration (A) → 200 with a uuid aci and a pni',
  regA.status === 200 && /^[0-9a-f-]{36}$/.test(regA.json?.uuid || '') && /^[0-9a-f-]{36}$/.test(regA.json?.pni || ''),
  `status ${regA.status}, aci ${regA.json?.uuid}`);
const ACI_A = regA.json?.uuid;
const regB = await call('POST', '/v1/registration', { user: B_NUMBER, pass: B_PASS, body: regBody(B_IDENTITY, 33333, 44444) });
check('POST /v1/registration (B) → 200, second account row',
  regB.status === 200 && dbRows('SELECT count(*) AS c FROM bridge_accounts')[0].c === 2,
  `status ${regB.status}, accounts ${dbRows('SELECT count(*) AS c FROM bridge_accounts')[0].c}`);
const ACI_B = regB.json?.uuid;
check('both device rows carry the identity keys the client sent',
  dbRows('SELECT aci_identity_key FROM bridge_devices').length === 2 &&
  dbRows('SELECT aci_identity_key FROM bridge_devices').some(r => r.aci_identity_key === A_IDENTITY),
  `devices ${dbRows('SELECT count(*) AS c FROM bridge_devices')[0].c}`);

/* ---------- 2. whoami and auth ---------- */
const who = await call('GET', '/v1/accounts/whoami', { user: A_NUMBER, pass: A_PASS });
check('GET /v1/accounts/whoami → 200, uuid is A\'s aci', who.status === 200 && who.json?.uuid === ACI_A, `uuid ${who.json?.uuid}`);
const who401 = await call('GET', '/v1/accounts/whoami', {});
check('whoami with no Authorization → 401', who401.status === 401, `status ${who401.status}`);
const whoBad = await call('GET', '/v1/accounts/whoami', { user: A_NUMBER, pass: 'wrong' });
check('whoami with a wrong password → 401', whoBad.status === 401, `status ${whoBad.status}`);
const whoAci = await call('GET', '/v1/accounts/whoami', { user: ACI_A + '.1', pass: A_PASS });
check('whoami as {aci}.{deviceId} → 200', whoAci.status === 200 && whoAci.json?.uuid === ACI_A, `status ${whoAci.status}`);

/* ---------- 3. prekey upload ---------- */
const preKeys = Array.from({ length: 100 }, (_, i) => ({ keyId: 100 + i, publicKey: b64NoPad(33) }));
const pqPreKeys = Array.from({ length: 100 }, (_, i) => ({ keyId: 500 + i, publicKey: b64NoPad(100), signature: b64NoPad(64) }));
const up = await call('PUT', '/v2/keys?identity=aci', {
  user: A_NUMBER, pass: A_PASS,
  body: {
    signedPreKey: { keyId: 1, publicKey: b64NoPad(33), signature: b64NoPad(64) },
    preKeys, pqLastResortPreKey: { keyId: 1, publicKey: b64NoPad(100), signature: b64NoPad(64) }, pqPreKeys
  }
});
const pkCount = dbRows('SELECT count(*) AS c FROM bridge_prekeys WHERE kind = ?', 'ec')[0].c;
check('PUT /v2/keys?identity=aci with 100 prekeys → 200, 100 ec rows',
  up.status === 200 && pkCount === 100, `status ${up.status}, ec rows ${pkCount}`);

/* ---------- 4. prekey fetch consumes ---------- */
const k1 = await call('GET', `/v2/keys/${ACI_A}/1`, { user: B_NUMBER, pass: B_PASS });
const k2 = await call('GET', `/v2/keys/${ACI_A}/1`, { user: B_NUMBER, pass: B_PASS });
const used = dbRows('SELECT count(*) AS c FROM bridge_prekeys WHERE used_at IS NOT NULL AND kind = ?', 'ec')[0].c;
const id1 = k1.json?.devices?.[0]?.preKey?.keyId, id2 = k2.json?.devices?.[0]?.preKey?.keyId;
check('GET /v2/keys/{aci}/1 twice → two different preKey ids', k1.status === 200 && id1 !== undefined && id1 !== id2, `${id1} then ${id2}`);
check('both consumed keys are marked used (UPDATE, not SELECT)', used === 2, `used rows ${used}`);
check('the bundle carries identityKey, signedPreKey and pqPreKey',
  !!k1.json?.identityKey && !!k1.json?.devices?.[0]?.signedPreKey?.signature && !!k1.json?.devices?.[0]?.pqPreKey?.publicKey,
  `identityKey ${String(k1.json?.identityKey).slice(0, 8)}…`);
const kUnknown = await call('GET', '/v2/keys/00000000-0000-4000-8000-000000000000/1', { user: B_NUMBER, pass: B_PASS });
check('GET /v2/keys for an unknown account → 404', kUnknown.status === 404, `status ${kUnknown.status}`);

/* ---------- 5. send one message A → B ---------- */
const PLAIN = 'hello from the other side ' + Date.now();
/* the client's ciphertext: a version byte and 200 random bytes. The server never sees PLAIN,
   so the test asserts the row holds exactly these bytes and that they are not the plaintext. */
const CIPHER = Buffer.concat([Buffer.from([0x33]), Buffer.from(Array.from({ length: 200 }, () => Math.floor(Math.random() * 256)))]);
const TS = Date.now();
const send = await call('PUT', `/v1/messages/${ACI_B}?story=false`, {
  user: A_NUMBER, pass: A_PASS,
  body: {
    destination: ACI_B, timestamp: TS, online: false, urgent: true,
    messages: [{ type: 3, destinationDeviceId: 1, destinationRegistrationId: 33333, content: CIPHER.toString('base64') }]
  }
});
const env1 = dbRows('SELECT * FROM bridge_envelopes')[0];
check('PUT /v1/messages/{aciB} → 200 {needsSync:false}',
  send.status === 200 && send.json?.needsSync === false, `status ${send.status}`);
check('one bridge_envelopes row, type 3, source_aci = A (from auth, not the body)',
  dbRows('SELECT count(*) AS c FROM bridge_envelopes')[0].c === 1 && env1?.type === 3 && env1?.source_aci === ACI_A,
  `rows 1, type ${env1?.type}, source ${String(env1?.source_aci).slice(0, 8)}…`);
check('the stored content is the ciphertext bytes, not plaintext',
  Buffer.from(env1.content).equals(CIPHER) && Buffer.from(env1.content).toString('utf8') !== PLAIN,
  `${Buffer.from(env1.content).length} bytes`);

const send401 = await call('PUT', `/v1/messages/${ACI_B}?story=false`, {
  body: { destination: ACI_B, timestamp: TS, messages: [{ type: 1, destinationDeviceId: 1, content: 'AAAA' }] }
});
check('unauthenticated PUT /v1/messages → 401 (sealed sender is not served)', send401.status === 401, `status ${send401.status}`);
const send404 = await call('PUT', '/v1/messages/00000000-0000-4000-8000-000000000000?story=false', {
  user: A_NUMBER, pass: A_PASS,
  body: { destination: 'x', timestamp: TS, messages: [{ type: 1, destinationDeviceId: 1, content: 'AAAA' }] }
});
check('PUT /v1/messages to an unregistered destination → 404', send404.status === 404, `status ${send404.status}`);

/* ---------- 6. B receives and acks ---------- */
const q0 = await call('GET', '/v1/queue?timeout=0', { user: A_NUMBER, pass: A_PASS });
check('A\'s own queue is empty → 204', q0.status === 204, `status ${q0.status}`);
const got = await call('GET', '/v1/queue?timeout=2', { user: B_NUMBER, pass: B_PASS });
const envelope = got.json ? pbParse(Buffer.from(got.json.body || '', 'base64')) : {};
check('GET /v1/queue as B → 200 with one envelope for /api/v1/message',
  got.status === 200 && got.json?.verb === 'PUT' && got.json?.path === '/api/v1/message', `status ${got.status}, id ${got.json?.id}`);
check('the envelope decodes: type 3, source A, destination B, client timestamp kept',
  envelope[1] === 3 && Buffer.from(envelope[11]).toString() === ACI_A && Buffer.from(envelope[13]).toString() === ACI_B && envelope[5] === TS,
  `type ${envelope[1]}, source ${String(Buffer.from(envelope[11] || [])).slice(0, 8)}…`);
check('the envelope content is the same ciphertext that was sent',
  Buffer.from(envelope[8]).equals(CIPHER), `${Buffer.from(envelope[8] || []).length} bytes`);
const delivered = dbRows('SELECT delivered_at FROM bridge_envelopes')[0].delivered_at;
check('serving it set delivered_at', !!delivered, `delivered_at ${delivered}`);

const ack = await call('POST', '/v1/queue/ack', { user: B_NUMBER, pass: B_PASS, body: { id: got.json?.id } });
const acked = dbRows('SELECT acked_at FROM bridge_envelopes')[0].acked_at;
check('POST /v1/queue/ack → 200 and acked_at set', ack.status === 200 && !!acked, `status ${ack.status}, acked_at ${acked}`);
const q1 = await call('GET', '/v1/queue?timeout=0', { user: B_NUMBER, pass: B_PASS });
check('after the ack B\'s queue is empty → 204', q1.status === 204, `status ${q1.status}`);
const ackOther = await call('POST', '/v1/queue/ack', { user: A_NUMBER, pass: A_PASS, body: { id: got.json?.id } });
const stillAcked = dbRows('SELECT acked_at FROM bridge_envelopes')[0].acked_at;
check('another account cannot ack someone else\'s envelope', ackOther.status === 200 && stillAcked === acked, `acked_at unchanged ${stillAcked}`);

/* ---------- 7. the answers that are deliberately empty ---------- */
const prof = await call('GET', `/v1/profile/${ACI_B}`, { user: A_NUMBER, pass: A_PASS });
check('GET /v1/profile/{serviceId} → 404', prof.status === 404, `status ${prof.status}`);
const stAuth = await call('GET', '/v1/storage/auth', { user: A_NUMBER, pass: A_PASS });
check('GET /v1/storage/auth → 200 with the account\'s username and password',
  stAuth.status === 200 && stAuth.json?.username === ACI_A && stAuth.json?.password === A_PASS, `status ${stAuth.status}`);
const manifest = await call('GET', '/v1/storage/manifest', { user: A_NUMBER, pass: A_PASS });
check('GET /v1/storage/manifest → 404', manifest.status === 404, `status ${manifest.status}`);
const ping = await fetch(base + '/ping');
check('GET /ping → 200', ping.status === 200, `status ${ping.status}`);
const ka = await call('GET', '/v1/keepalive', { user: A_NUMBER, pass: A_PASS });
check('GET /v1/keepalive → 200', ka.status === 200, `status ${ka.status}`);

/* ---------- 8. reply, the other direction (type 1, no new session) ---------- */
const CIPHER2 = Buffer.from('reply ' + Date.now(), 'utf8');
const reply = await call('PUT', `/v1/messages/${ACI_A}?story=false`, {
  user: B_NUMBER, pass: B_PASS,
  body: { destination: ACI_A, timestamp: Date.now(), online: false, urgent: true, messages: [{ type: 1, destinationDeviceId: 1, destinationRegistrationId: 11111, content: CIPHER2.toString('base64') }] }
});
const got2 = await call('GET', '/v1/queue?timeout=2', { user: A_NUMBER, pass: A_PASS });
check('the reply B → A arrives on A\'s queue as type 1',
  reply.status === 200 && got2.status === 200 && pbParse(Buffer.from(got2.json.body, 'base64'))[1] === 1, `status ${got2.status}`);
const ack2 = await call('POST', '/v1/queue/ack', { user: A_NUMBER, pass: A_PASS, body: { id: got2.json?.id } });
check('A acks the reply; both envelope rows now acked',
  ack2.status === 200 && dbRows('SELECT count(*) AS c FROM bridge_envelopes WHERE acked_at IS NOT NULL')[0].c === 2,
  `acked ${dbRows('SELECT count(*) AS c FROM bridge_envelopes WHERE acked_at IS NOT NULL')[0].c} of 2`);

/* ---------- 9. a brand-new account, through a registration session ---------- */
const C_NUMBER = '+201005620000';
const C_PASS = 'pw-c-' + randB64(9).replace(/[^A-Za-z0-9]/g, '');
const s1 = await call('POST', '/v1/verification/session', { body: { number: C_NUMBER, pushToken: null, pushTokenType: null, mcc: '602', mnc: '01' } });
check('POST /v1/verification/session -> 200: id, verified false, no captcha or push challenge',
  s1.status === 200 && !!s1.json?.id && s1.json?.verified === false && Array.isArray(s1.json?.requestedInformation) && s1.json.requestedInformation.length === 0,
  `id ${String(s1.json?.id).slice(0, 8)}..., requestedInformation []`);
const SID = s1.json?.id;
const s2 = await call('GET', `/v1/verification/session/${SID}`, {});
check('GET /v1/verification/session/{id} -> 200, same id, still unverified', s2.status === 200 && s2.json?.id === SID && s2.json?.verified === false, `status ${s2.status}`);
const s404 = await call('GET', '/v1/verification/session/00000000-0000-4000-8000-000000000000', {});
check('GET an unknown session -> 404', s404.status === 404, `status ${s404.status}`);
const early = await call('PUT', `/v1/verification/session/${SID}/code`, { body: { verificationCode: '123456' } });
check('PUT a code before one was requested -> 409 with the metadata', early.status === 409 && early.json?.id === SID, `status ${early.status}`);
const rc = await call('POST', `/v1/verification/session/${SID}/code`, { body: { transport: 'sms', client: 'android' } });
check('POST .../code (ask for one) -> 200 with the metadata', rc.status === 200 && rc.json?.id === SID && rc.json?.verified === false, `status ${rc.status}`);
const bad = await call('PUT', `/v1/verification/session/${SID}/code`, { body: { verificationCode: '12' } });
check('PUT a malformed code -> 400', bad.status === 400, `status ${bad.status}`);
const okCode = await call('PUT', `/v1/verification/session/${SID}/code`, { body: { verificationCode: '123456' } });
check('PUT the code -> 200 with verified true', okCode.status === 200 && okCode.json?.verified === true, `status ${okCode.status}, verified ${okCode.json?.verified}`);
const regC = await call('POST', '/v1/registration', {
  user: C_NUMBER, pass: C_PASS,
  body: Object.assign(regBody(b64NoPad(33), 55555, 66666), { sessionId: SID })
});
const accCount = dbRows('SELECT count(*) AS c FROM bridge_accounts')[0].c;
check('POST /v1/registration with that session -> 200, a third account', regC.status === 200 && !!regC.json?.uuid && accCount === 3, `status ${regC.status}, accounts ${accCount}`);
const whoC = await call('GET', '/v1/accounts/whoami', { user: C_NUMBER, pass: C_PASS });
check('whoami for the account registered from a session -> 200', whoC.status === 200 && whoC.json?.uuid === regC.json?.uuid, `status ${whoC.status}`);

/* ---------- summary ---------- */
console.log('');
console.log(`accounts ${dbRows('SELECT count(*) AS c FROM bridge_accounts')[0].c} · devices ${dbRows('SELECT count(*) AS c FROM bridge_devices')[0].c} · prekeys ${dbRows('SELECT count(*) AS c FROM bridge_prekeys')[0].c} · envelopes ${dbRows('SELECT count(*) AS c FROM bridge_envelopes')[0].c} · acked ${dbRows('SELECT count(*) AS c FROM bridge_envelopes WHERE acked_at IS NOT NULL')[0].c}`);
console.log(`${pass} passed, ${fail} failed, ${pass + fail} checks`);
workerServer.close();
tursoServer.close();
process.exit(fail ? 1 : 0);
