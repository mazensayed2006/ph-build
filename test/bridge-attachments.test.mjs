/* test/bridge-attachments.test.mjs - attachments on the bridge worker (contract §11).

   The client uploads bytes it already encrypted, gets a key back, and sends that key inside the
   message it was sending anyway. What is checked here is the shape of that exchange and the two
   things that would hurt if they were wrong: a key that belongs to someone else cannot be uploaded
   to, and the bytes come back exactly as they went in - same length, same content, ranges included.

   The worker talks to Turso over Hrana, so the same shim the identity suite uses stands in front of
   fetch; the attachment store is a KV shim (Map), and one block swaps in an R2-shaped bucket to
   prove the other store takes the same path.
*/
import { DatabaseSync } from 'node:sqlite';
import { installHranaShim, statementsOf as splitStatements } from './hrana-shim.mjs';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const ROOT = path.resolve(new URL('..', import.meta.url).pathname);

const sql = new DatabaseSync(':memory:');
for (const s of splitStatements(path.join(ROOT, 'schema-bridge.sql'))) sql.exec(s);

const appSql = new DatabaseSync(':memory:');
appSql.exec('CREATE TABLE users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL, peer_id INTEGER, sess_after INTEGER, phone TEXT)');
appSql.exec('CREATE TABLE sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)');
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

const restoreFetch = installHranaShim(sql);
const worker = (await import(pathToFileURL(path.join(ROOT, 'src/bridge.js')).href)).default;

/* a KV namespace with the two methods the worker uses, storing bytes as they were given */
function makeKV() {
  const m = new Map();
  return {
    map: m,
    get: async (k, type) => { if (!m.has(k)) return null; const v = m.get(k); if (type === 'arrayBuffer' && typeof v === 'string') return new TextEncoder().encode(v).buffer; return v; },
    put: async (k, v) => { m.set(k, v); },
    delete: async (k) => { m.delete(k); },
    getWithMetadata: async (k) => ({ value: m.has(k) ? m.get(k) : null, metadata: null })
  };
}

/* an R2-shaped bucket: put/get/head/delete over the same Map */
function makeR2() {
  const m = new Map();
  return {
    map: m,
    put: async (k, v) => { const b = v instanceof ArrayBuffer ? v : (v.buffer ? v.buffer : v); m.set(k, b); },
    get: async (k) => {
      if (!m.has(k)) return null;
      const b = m.get(k);
      return { size: b.byteLength, arrayBuffer: async () => b };
    },
    head: async (k) => (m.has(k) ? { size: m.get(k).byteLength } : null),
    delete: async (k) => { m.delete(k); }
  };
}

const kv = makeKV();
const env = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: appDB, MEDIA: kv };

async function call(method, pathname, opts) {
  opts = opts || {};
  const headers = {};
  if (opts.basic) headers.authorization = 'Basic ' + Buffer.from(opts.basic).toString('base64');
  if (opts.headers) Object.keys(opts.headers).forEach(function (k) { headers[k] = opts.headers[k]; });
  if (opts.body && !headers['content-type']) headers['content-type'] = 'application/octet-stream';
  const init = { method: method, headers: headers };
  if (opts.body !== undefined && opts.body !== null) init.body = opts.body;
  const req = new Request('https://bridge.local' + pathname, init);
  const res = await worker.fetch(req, opts.env || env, {});
  const buf = new Uint8Array(await res.arrayBuffer());
  let data = null;
  try { data = buf.byteLength ? JSON.parse(new TextDecoder().decode(buf)) : null; } catch (e) { data = null; }
  return { status: res.status, headers: res.headers, bytes: buf, data: data, text: new TextDecoder().decode(buf) };
}

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 500)); } };

/* ---------- two accounts, and a file whose bytes are every value there is ---------- */
const A = { e164: '+201005613464', password: 'pw-owner-9f2c' };
const B = { e164: '+201111111111', password: 'pw-peer-4a71' };

async function register(who) {
  return await call('POST', '/v1/registration', {
    basic: who.e164 + ':' + who.password,
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      sessionId: crypto.randomUUID(),
      accountAttributes: { registrationId: 1111, pniRegistrationId: 2222, fetchesMessages: true },
      aciIdentityKey: 'aci-key-' + who.e164,
      pniIdentityKey: 'pni-key-' + who.e164
    })
  });
}
const regA = await register(A);
const regB = await register(B);
check('two accounts register', regA.status === 200 && regB.status === 200, [regA.status, regB.status]);

const FILE = new Uint8Array(1024);
for (let i = 0; i < FILE.length; i++) FILE[i] = i % 256;

/* ---------- 1. the form ---------- */
let r = await call('POST', '/v4/attachments/form/upload?uploadLength=' + FILE.length);
check('the form needs the account password', r.status === 401, r.text);

r = await call('POST', '/v4/attachments/form/upload', { basic: A.e164 + ':' + A.password });
check('and it needs uploadLength', r.status === 400 && r.data && r.data.code === 'upload_length_invalid', r.text);

r = await call('POST', '/v4/attachments/form/upload?uploadLength=0', { basic: A.e164 + ':' + A.password });
check('zero bytes is not an upload', r.status === 400, r.text);

r = await call('POST', '/v4/attachments/form/upload?uploadLength=abc', { basic: A.e164 + ':' + A.password });
check('a length that is not a number is refused', r.status === 400, r.text);

r = await call('POST', '/v4/attachments/form/upload?uploadLength=' + FILE.length, { basic: A.e164 + ':' + A.password });
check('the form answers 200 with cdn 2', r.status === 200 && r.data && r.data.cdn === 2, r.text);
const key = r.data && r.data.key;
check('the key is 256 random bits, in hex', typeof key === 'string' && /^[0-9a-f]{64}$/.test(key), key);
check('the signed location points at the key', r.data.signedUploadLocation === '/v1/cdn/' + key, r.data);
check('and the headers object is empty', r.data.headers && Object.keys(r.data.headers).length === 0, r.data.headers);

const r2form = await call('POST', '/v4/attachments/form/upload?uploadLength=' + FILE.length, { basic: A.e164 + ':' + A.password });
check('a second form gets a different key', r2form.status === 200 && r2form.data.key !== key, r2form.data && r2form.data.key);

/* ---------- 2. starting the upload ---------- */
r = await call('POST', '/v1/cdn/' + key);
check('starting the upload needs the password', r.status === 401, r.status);
r = await call('POST', '/v1/cdn/' + key, { basic: B.e164 + ':' + B.password });
check("another account cannot start somebody else's upload", r.status === 403, r.status);
r = await call('POST', '/v1/cdn/' + 'a'.repeat(64), { basic: A.e164 + ':' + A.password });
check('a key that was never issued is 404', r.status === 404, r.status);
r = await call('POST', '/v1/cdn/' + key, { basic: A.e164 + ':' + A.password });
check('the owner starts it', r.status === 200, r.status);
check('and gets the resume location', r.headers.get('location') === '/v1/cdn/' + key + '/resume', r.headers.get('location'));

/* ---------- 3. asking how much arrived, then sending it ---------- */
r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes */' + FILE.length } });
check('nothing has arrived yet, so the answer is 308', r.status === 308, r.status);
check('with no Range, which is how the client knows to start at zero', r.headers.get('range') === null, r.headers.get('range'));

r = await call('PUT', '/v1/cdn/' + key + '/resume', {
  basic: A.e164 + ':' + A.password,
  headers: { 'content-range': 'bytes 0-' + (FILE.length - 1) + '/' + FILE.length },
  body: FILE
});
check('the whole file in one PUT is accepted', r.status === 200, r.status);

r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes */' + FILE.length } });
check('and then the query says complete', r.status === 200, r.status);

/* a client that posts the bytes straight to the start address is not left thinking it uploaded:
   the body is stored, and the download finds it */
{
  const f = await call('POST', '/v4/attachments/form/upload?uploadLength=' + FILE.length, { basic: A.e164 + ':' + A.password });
  const k = f.data.key;
  const start = await call('POST', '/v1/cdn/' + k, { basic: A.e164 + ':' + A.password, body: FILE });
  check('a POST that carries the bytes stores them', start.status === 200, start.status);
  const got = await call('GET', '/attachments/' + k);
  check('and they download', got.status === 200 && Buffer.compare(Buffer.from(got.bytes), Buffer.from(FILE)) === 0, got.status);
  const short = await call('POST', '/v1/cdn/' + k, { basic: A.e164 + ':' + A.password, body: new Uint8Array(4) });
  check('a short body posted there is a length mismatch', short.status === 400 && short.data.code === 'attachment_length_mismatch', short.text);
}

/* ---------- 4. the download ---------- */
r = await call('GET', '/attachments/' + key);
check('the download needs no headers at all', r.status === 200, r.status);
check('the bytes are exactly what went up', r.bytes.byteLength === FILE.length && Buffer.compare(Buffer.from(r.bytes), Buffer.from(FILE)) === 0, r.bytes.byteLength);
check('served as an opaque blob', r.headers.get('content-type') === 'application/octet-stream' && r.headers.get('x-content-type-options') === 'nosniff', [r.headers.get('content-type'), r.headers.get('x-content-type-options')]);
check('ranges are advertised, and nothing is cached', r.headers.get('accept-ranges') === 'bytes' && /no-store/.test(String(r.headers.get('cache-control'))), r.headers.get('cache-control'));

r = await call('GET', '/attachments/' + key, { headers: { range: 'bytes=3-' } });
check('Range from a byte to the end is 206', r.status === 206 && r.bytes.byteLength === FILE.length - 3, [r.status, r.bytes.byteLength]);
check('with the right Content-Range', r.headers.get('content-range') === 'bytes 3-' + (FILE.length - 1) + '/' + FILE.length, r.headers.get('content-range'));
check('and the right bytes', Buffer.compare(Buffer.from(r.bytes), Buffer.from(FILE.slice(3))) === 0);

r = await call('GET', '/attachments/' + key, { headers: { range: 'bytes=0-3' } });
check('a closed range is four bytes', r.status === 206 && r.bytes.byteLength === 4 && r.headers.get('content-range') === 'bytes 0-3/' + FILE.length, [r.status, r.bytes.byteLength, r.headers.get('content-range')]);

r = await call('GET', '/attachments/' + key, { headers: { range: 'bytes=-16' } });
check('a suffix range is the last bytes', r.status === 206 && r.bytes.byteLength === 16 && Buffer.compare(Buffer.from(r.bytes), Buffer.from(FILE.slice(-16))) === 0, [r.status, r.bytes.byteLength]);

r = await call('GET', '/attachments/' + key, { headers: { range: 'bytes=5000-' } });
check('a range past the end is 416 with the length', r.status === 416 && r.headers.get('content-range') === 'bytes */' + FILE.length, [r.status, r.headers.get('content-range')]);

r = await call('GET', '/attachments/' + 'b'.repeat(64));
check('a key that was never issued downloads nothing', r.status === 404, r.status);
r = await call('GET', '/attachments/not-a-key');
check('a key of the wrong shape is 404 too', r.status === 404, r.status);
r = await call('GET', '/attachments/' + r2form.data.key);
check('a key that was issued but never uploaded to is 404', r.status === 404, r.status);

/* ---------- 5. what a bad upload gets ---------- */
r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes 0-3/4' }, body: new Uint8Array(4) });
check('a different total is 416 with the length we hold', r.status === 416 && r.headers.get('content-range') === 'bytes */' + FILE.length, [r.status, r.headers.get('content-range')]);

r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes 0-' + (FILE.length - 1) + '/' + FILE.length }, body: new Uint8Array(10) });
check('a body shorter than the range is a length mismatch', r.status === 400 && r.data && r.data.code === 'attachment_length_mismatch', r.text);

r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: A.e164 + ':' + A.password, body: FILE });
check('a PUT with no Content-Range is refused', r.status === 400 && r.data && r.data.code === 'content_range_invalid', r.text);

r = await call('PUT', '/v1/cdn/' + key + '/resume', { basic: B.e164 + ':' + B.password, headers: { 'content-range': 'bytes */' + FILE.length } });
check("another account cannot touch somebody else's upload", r.status === 403, r.status);

/* ---------- 6. the ceiling, and no store ---------- */
{
  const small = Object.assign({}, env, { ATTACH_MAX_BYTES: '512' });
  r = await call('POST', '/v4/attachments/form/upload?uploadLength=2000', { basic: A.e164 + ':' + A.password, env: small });
  check('a file over the ceiling is 413', r.status === 413 && r.data && r.data.code === 'attachment_too_large', r.text);
  check('and the answer says what the ceiling is', r.data && r.data.max === 512, r.data);
  r = await call('POST', '/v4/attachments/form/upload?uploadLength=512', { basic: A.e164 + ':' + A.password, env: small });
  check('a file at the ceiling is fine', r.status === 200, r.text);
  const noStore = { TURSO_URL: 'https://shim.local', TURSO_TOKEN: 'shim', DB: appDB };
  r = await call('POST', '/v4/attachments/form/upload?uploadLength=10', { basic: A.e164 + ':' + A.password, env: noStore });
  check('with no store bound the form says so', r.status === 503 && r.data && r.data.code === 'storage_unavailable', r.text);
  r = await call('GET', '/attachments/' + key, { env: noStore });
  check('and so does the download', r.status === 503, r.status);
}

/* ---------- 7. the same flow over R2 ---------- */
{
  const r2 = makeR2();
  const r2env = Object.assign({}, env, { ATTACHMENTS: r2 });
  delete r2env.MEDIA;
  r = await call('POST', '/v4/attachments/form/upload?uploadLength=' + FILE.length, { basic: A.e164 + ':' + A.password, env: r2env });
  check('R2 takes the form', r.status === 200 && /^[0-9a-f]{64}$/.test(r.data.key), r.text);
  const k2 = r.data.key;
  r = await call('PUT', '/v1/cdn/' + k2 + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes */' + FILE.length }, env: r2env });
  check('R2 answers 308 before the bytes', r.status === 308, r.status);
  r = await call('PUT', '/v1/cdn/' + k2 + '/resume', { basic: A.e164 + ':' + A.password, headers: { 'content-range': 'bytes 0-' + (FILE.length - 1) + '/' + FILE.length }, body: FILE, env: r2env });
  check('R2 takes the bytes', r.status === 200, r.status);
  r = await call('GET', '/attachments/' + k2, { env: r2env });
  check('R2 gives them back unchanged', r.status === 200 && Buffer.compare(Buffer.from(r.bytes), Buffer.from(FILE)) === 0, r.status);
  r = await call('GET', '/attachments/' + k2, { headers: { range: 'bytes=100-199' }, env: r2env });
  check('and R2 answers a range too', r.status === 206 && r.bytes.byteLength === 100, [r.status, r.bytes.byteLength]);
}

/* ---------- 8. nothing deletes an attachment ---------- */
{
  const before = kv.map.size;
  r = await call('DELETE', '/attachments/' + key);
  check('there is no delete route', r.status !== 200, r.status);
  r = await call('DELETE', '/v1/cdn/' + key);
  check('and none on the cdn path either', r.status !== 200, r.status);
  check('the store still holds every object', kv.map.size === before, [before, kv.map.size]);
  r = await call('GET', '/attachments/' + key);
  check('and the file still downloads', r.status === 200 && r.bytes.byteLength === FILE.length, r.status);
}

/* ---------- 9. the bytes are never touched ---------- */
{
  const enc = new Uint8Array([0x00, 0xff, 0x10, 0x80, 0x7f, 0x00, 0xfe]);
  r = await call('POST', '/v4/attachments/form/upload?uploadLength=' + enc.length, { basic: B.e164 + ':' + B.password });
  const k3 = r.data.key;
  r = await call('PUT', '/v1/cdn/' + k3 + '/resume', { basic: B.e164 + ':' + B.password, headers: { 'content-range': 'bytes 0-' + (enc.length - 1) + '/' + enc.length }, body: enc });
  check('a blob with every kind of byte uploads', r.status === 200, r.status);
  r = await call('GET', '/attachments/' + k3);
  check('and comes back bit for bit', r.status === 200 && r.bytes.byteLength === enc.length && Buffer.compare(Buffer.from(r.bytes), Buffer.from(enc)) === 0, Array.from(r.bytes));
}

restoreFetch();
console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
