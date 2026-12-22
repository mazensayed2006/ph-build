/* bridge/deploy.mjs — publish the bridge worker and point it at Turso.

   usage:
     CF_TOKEN_FILE=/home/sandbox/.vault/cloudflare-deploy-token-70d9d4/password \
     TURSO_URL=https://<db>-<org>.turso.io \
     TURSO_TOKEN_FILE=/path/to/turso-token \
     node bridge/deploy.mjs

   Deploys to its OWN worker (phone-health-bridge). The web app's worker (phone-health-preview)
   is never touched: the disguise keeps serving exactly the code it serves today.
   Secrets are read from files and never printed.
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
if (!TURSO_URL) throw new Error('TURSO_URL is required');
const TURSO = TURSO_TOKEN_FILE ? fs.readFileSync(TURSO_TOKEN_FILE, 'utf8').trim() : '';
if (!TURSO) throw new Error('TURSO_TOKEN_FILE is required');

const source = fs.readFileSync(path.join(ROOT, 'src/bridge.js'), 'utf8');
const metadata = {
  main_module: 'worker.js',
  compatibility_date: '2026-12-01',
  bindings: [{ type: 'plain_text', name: 'BRIDGE_VERSION', text: '1' }]
};

/* 1. upload the module */
const form = new FormData();
form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }), 'metadata.json');
form.append('worker.js', new Blob([source], { type: 'application/javascript+module' }), 'worker.js');
const up = await fetch(`${API}/accounts/${ACC}/workers/scripts/${NAME}`, {
  method: 'PUT', headers: { authorization: 'Bearer ' + CF }, body: form
});
const upJson = await up.json();
console.log('upload:', up.status, JSON.stringify({ ok: upJson.success, id: upJson.result && upJson.result.id, errors: upJson.errors }));
if (!upJson.success) process.exit(1);

/* 2. secrets the worker reads at runtime */
const secrets = [['TURSO_URL', TURSO_URL], ['TURSO_TOKEN', TURSO]];
if (FCM_PROJECT_ID && FCM_CLIENT_EMAIL && FCM_PRIVATE_KEY_FILE) {
  const pem = fs.readFileSync(FCM_PRIVATE_KEY_FILE, 'utf8').trim();
  if (!pem) throw new Error('FCM private key file is empty');
  secrets.push(['FCM_PROJECT_ID', FCM_PROJECT_ID], ['FCM_CLIENT_EMAIL', FCM_CLIENT_EMAIL], ['FCM_PRIVATE_KEY', pem]);
} else {
  console.log('firebase: not configured (FCM_PROJECT_ID / FCM_CLIENT_EMAIL / FCM_PRIVATE_KEY_FILE unset) - no push will be sent');
}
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
