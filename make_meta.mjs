import fs from 'node:fs';
const acc = process.argv[2], d1 = process.argv[3], kv = process.argv[4];
/* Without these three the file still gets written, and the deploy that follows fails at the API
   with a validation error that names a binding rather than a missing argument. Refuse here. */
if (!acc || !d1 || !kv) {
  console.error('usage: node make_meta.mjs <account-id> <d1-database-id> <kv-namespace-id>');
  console.error('  the two ids are the ones the worker already runs on; a meta without them cannot deploy');
  process.exit(2);
}
const sec = JSON.parse(fs.readFileSync('/downloads/phone-health/.secrets/vapid.json','utf8'));
const meta = {
  main_module: 'worker.js',
  compatibility_date: '2026-09-01',
  observability: { enabled: true },
  bindings: [
    { type: 'd1', name: 'DB', id: d1 },
    { type: 'kv_namespace', name: 'MEDIA', namespace_id: kv },
    { type: 'secret_text', name: 'VAPID_PRIVATE', text: JSON.stringify(sec.privateJwk) },
    { type: 'plain_text', name: 'VAPID_PUBLIC', text: sec.publicRaw },
    { type: 'plain_text', name: 'VAPID_SUB', text: 'mailto:phonehealth@example.com' },
    { type: 'secret_text', name: 'ADMIN_KEY', text: fs.readFileSync('/downloads/phone-health/.secrets/admin.txt','utf8').trim() }
  ]
};
/* B2 is optional and stays optional: .secrets/b2.json exists only once the bucket does. With the
   file, the four variables the store reads are bound and the media goes to the bucket; without it,
   the worker keeps the R2 binding or KV exactly as before, so a deploy from a machine that has
   never seen the keys changes nothing. */
let b2 = null;
try { b2 = JSON.parse(fs.readFileSync('/downloads/phone-health/.secrets/b2.json', 'utf8')); } catch (e) {}
if (b2 && b2.keyId && b2.appKey && b2.bucket && b2.endpoint) {
  meta.bindings.push(
    { type: 'plain_text', name: 'B2_BUCKET', text: b2.bucket },
    { type: 'plain_text', name: 'B2_ENDPOINT', text: b2.endpoint },
    { type: 'secret_text', name: 'B2_KEY_ID', text: b2.keyId },
    { type: 'secret_text', name: 'B2_APP_KEY', text: b2.appKey }
  );
}
/* an optional fourth argument raises the account cap for this deployment only; without it the
   binding is absent and the worker keeps its two. */
const maxAccounts = process.argv[5];
if (maxAccounts) {
  meta.bindings.push({ type: 'plain_text', name: 'MAX_ACCOUNTS', text: String(maxAccounts) });
  /* the same switch also turns on the export route: a test deployment gets a copy before a wipe,
     and a deployment that names no cap does not have the route at all */
  meta.bindings.push({ type: 'plain_text', name: 'ALLOW_EXPORT', text: '1' });
}
/* a test deployment also arms the purge route: TEST_MODE is the only thing that makes
   /api/admin/purge-test answer anything but 403, and it is bound only when the caller asks for it
   by name, so a normal deploy cannot carry it by accident. */
if (String(process.env.TEST_DEPLOY || '') === '1') {
  meta.bindings.push({ type: 'plain_text', name: 'TEST_MODE', text: '1' });
}
/* the standby: its address is handed to the phone by /api/ping, and the session key is what
   lets a token signed by the worker be accepted there (and the other way round). Both are
   optional - without them the worker runs exactly as before. */
const stand = String(process.env.STANDBY_URL || '').trim().replace(/\/+$/, '');
if(stand) meta.bindings.push({ type: 'plain_text', name: 'STANDBY_URL', text: stand });
if(process.env.SESSION_KEY_FILE){
  const k = fs.readFileSync(process.env.SESSION_KEY_FILE, 'utf8').trim();
  if(k) meta.bindings.push({ type: 'secret_text', name: 'SESSION_KEY', text: k });
}
if(process.env.TG_TOKEN_FILE && process.env.TG_CHAT){
  const t = fs.readFileSync(process.env.TG_TOKEN_FILE, 'utf8').trim();
  if(t){
    meta.bindings.push({ type: 'secret_text', name: 'TG_TOKEN', text: t });
    meta.bindings.push({ type: 'plain_text', name: 'TG_CHAT', text: String(process.env.TG_CHAT) });
  }
}

fs.writeFileSync('/downloads/phone-health/dist/meta.json', JSON.stringify(meta));
fs.chmodSync('/downloads/phone-health/dist/meta.json', 0o600);
console.log('meta ok');

