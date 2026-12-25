/* test/bridge-passkey-source.test.mjs - the passkey block has to exist in the source, not only in
   the deployed bundle.

   On 2026-12-22 the live bridge served /v1/passkey/* and /.well-known/assetlinks.json from code that
   was in the bundle and nowhere in the repo, so a deploy built from source would have dropped both.
   The block now lives in src/bridge.js, ahead of the TURSO_URL guard, with src/webauthn.mjs next to
   it. These checks are the guard against that happening again:

     - src/webauthn.mjs is byte-identical to the module the deployer extracted (no drift)
     - the asset links file is answered with no database configured at all (that is *why* the block
       sits before the guard)
     - a deployment with no RP_ID answers 503 instead of pretending
     - the passkey routes answer 503 "not-ready" instead of a stack trace when the tables are not
       reachable
     - the bridge's own routes still behave exactly as before (nothing shadowed)
*/
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const ROOT = path.resolve(new URL('..', import.meta.url).pathname);
const sha = (f) => crypto.createHash('sha256').update(fs.readFileSync(f)).digest('hex');

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

/* 1. one canonical module, no drift between the two copies */
const srcWa = path.join(ROOT, 'src/webauthn.mjs');
const designWa = path.join(ROOT, 'bridge/webauthn.mjs');
check('src/webauthn.mjs exists', fs.existsSync(srcWa));
check('the two copies are the same file', fs.existsSync(designWa) && sha(srcWa) === sha(designWa), [fs.existsSync(designWa) ? sha(designWa) : 'missing', sha(srcWa)]);
/* OURS: the hash of the module as this commit ships it. The bridge deployer extracts this file, so
   the pin is the drift alarm between the source and the running bundle - but a deploy is a separate
   step, and until it happens the routes this version adds (list, remove) answer 404 while the
   refusal they carry is not live either. Refresh this pin in the same commit as the deploy. */
check('the module is the one this commit ships', sha(srcWa) === '56068cac61067e4b219670ce460215a16ae3019921d294ac7737ecc374a739d5', sha(srcWa));

const worker = (await import(pathToFileURL(path.join(ROOT, 'src/bridge.js')).href)).default;

async function call(env, pathname, opts) {
  opts = opts || {};
  const headers = Object.assign({}, opts.headers || {});
  const req = new Request('https://bridge.local' + pathname, { method: opts.method || 'GET', headers: headers });
  const res = await worker.fetch(req, env, {});
  const text = await res.text();
  let data = null;
  try { data = JSON.parse(text); } catch (e) { data = null; }
  return { status: res.status, data: data, text: text };
}

const PASSKEYS = {
  RP_ID: 'phone-health-bridge.studentmailmail28.workers.dev',
  RP_ORIGIN: 'https://phone-health-bridge.studentmailmail28.workers.dev',
  ANDROID_PACKAGE: 'com.devicehealth.app',
  ANDROID_SHA256_RELEASE: '81:BB:37:E6:92:89:18:35:83:06:0D:3E:A4:3D:34:0E:0E:03:D3:AC:C7:B4:34:84:47:33:73:EF:02:72:CC:6E'
};

/* 2. the asset links file, on a worker with NO database at all */
let r = await call(Object.assign({}, PASSKEYS), '/.well-known/assetlinks.json');
check('asset links answer without a database configured', r.status === 200, r.text.slice(0, 200));
check('and name the package and its fingerprint', Array.isArray(r.data) && r.data[0] && r.data[0].target.package_name === 'com.devicehealth.app'
  && r.data[0].target.sha256_cert_fingerprints[0] === PASSKEYS.ANDROID_SHA256_RELEASE, r.data);

/* 3. a deployment without the passkey bindings says so */
r = await call({}, '/.well-known/assetlinks.json');
check('no RP_ID -> 503 passkeys not configured', r.status === 503 && /passkeys not configured/.test(r.text), r.text);

/* 4. the passkey routes, with the tables unreachable, answer a named 503 */
r = await call(Object.assign({ TURSO_URL: 'https://unreachable.invalid', TURSO_TOKEN: 'x' }, PASSKEYS), '/v1/passkey/status', { headers: { authorization: 'Bearer deadbeefdeadbeef' } });
check('a passkey route with no reachable tables is 503 not-ready', r.status === 503 && r.data && r.data.code === 'not-ready', r.text.slice(0, 200));

/* 5. nothing of the bridge's own surface was shadowed by the block */
r = await call({ TURSO_URL: 'https://unreachable.invalid', TURSO_TOKEN: 'x' }, '/ping');
check('/ping still answers', r.status === 200 && r.text === 'OK', r.text);
r = await call({ TURSO_URL: 'https://unreachable.invalid', TURSO_TOKEN: 'x' }, '/v1/accounts/whoami');
check('whoami without credentials is still 401', r.status === 401, r.status);
r = await call({ TURSO_URL: 'https://unreachable.invalid', TURSO_TOKEN: 'x' }, '/v1/identity/session');
check('the identity route is still 401 without a bearer', r.status === 401 && r.data.code === 'app_session_invalid', r.data);
r = await call({}, '/v1/accounts/whoami');
check('and the database guard still answers 500 when Turso is unset', r.status === 500 && /database not configured/.test(r.text), r.text);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
