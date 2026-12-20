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
fs.writeFileSync('/downloads/phone-health/dist/meta.json', JSON.stringify(meta));
fs.chmodSync('/downloads/phone-health/dist/meta.json', 0o600);
console.log('meta ok');
