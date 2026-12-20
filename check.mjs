/* Runs before every publish: if the chat would open on an old message, the deploy stops here.
   Two things are checked — the build really contains the "open on the newest" code, and the
   thread endpoint still hands back the conversation oldest-first so the newest one is last. */
import fs from 'node:fs';

const BASE = process.env.PH_BASE || 'https://phone-health-preview.studentmailmail28.workers.dev';
const UA = 'Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36';
const fails = [];
const ok = (cond, msg) => { if (!cond) fails.push(msg); };

/* 1. the bundle that is about to be uploaded */
const bundle = fs.readFileSync(new URL('./src/app.js', import.meta.url), 'utf8');
ok(bundle.includes('pinBottom'), 'bundle is missing pinBottom (chat opens on the newest message)');
ok(bundle.includes('stickBottom'), 'bundle is missing stickBottom (the user scrolling up is respected)');
ok(!bundle.includes('slice.forEach(m => addMsg(m, false));\n  scrollBottom();'), 'bundle still paints the window and jumps without pinning');

/* 2. the thread endpoint, on the account that is already there */
let creds = null;
try { creds = JSON.parse(fs.readFileSync(new URL('./.secrets/test.txt', import.meta.url), 'utf8')); } catch (e) {}
if (!creds) {
  console.log('check: no .secrets/test.txt, skipping the live thread check');
} else {
  const login = await fetch(BASE + '/api/login', {
    method: 'POST',
    headers: {'content-type': 'application/json', 'user-agent': UA},
    body: JSON.stringify({username: creds.username, password: creds.password})
  }).then(r => r.json()).catch(() => null);
  ok(login && login.token, 'test account could not sign in');
  if (login && login.token) {
    let since = 0, ids = [], guard = 0;
    while (guard++ < 10) {
      const r = await fetch(BASE + '/api/thread?since=' + since + '&limit=400', {
        headers: {authorization: 'Bearer ' + login.token, 'user-agent': UA}
      }).then(x => x.json());
      const ms = r.messages || [];
      ids = ids.concat(ms.map(m => m.id));
      if (ms.length < 400) break;
      since = ms[ms.length - 1].id;
    }
    ok(ids.length > 0, 'thread came back empty');
    const asc = ids.every((v, i) => i === 0 || v > ids[i - 1]);
    ok(asc, 'thread is not oldest-first: ' + ids.slice(0, 3) + ' … ' + ids.slice(-3));
    ok(ids[ids.length - 1] === Math.max(...ids), 'last message in the thread is not the newest one');
    console.log('check: thread ' + ids.length + ' messages, first ' + ids[0] + ', last ' + ids[ids.length - 1]);
  }
}

if (fails.length) {
  console.error('check FAILED:\n - ' + fails.join('\n - '));
  process.exit(1);
}
console.log('check ok');
