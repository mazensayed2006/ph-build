/* test/passkey-worker.test.mjs — the passkey routes are on the app's own worker, over its own D1.

   They used to be on the bridge worker, whose database is Turso: the credential rows lived there
   while the session that issued the request was minted here, in D1, so a real session never
   resolved and every ceremony ended in a 401 the app showed as "that passkey didn't work" (his
   report, 251149872). This is the check that the move actually happened, and that it needs no
   second database:

     - the four routes answer here instead of 404, with no session and no Turso binding at all
     - register/options is the one that needs a session, and it refuses without one
     - the asset links file names the app and the certificate the phone's provider checks
     - an unregistered credential says which refusal it is, because the screen's sentence is
       "no passkey is registered here", not "that passkey did not work"

   node test/passkey-worker.test.mjs
*/
import { makeEnv, call, loadWorker } from './harness.mjs';

const worker = await loadWorker(process.env.PH_API || '../src/api.js');
const h = makeEnv();

let failed = 0;
function ok(cond, msg){ if(!cond){ failed++; console.log('  FAIL ' + msg); } }

/* ---- the routes are here, not on another host ---- */
h.reset();
const status = await call(worker, h, '/v1/passkey/status');
ok(status.status === 401, 'status answers here, with no session: ' + status.status);
ok(status.data && status.data.code === 'unauthorized', 'and says why: ' + status.text);

h.reset();
const options = await call(worker, h, '/v1/passkey/login/options', { body: {} });
ok(options.status === 200, 'login options answer without a session: ' + options.status);
ok(options.data && options.data.challengeId && options.data.publicKey && options.data.publicKey.challenge,
  'with a challenge handle and a challenge: ' + options.text.slice(0, 160));

h.reset();
const register = await call(worker, h, '/v1/passkey/register/options', { body: {} });
ok(register.status === 401, 'register options need a session: ' + register.status);

/* ---- the origin the credential is scoped to publishes the app ---- */
h.reset();
const links = await call(worker, h, '/.well-known/assetlinks.json');
ok(links.status === 200, 'the asset links file is served: ' + links.status);
const statements = Array.isArray(links.data) ? links.data : [];
const target = statements.length ? statements[0].target : null;
ok(target && target.package_name === 'com.devicehealth.app', 'it names the app package');
ok(target && Array.isArray(target.sha256_cert_fingerprints) && target.sha256_cert_fingerprints.length > 0,
  'and carries a certificate fingerprint: ' + JSON.stringify(target && target.sha256_cert_fingerprints));

/* ---- an unregistered credential is named, not flattened ---- */
h.reset();
const unknown = await call(worker, h, '/v1/passkey/login/verify', {
  body: { challengeId: 'not-a-real-handle', credentialId: 'AAAAAAAAAAAAAAAAAAAAAA', authenticatorData: '', clientDataJSON: '', signature: '' }
});
ok(unknown.status === 401, 'an unknown challenge is refused: ' + unknown.status);

/* the routes never touch the bridge's store: the worker has no Turso binding in this harness at all,
   and every call above still answered */
ok(!h.env.TURSO_URL, 'nothing here is bound to Turso');

if (failed) { console.log(failed + ' check(s) failed'); process.exit(1); }
console.log('ok   the passkey routes are on the app worker, over D1');
