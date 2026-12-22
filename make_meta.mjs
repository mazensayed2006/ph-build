import fs from 'node:fs';
const acc = process.argv[2], d1 = process.argv[3], kv = process.argv[4];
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

