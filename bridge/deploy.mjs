/* bridge/deploy.mjs — publish the bridge worker and point it at Turso.

   usage:
     CF_TOKEN_FILE=/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password \
     TURSO_URL=https://<db>-<org>.turso.io \
     TURSO_TOKEN_FILE=/path/to/turso-token \
     FCM_PRIVATE_KEY_FILE=/path/to/service-account.json \
     MEDIA_KV_ID=<kv-namespace-id> \
     node bridge/deploy.mjs

   Deploys to its OWN worker (phone-health-bridge). The web app's worker (phone-health-preview)
   is never touched: the disguise keeps serving exactly the code it serves today.
   Secrets are read from files and never printed.

   Firebase is optional: point FCM_PRIVATE_KEY_FILE at the service-account JSON exactly as the
   Firebase console downloads it, and project_id / client_email are read out of that same file when
   the env vars are not set; only private_key is uploaded. A file that already holds just the PEM
   private key still works.

   Attachments need a store: MEDIA_KV_ID binds a KV namespace as MEDIA, R2_BUCKET_NAME binds an R2
   bucket as ATTACHMENTS, and ATTACH_MAX_BYTES sets the ceiling. With neither named the worker keeps
   the binding it already has (a redeploy does not remove it); with none bound the attachment routes
   answer 503 storage_unavailable.

   Turso is optional too: with no TURSO_URL or no readable TURSO_TOKEN_FILE the worker is still
   uploaded and the existing TURSO_URL / TURSO_TOKEN secrets are left exactly as they are, instead
   of being overwritten with nothing.
*/
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..');
const ACC = process.env.CF_ACCOUNT || 'c95b42cb34739f7cf4a5f676045e5dc1';
const NAME = process.env.WORKER_NAME || 'phone-health-bridge';
const API = 'https://api.cloudflare.com/client/v4';
const CF_FILE = process.env.CF_TOKEN_FILE || '/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password';
const TURSO_URL = String(process.env.TURSO_URL || '').trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
const TURSO_TOKEN_FILE = process.env.TURSO_TOKEN_FILE || '';
/* Firebase, optional: without it the worker still stores and serves everything, it just cannot
   wake a closed app. The service account JSON is a Google credential, so only the three fields the
   worker reads are set, and the private key travels from a file, never from the command line. */
const FCM_PROJECT_ID = String(process.env.FCM_PROJECT_ID || '').trim();
const FCM_CLIENT_EMAIL = String(process.env.FCM_CLIENT_EMAIL || '').trim();
const FCM_PRIVATE_KEY_FILE = process.env.FCM_PRIVATE_KEY_FILE || '';

const CF = fs.readFileSync(CF_FILE, 'utf8').trim();
if (!CF) throw new Error('cloudflare token file is empty');

/* Turso: a missing or unreadable token file must never overwrite a working secret with nothing. */
let TURSO = '';
if (!TURSO_URL) {
  console.log('turso: TURSO_URL unset - TURSO_URL/TURSO_TOKEN are left as they are');
} else if (!TURSO_TOKEN_FILE) {
  console.log('turso: TURSO_TOKEN_FILE unset - TURSO_URL/TURSO_TOKEN are left as they are');
} else {
  try { TURSO = fs.readFileSync(TURSO_TOKEN_FILE, 'utf8').trim(); } catch (e) { TURSO = ''; }
  if (!TURSO) console.log('turso: TURSO_TOKEN_FILE is missing or empty - TURSO_URL/TURSO_TOKEN are left as they are');
}

const source = fs.readFileSync(path.join(ROOT, 'src/bridge.js'), 'utf8');
/* The passkey routes are scoped to these four. They are plain text on purpose: none is a secret.
   The certificate fingerprint is published anyway - it is the same value assetlinks.json serves to
   Google - and a placeholder here would publish a statement that verifies nothing. */
const RP_ID = process.env.RP_ID || 'phone-health-bridge.studentmailmail28.workers.dev';
const RP_ORIGIN = process.env.RP_ORIGIN || 'https://phone-health-bridge.studentmailmail28.workers.dev';
const ANDROID_PACKAGE = process.env.ANDROID_PACKAGE || 'com.devicehealth.app';
const ANDROID_SHA256_RELEASE = process.env.ANDROID_SHA256_RELEASE || '81:BB:37:E6:92:89:18:35:83:06:0D:3E:A4:3D:34:0E:0E:03:D3:AC:C7:B4:34:84:47:33:73:EF:02:72:CC:6E';

const metadata = {
  main_module: 'worker.js',
  compatibility_date: '2026-12-01',
  bindings: [
    { type: 'plain_text', name: 'BRIDGE_VERSION', text: '1' },
    { type: 'plain_text', name: 'RP_ID', text: RP_ID },
    { type: 'plain_text', name: 'RP_ORIGIN', text: RP_ORIGIN },
    { type: 'plain_text', name: 'ANDROID_PACKAGE', text: ANDROID_PACKAGE },
    { type: 'plain_text', name: 'ANDROID_SHA256_RELEASE', text: ANDROID_SHA256_RELEASE },
    /* the app's own database. sessions and users live here, and both the passkey routes and the
       identity routes read them through the same accessor (src/bridge.js appDb). Without this
       binding a source deploy would answer 503 to every passkey call and 503 identity_unavailable
       to every link call - the live worker has it, this file did not. */
    { type: 'd1', name: 'DB', id: process.env.BRIDGE_D1_ID || '80ff17ef-b36f-4fe4-be5c-17b98d8f7948' }
  ]
};

/* Attachments need somewhere to put the bytes, and a worker can only use a store it is bound to.
   KV (`MEDIA`) first, because that is what the api worker already uses; an R2 bucket if one is
   named instead. Without either the four attachment routes answer 503 storage_unavailable - which
   is honest, but silent unless it is said here. */
const MEDIA_KV_ID = String(process.env.MEDIA_KV_ID || '').trim();
const R2_BUCKET_NAME = String(process.env.R2_BUCKET_NAME || '').trim();
const ATTACH_MAX_BYTES = String(process.env.ATTACH_MAX_BYTES || '').trim();
if (MEDIA_KV_ID) {
  metadata.bindings.push({ type: 'kv_namespace', name: 'MEDIA', namespace_id: MEDIA_KV_ID });
} else if (R2_BUCKET_NAME) {
  metadata.bindings.push({ type: 'r2_bucket', name: 'ATTACHMENTS', bucket_name: R2_BUCKET_NAME });
} else {
  console.log('attachments: no MEDIA_KV_ID and no R2_BUCKET_NAME - the worker keeps whatever MEDIA/R2 binding it already has; with none bound the attachment routes answer 503');
}
if (ATTACH_MAX_BYTES) metadata.bindings.push({ type: 'plain_text', name: 'ATTACH_MAX_BYTES', text: ATTACH_MAX_BYTES });

/* 1. upload the module */
const form = new FormData();
form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }), 'metadata.json');
form.append('worker.js', new Blob([source], { type: 'application/javascript+module' }), 'worker.js');
/* src/bridge.js imports './webauthn.mjs'. A worker module can only resolve a specifier to a module
   uploaded in the same script, so both files travel together; without the second one the upload
   fails instead of silently dropping the passkey routes. */
const webauthn = fs.readFileSync(path.join(ROOT, 'src/webauthn.mjs'), 'utf8');
form.append('webauthn.mjs', new Blob([webauthn], { type: 'application/javascript+module' }), 'webauthn.mjs');
const up = await fetch(`${API}/accounts/${ACC}/workers/scripts/${NAME}`, {
  method: 'PUT', headers: { authorization: 'Bearer ' + CF }, body: form
});
const upJson = await up.json();
console.log('upload:', up.status, JSON.stringify({ ok: upJson.success, id: upJson.result && upJson.result.id, errors: upJson.errors }));
if (!upJson.success) process.exit(1);

/* 2. secrets the worker reads at runtime */
const secrets = [];
if (TURSO) secrets.push(['TURSO_URL', TURSO_URL], ['TURSO_TOKEN', TURSO]);

/* Firebase: accept the whole service-account JSON the console downloads, or a bare PEM file. */
let fcmProject = FCM_PROJECT_ID, fcmEmail = FCM_CLIENT_EMAIL, fcmPem = '';
if (FCM_PRIVATE_KEY_FILE) {
  let raw = '';
  try { raw = fs.readFileSync(FCM_PRIVATE_KEY_FILE, 'utf8').trim(); } catch (e) { raw = ''; }
  if (!raw) throw new Error('FCM private key file is missing or empty: ' + FCM_PRIVATE_KEY_FILE);
  let parsed = null;
  try { parsed = JSON.parse(raw); } catch (e) { parsed = null; }
  if (parsed && typeof parsed === 'object' && parsed.private_key) {
    fcmPem = String(parsed.private_key).trim();
    if (!fcmProject) fcmProject = String(parsed.project_id || '').trim();
    if (!fcmEmail) fcmEmail = String(parsed.client_email || '').trim();
  } else {
    fcmPem = raw;
  }
}
if (fcmPem && fcmProject && fcmEmail) {
  secrets.push(['FCM_PROJECT_ID', fcmProject], ['FCM_CLIENT_EMAIL', fcmEmail], ['FCM_PRIVATE_KEY', fcmPem]);
} else if (FCM_PRIVATE_KEY_FILE) {
  console.log('firebase: incomplete - a private key plus project_id and client_email are needed (env vars or the JSON file); FCM secrets not set');
} else {
  console.log('firebase: not configured (FCM_PRIVATE_KEY_FILE unset) - no push will be sent');
}
if (!secrets.length) console.log('secrets: nothing to set; the worker keeps the ones it already has');
for (const [nm, val] of secrets) {
  const r = await fetch(`${API}/accounts/${ACC}/workers/scripts/${NAME}/secrets`, {
    method: 'PUT',
    headers: { authorization: 'Bearer ' + CF, 'content-type': 'application/json' },
    body: JSON.stringify({ name: nm, type: 'secret_text', text: val })
  });
  const d = await r.json();
  console.log(`secret ${nm}:`, r.status, d.success);
  if (!d.success) process.exit(1);
}

/* 3. a workers.dev route, so the client has a stable origin */
const sub = await fetch(`${API}/accounts/${ACC}/workers/scripts/${NAME}/subdomain`, {
  method: 'POST',
  headers: { authorization: 'Bearer ' + CF, 'content-type': 'application/json' },
  body: JSON.stringify({ enabled: true, previews_enabled: false })
});
const subJson = await sub.json();
console.log('subdomain:', sub.status, subJson.success);

/* 4. prove it answers */
const origin = `https://${NAME}.studentmailmail28.workers.dev`;
for (let i = 0; i < 10; i++) {
  const p = await fetch(origin + '/ping');
  if (p.status === 200) { console.log('ping:', p.status, await p.text(), '→', origin); process.exit(0); }
  await new Promise(r => setTimeout(r, 2000));
}
console.log('ping did not answer 200 yet at', origin);
process.exit(1);
