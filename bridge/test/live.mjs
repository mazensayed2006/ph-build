/* bridge/test/live.mjs — the same proof as e2e.mjs, against the deployed worker and the real
   Turso database. Registers two throwaway accounts, sends one message, pulls it, acks it, then
   removes every row it made, so the database is left exactly as it was.

   usage:
     BRIDGE_URL=https://phone-health-bridge.studentmailmail28.workers.dev \
     TURSO_URL=https://<db>.turso.io TURSO_TOKEN_FILE=/path/to/token \
     node bridge/test/live.mjs
*/
import fs from 'node:fs';

const BASE = String(process.env.BRIDGE_URL || '').replace(/\/+$/, '');
const DB = String(process.env.TURSO_URL || '').replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
const TOKEN = fs.readFileSync(process.env.TURSO_TOKEN_FILE || '', 'utf8').trim();
if (!BASE || !DB || !TOKEN) throw new Error('BRIDGE_URL, TURSO_URL and TURSO_TOKEN_FILE are required');

let pass = 0, fail = 0, n = 0;
function check(name, ok, detail) {
  n++;
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${String(n).padStart(2)}  ${name}${detail ? '   [' + detail + ']' : ''}`);
  ok ? pass++ : fail++;
}

function arg(v) {
  if (v === null || v === undefined) return { type: 'null' };
  if (typeof v === 'number') return Number.isInteger(v) ? { type: 'integer', value: String(v) } : { type: 'float', value: v };
  return { type: 'text', value: String(v) };
}
async function sql(statement, args) {
  const res = await fetch(DB + '/v2/pipeline', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + TOKEN },
    body: JSON.stringify({ requests: [{ type: 'execute', stmt: { sql: statement, args: (args || []).map(arg), want_rows: true } }, { type: 'close' }] })
  });
  const d = await res.json();
  const first = d.results && d.results[0];
  if (!first || first.type === 'error') throw new Error((first && first.error && first.error.message) || 'db error');
  const r = (first.response && first.response.result) || {};
  const cols = (r.cols || []).map(c => c.name);
  const rows = (r.rows || []).map(row => {
    const o = {};
    (row || []).forEach((c, i) => {
      o[cols[i]] = c.type === 'null' ? null
        : c.type === 'blob' ? Buffer.from(c.base64 || '', 'base64')
        : (c.type === 'integer' || c.type === 'float') ? Number(c.value)
        : c.value;
    });
    return o;
  });
  return { rows, changes: Number(r.affected_row_count || 0) };
}

const basic = (u, p) => 'Basic ' + Buffer.from(u + ':' + p).toString('base64');
async function call(method, p, { user, pass, body } = {}) {
  const h = {};
  if (user) h.authorization = basic(user, pass);
  if (body !== undefined) h['content-type'] = 'application/json';
  const res = await fetch(BASE + p, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
  return { status: res.status, json };
}
const rnd = (n) => Buffer.from(Array.from({ length: n }, () => Math.floor(Math.random() * 256)));
const b64np = (n) => rnd(n).toString('base64').replace(/=+$/, '');

const stamp = String(Date.now()).slice(-6);
const A = '+2010055' + stamp, B = '+2010056' + stamp;
const PA = 'pw-' + b64np(9).replace(/[^A-Za-z0-9]/g, ''), PB = 'pw-' + b64np(9).replace(/[^A-Za-z0-9]/g, '');
const regBody = (id) => ({
  sessionId: '00000000-0000-4000-8000-000000000000',
  accountAttributes: { registrationId: 1000 + Math.floor(Math.random() * 9000), pniRegistrationId: 2000 + Math.floor(Math.random() * 9000), fetchesMessages: true, discoverableByPhoneNumber: true, capabilities: { storage: false, versionedExpirationTimer: true } },
  aciIdentityKey: id, pniIdentityKey: id,
  aciSignedPreKey: { keyId: 1, publicKey: b64np(33), signature: b64np(64) },
  pniSignedPreKey: { keyId: 1, publicKey: b64np(33), signature: b64np(64) },
  aciPqLastResortPreKey: { keyId: 1, publicKey: b64np(100), signature: b64np(64) },
  pniPqLastResortPreKey: { keyId: 1, publicKey: b64np(100), signature: b64np(64) },
  skipDeviceTransfer: true, requireAtomic: true
});

console.log('live proof against', BASE);
const ping = await fetch(BASE + '/ping');
check('GET /ping → 200', ping.status === 200, `status ${ping.status}`);

/* A registers the way the app does: a session, a code, then the account */
const sess = await call('POST', '/v1/verification/session', { body: { number: A, pushToken: null, pushTokenType: null, mcc: '602', mnc: '01' } });
const SID = sess.json?.id;
check('POST /v1/verification/session -> 200 with an id', sess.status === 200 && !!SID && sess.json?.verified === false, `status ${sess.status}`);
const askCode = await call('POST', `/v1/verification/session/${SID}/code`, { body: { transport: 'sms', client: 'android' } });
const giveCode = await call('PUT', `/v1/verification/session/${SID}/code`, { body: { verificationCode: '123456' } });
check('POST then PUT .../code -> 200, verified true', askCode.status === 200 && giveCode.status === 200 && giveCode.json?.verified === true, `${askCode.status}/${giveCode.status}`);

const regA = await call('POST', '/v1/registration', { user: A, pass: PA, body: Object.assign(regBody(b64np(33)), { sessionId: SID }) });
const regB = await call('POST', '/v1/registration', { user: B, pass: PB, body: regBody(b64np(33)) });
const ACI_A = regA.json?.uuid, ACI_B = regB.json?.uuid;
check('POST /v1/registration ×2 → 200 with a uuid each', regA.status === 200 && regB.status === 200 && !!ACI_A && !!ACI_B, `${String(ACI_A).slice(0, 8)}… / ${String(ACI_B).slice(0, 8)}…`);
const rows = await sql('SELECT count(*) AS c FROM bridge_accounts WHERE e164 IN (?, ?)', [A, B]);
check('two rows in bridge_accounts on the real database', rows.rows[0].c === 2, `accounts ${rows.rows[0].c}`);

const who = await call('GET', '/v1/accounts/whoami', { user: A, pass: PA });
check('GET /v1/accounts/whoami → 200 and the right aci', who.status === 200 && who.json?.uuid === ACI_A, `status ${who.status}`);

const up = await call('PUT', '/v2/keys?identity=aci', {
  user: A, pass: PA,
  body: { signedPreKey: { keyId: 1, publicKey: b64np(33), signature: b64np(64) }, preKeys: Array.from({ length: 100 }, (_, i) => ({ keyId: 100 + i, publicKey: b64np(33) })), pqLastResortPreKey: { keyId: 1, publicKey: b64np(100), signature: b64np(64) }, pqPreKeys: Array.from({ length: 100 }, (_, i) => ({ keyId: 500 + i, publicKey: b64np(100), signature: b64np(64) })) }
});
const pk = await sql("SELECT count(*) AS c FROM bridge_prekeys WHERE kind = 'ec' AND identity = 'aci'");
check('PUT /v2/keys with 100 prekeys → 200, 100 ec rows', up.status === 200 && pk.rows[0].c >= 100, `status ${up.status}, ec rows ${pk.rows[0].c}`);

const k1 = await call('GET', `/v2/keys/${ACI_A}/1`, { user: B, pass: PB });
const k2 = await call('GET', `/v2/keys/${ACI_A}/1`, { user: B, pass: PB });
const used = await sql("SELECT count(*) AS c FROM bridge_prekeys WHERE kind = 'ec' AND used_at IS NOT NULL");
check('GET /v2/keys twice → two different preKey ids, both burned', k1.status === 200 && k1.json?.devices?.[0]?.preKey?.keyId !== k2.json?.devices?.[0]?.preKey?.keyId && used.rows[0].c === 2, `${k1.json?.devices?.[0]?.preKey?.keyId} then ${k2.json?.devices?.[0]?.preKey?.keyId}, used ${used.rows[0].c}`);

const CIPHER = Buffer.concat([Buffer.from([0x33]), rnd(180)]);
const TS = Date.now();
const send = await call('PUT', `/v1/messages/${ACI_B}?story=false`, {
  user: A, pass: PA,
  body: { destination: ACI_B, timestamp: TS, online: false, urgent: true, messages: [{ type: 3, destinationDeviceId: 1, destinationRegistrationId: 1, content: CIPHER.toString('base64') }] }
});
check('PUT /v1/messages/{aciB} → 200 {needsSync:false}', send.status === 200 && send.json?.needsSync === false, `status ${send.status}`);
const envRows = await sql('SELECT id, type, source_aci, content, acked_at FROM bridge_envelopes WHERE destination_account = (SELECT id FROM bridge_accounts WHERE e164 = ?)', [B]);
check('one bridge_envelopes row, type 3, source = A', envRows.rows.length === 1 && envRows.rows[0].type === 3 && envRows.rows[0].source_aci === ACI_A, `rows ${envRows.rows.length}, type ${envRows.rows[0]?.type}`);
check('the row holds the ciphertext bytes', Buffer.from(envRows.rows[0].content).equals(CIPHER), `${Buffer.from(envRows.rows[0].content).length} bytes`);

const noAuth = await call('PUT', `/v1/messages/${ACI_B}?story=false`, { body: { destination: ACI_B, timestamp: TS, messages: [{ type: 1, destinationDeviceId: 1, content: 'AAAA' }] } });
check('unauthenticated send → 401', noAuth.status === 401, `status ${noAuth.status}`);

const got = await call('GET', '/v1/queue?timeout=3', { user: B, pass: PB });
check('GET /v1/queue as B → 200 with the envelope', got.status === 200 && got.json?.path === '/api/v1/message', `status ${got.status}, id ${got.json?.id}`);
const ack = await call('POST', '/v1/queue/ack', { user: B, pass: PB, body: { id: got.json?.id } });
const acked = await sql('SELECT acked_at FROM bridge_envelopes WHERE id = ?', [got.json?.id]);
check('POST /v1/queue/ack → 200 and acked_at set', ack.status === 200 && !!acked.rows[0]?.acked_at, `status ${ack.status}`);
const empty = await call('GET', '/v1/queue?timeout=0', { user: B, pass: PB });
check('B\'s queue is empty afterwards → 204', empty.status === 204, `status ${empty.status}`);

const prof = await call('GET', `/v1/profile/${ACI_B}`, { user: A, pass: PA });
const manifest = await call('GET', '/v1/storage/manifest', { user: A, pass: PA });
const stAuth = await call('GET', '/v1/storage/auth', { user: A, pass: PA });
check('/v1/profile → 404, /v1/storage/manifest → 404, /v1/storage/auth → 200', prof.status === 404 && manifest.status === 404 && stAuth.status === 200 && stAuth.json?.username === ACI_A, `${prof.status}/${manifest.status}/${stAuth.status}`);

/* leave the database as we found it */
for (const t of ['bridge_envelopes']) {
  await sql(`DELETE FROM ${t} WHERE destination_account IN (SELECT id FROM bridge_accounts WHERE e164 IN (?, ?))`, [A, B]);
  await sql(`DELETE FROM ${t} WHERE source_aci IN (SELECT aci FROM bridge_accounts WHERE e164 IN (?, ?))`, [A, B]);
}
await sql('DELETE FROM bridge_prekeys WHERE device_row_id IN (SELECT id FROM bridge_devices WHERE account_id IN (SELECT id FROM bridge_accounts WHERE e164 IN (?, ?)))', [A, B]);
await sql('DELETE FROM bridge_devices WHERE account_id IN (SELECT id FROM bridge_accounts WHERE e164 IN (?, ?))', [A, B]);
await sql('DELETE FROM bridge_push_tokens WHERE account_id IN (SELECT id FROM bridge_accounts WHERE e164 IN (?, ?))', [A, B]);
await sql('DELETE FROM bridge_accounts WHERE e164 IN (?, ?)', [A, B]);
await sql('DELETE FROM bridge_registration_sessions WHERE e164 IN (?, ?)', [A, B]);
const left = await sql('SELECT count(*) AS c FROM bridge_accounts WHERE e164 IN (?, ?)', [A, B]);
check('the two test accounts and their rows are removed again', left.rows[0].c === 0, `left ${left.rows[0].c}`);

console.log(`\n${pass} passed, ${fail} failed, ${pass + fail} checks`);
process.exit(fail ? 1 : 0);
