/* test/admin-cleanup-accounts.test.mjs - the cleanup by account id (contract §13).

   Mazen kept two accounts and asked for the rest to go. This route names those rows by id, in code,
   and nothing in a request can add to the list. What is checked, in the order that matters:

     - who reaches it: the cleanup code, or the admin key; nothing else
     - the ten ids go, their sessions go, the accounts around them stay and can still log in
     - the bridge rows that belong to those accounts go, and a bridge account used by a kept account
       is not touched
     - an id on the list that is the owner, is paired, or is holding a bridge account someone else
       uses stops the whole run with 409 - and the four guards each prove it by deleting nothing
     - an account outside the list that points at one of these stops the run too: deleting it would
       leave a real account paired with nothing
     - a body or a query cannot name a row; an id that is not there is reported, not an error
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import fs from 'node:fs';
import path from 'node:path';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const ROOT = path.dirname(new URL(import.meta.url).pathname) + '/..';

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 600)); } };

const CODE = 'the-cleanup-code';
const KEY = 'test-admin-key';
const LIST = [18, 19, 20, 21, 22, 23, 24, 26, 27, 30];
const KEPT = [5, 6, 25, 28, 29];

const h = makeEnv();
h.env.MAX_ACCOUNTS = '50';
h.env.CLEANUP_CODE = CODE;

await call(worker, h, '/api/me');   /* the schema is made on the first request */
fs.readFileSync(path.join(ROOT, 'schema-bridge.sql'), 'utf8')
  .split('\n').map(function(l){ return l.replace(/--.*$/, ''); }).join('\n').split(';')
  .map(function(t){ return t.trim(); }).filter(Boolean)
  .forEach(function(t){ h.sql.exec(t); });

const TABLES = ['sessions', 'users', 'bridge_links', 'bridge_prekeys', 'bridge_devices', 'bridge_envelopes',
                'bridge_push_tokens', 'bridge_key_backups', 'bridge_accounts'];
function wipe(){
  TABLES.forEach(function(t){ h.sql.exec('DELETE FROM ' + t); });
  h.env.MEDIA.delete('cfg/owner');
}
const count = (t) => Number(h.sql.prepare('SELECT count(*) AS n FROM ' + t).get().n);
const present = (id) => Number(h.sql.prepare('SELECT count(*) AS n FROM users WHERE id = ?').get(id).n) === 1;

/* the deployed server's accounts, by id: 5 (maazz, the owner) and 6 (ammon) stay, the ten on the
   list go, and three more accounts sit outside both to prove nothing spreads */
function seed(){
  const now = Date.now();
  const rows = [[5, 'maazz'], [6, 'ammon']]
    .concat(LIST.map(function(id, i){ return [id, ['test_1', 'test_2', 'test_emu_1', 'test_emu_2', 'test_pair_a', 'test_pair_b', 'test_lone', 'amoon', 'mazen-test', 'mazx'][i]]; }))
    .concat([[25, 'keep_25'], [28, 'keep_28'], [29, 'keep_29']]);
  rows.forEach(function(r){
    h.sql.prepare('INSERT INTO users (id, username, display_name, salt, hash, created_at) VALUES (?, ?, ?, ?, ?, ?)').run(r[0], r[1], r[1], 's', 'h', now);
    h.sql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)').run('tok-' + r[0], r[0], now, now + 86400000);
  });
  /* bridge accounts: two for accounts on the list, one for a kept account, one for nobody */
  const acc = {};
  [[101, '+20100000101', 18], [102, '+20100000102', 22], [103, '+20100000103', 6], [104, '+20100000104', null]].forEach(function(a){
    h.sql.prepare('INSERT INTO bridge_accounts (id, e164, aci, pni, password, registration_id, pni_registration_id, created_at) VALUES (?, ?, ?, ?, ?, 1, 1, ?)').run(a[0], a[1], 'aci-' + a[0], 'pni-' + a[0], 'pw', now);
    h.sql.prepare('INSERT INTO bridge_devices (account_id, device_id, aci_identity_key, pni_identity_key, created_at) VALUES (?, 1, ?, ?, ?)').run(a[0], 'k', 'k', now);
    const dev = Number(h.sql.prepare('SELECT id FROM bridge_devices WHERE account_id = ?').get(a[0]).id);
    h.sql.prepare('INSERT INTO bridge_prekeys (device_row_id, identity, kind, key_id, public_key, created_at) VALUES (?, ?, ?, 1, ?, ?)').run(dev, 'aci', 'spk', 'pk', now);
    h.sql.prepare("INSERT INTO bridge_envelopes (destination_account, source_aci, type, content, client_timestamp, server_timestamp, server_guid, created_at) VALUES (?, 'src', 1, X'00', ?, ?, ?, ?)").run(a[0], now, now, 'g-' + a[0], now);
    h.sql.prepare('INSERT INTO bridge_push_tokens (account_id, token, updated_at) VALUES (?, ?, ?)').run(a[0], 't-' + a[0], now);
    h.sql.prepare("INSERT INTO bridge_key_backups (account_id, kdf_salt, kdf_iterations, wrapped_identity, created_at, updated_at) VALUES (?, 's', 1, X'00', ?, ?)").run(a[0], now, now);
    if (a[2]) h.sql.prepare('INSERT INTO bridge_links (user_id, account_id, created_at) VALUES (?, ?, ?)').run(a[2], a[0], now);
    acc[a[0]] = a[2];
  });
  return acc;
}

/* ---------- 1. who reaches it ---------- */
wipe();
seed();
let r = await call(worker, h, '/api/admin/cleanup-accounts', { body: {} });
check('no header is a 401', r.status === 401 && r.data.code === 'unauthorized', r.data);
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': 'wrong' }, body: {} });
check('a wrong code is a 401', r.status === 401, r.data);
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-key': 'wrong' }, body: {} });
check('a wrong admin key is a 401', r.status === 401, r.data);
check('and none of those deleted anything', count('users') === 15 && count('bridge_accounts') === 4, [count('users'), count('bridge_accounts')]);

/* ---------- 2. the run itself, by the admin key ---------- */
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-key': KEY }, body: {} });
check('the admin key opens it', r.status === 200 && r.data.ok === true, r.data);
check('the ten ids are gone', LIST.every(function(id){ return !present(id); }), LIST.filter(present));
check('the two kept accounts are still there', present(5) && present(6));
check('and so is everything else outside the list', KEPT.every(present), KEPT.filter(function(id){ return !present(id); }));
check('their sessions are still there', h.sql.prepare('SELECT count(*) AS n FROM sessions WHERE user_id IN (5,6,25,28,29)').get().n === 5);
check("the deleted accounts' sessions went", h.sql.prepare('SELECT count(*) AS n FROM sessions WHERE token LIKE ?').get('tok-1%').n === 0, h.sql.prepare('SELECT count(*) AS n FROM sessions WHERE token LIKE ?').get('tok-1%').n);
check('the two bridge accounts that belonged to them are gone', count('bridge_accounts') === 2, count('bridge_accounts'));
check("the kept account's bridge account is untouched", h.sql.prepare('SELECT count(*) AS n FROM bridge_accounts WHERE id = 103').get().n === 1);
check('and the unlinked one too', h.sql.prepare('SELECT count(*) AS n FROM bridge_accounts WHERE id = 104').get().n === 1);
check('their devices, prekeys, envelopes, tokens and backups went with them', count('bridge_devices') === 2 && count('bridge_prekeys') === 2 && count('bridge_envelopes') === 2 && count('bridge_push_tokens') === 2 && count('bridge_key_backups') === 2, [count('bridge_devices'), count('bridge_prekeys'), count('bridge_envelopes')]);
check('their link rows went', count('bridge_links') === 1, count('bridge_links'));
check('the counts add up', r.data.deleted.users === 10 && r.data.deleted.sessions === 10 && r.data.deleted.bridge_accounts === 2 && r.data.deleted.bridge_devices === 2, r.data.deleted);
check('and it names what it deleted', r.data.accounts.filter(function(a){ return a.kind === 'app'; }).length === 10 && r.data.accounts.filter(function(a){ return a.kind === 'bridge'; }).length === 2, r.data.accounts);
check('the names are the ones on the list', r.data.accounts.filter(function(a){ return a.kind === 'app'; }).map(function(a){ return a.id; }).sort(function(a, b){ return a - b; }).join(',') === '18,19,20,21,22,23,24,26,27,30', r.data.accounts);
check('nothing was skipped when all ten were there', Array.isArray(r.data.skipped) && r.data.skipped.length === 0, r.data.skipped);

/* the kept accounts still work */
const login = await call(worker, h, '/api/login', { body: { username: 'maazz', password: 'nope' } });
check('the kept owner account is still a row (its password is not the point here)', login.status === 401, login.status);
const me = await call(worker, h, '/api/me', { token: 'tok-5' });
check('and its session still answers', me.status === 200, me.status);

/* a second run is a 200 with zeros and ten "not found" notes */
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a second run deletes nothing', r.status === 200 && r.data.deleted.users === 0 && r.data.deleted.bridge_accounts === 0, r.data);
check('and says which ids were not there', r.data.skipped.length === 10 && r.data.skipped.every(function(s){ return s.reason === 'not found'; }), r.data.skipped);

/* ---------- 3. the guards: each one stops the whole run ---------- */
/* a) an id on the list that is the owner */
wipe(); seed();
await h.env.MEDIA.put('cfg/owner', 'test_1');
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('the owner on the list is a 409', r.status === 409 && r.data.code === 'cleanup_blocked', r.data);
check('and the blocked list says owner', r.data.blocked && r.data.blocked.some(function(b){ return b.reason === 'owner' && b.id === 18; }), r.data.blocked);
check('nothing was deleted', count('users') === 15 && count('bridge_accounts') === 4 && count('bridge_devices') === 4, [count('users'), count('bridge_accounts')]);
await h.env.MEDIA.delete('cfg/owner');

/* b) an id on the list that is paired */
wipe(); seed();
h.sql.prepare('UPDATE users SET peer_id = 6 WHERE id = 20').run();
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a paired id on the list is a 409', r.status === 409, r.data);
check('and the blocked list says paired', r.data.blocked && r.data.blocked.some(function(b){ return b.reason === 'paired' && b.id === 20; }), r.data.blocked);
check('nothing was deleted', count('users') === 15 && count('bridge_accounts') === 4, [count('users'), count('bridge_accounts')]);

/* b2) a pairing whose two sides are both on the list is not a block: both rows go in this run */
wipe(); seed();
h.sql.prepare('UPDATE users SET peer_id = 23 WHERE id = 22').run();
h.sql.prepare('UPDATE users SET peer_id = 22 WHERE id = 23').run();
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a pair inside the list does not stop the run', r.status === 200 && r.data.deleted.users === 10, [r.status, r.data]);
check('both sides of it are gone', !present(22) && !present(23));
check('and neither is left pointing at the other', h.sql.prepare('SELECT count(*) AS n FROM users WHERE peer_id IN (22,23)').get().n === 0, h.sql.prepare('SELECT count(*) AS n FROM users WHERE peer_id IN (22,23)').get().n);
check('while the kept accounts are untouched', KEPT.every(present));

/* b3) a pair with one side outside the list still stops it */
wipe(); seed();
h.sql.prepare('UPDATE users SET peer_id = 6 WHERE id = 18').run();
h.sql.prepare('UPDATE users SET peer_id = 18 WHERE id = 6').run();
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a pair that reaches outside the list is a 409', r.status === 409, r.data);
check('and the blocked list says which side reaches out', r.data.blocked && r.data.blocked.some(function(b){ return b.id === 18 && b.reason === 'paired' && b.peer === 6; }), r.data.blocked);
check('nothing was deleted', count('users') === 15 && count('bridge_accounts') === 4, [count('users'), count('bridge_accounts')]);

/* c) a kept account pointing at an id on the list */
wipe(); seed();
h.sql.prepare('UPDATE users SET peer_id = 19 WHERE id = 6').run();
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a kept account paired with one on the list is a 409', r.status === 409, r.data);
check('and the blocked list names the kept account', r.data.blocked && r.data.blocked.some(function(b){ return b.id === 6 && /paired with an account on the list/.test(b.reason); }), r.data.blocked);
check('nothing was deleted', count('users') === 15, count('users'));

/* d) a bridge account that belongs to an id on the list and is also used by a kept account */
wipe(); seed();
/* 101 was linked to 18 (on the list) and is now actively linked to 25 (kept): deleting it would
   take a working account's bridge account away */
h.sql.prepare("UPDATE bridge_links SET state = 'revoked', revoked_at = ? WHERE account_id = 101").run(Date.now());
h.sql.prepare("INSERT INTO bridge_links (user_id, account_id, state, created_at) VALUES (25, 101, 'active', ?)").run(Date.now());
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a bridge account used outside the list is a 409', r.status === 409, r.data);
check('and the blocked list names it', r.data.blocked && r.data.blocked.some(function(b){ return b.kind === 'bridge' && b.id === 101 && b.users && b.users.indexOf(25) >= 0; }), r.data.blocked);
check('nothing was deleted', count('users') === 15 && count('bridge_accounts') === 4, [count('users'), count('bridge_accounts')]);

/* ---------- 4. a request cannot name a row ---------- */
wipe(); seed();
r = await call(worker, h, '/api/admin/cleanup-accounts', {
  headers: { 'x-cleanup-code': CODE },
  body: { ids: [5, 6, 25, 28, 29], id: 5, users: [5, 6] }
});
check('a body naming kept accounts changes nothing', r.status === 200 && KEPT.every(present), KEPT.filter(function(id){ return !present(id); }));
const r2 = await call(worker, h, '/api/admin/cleanup-accounts?ids=5,6&id=5', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a query naming kept accounts changes nothing', r2.status === 200 && KEPT.every(present), KEPT.filter(function(id){ return !present(id); }));
check('while the list still went', LIST.every(function(id){ return !present(id); }));
check('and the kept accounts still log in shape-wise (rows are there)', h.sql.prepare('SELECT count(*) AS n FROM users WHERE id IN (5,6)').get().n === 2);

/* ---------- 5. an id that is not on the server is reported, not fatal ---------- */
wipe(); seed();
h.sql.exec('DELETE FROM users WHERE id = 27');
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a missing id does not stop the run', r.status === 200 && r.data.deleted.users === 9, r.data.deleted);
check('and it is named as not found', r.data.skipped.length === 1 && r.data.skipped[0].id === 27 && r.data.skipped[0].reason === 'not found', r.data.skipped);

/* ---------- 6. with no CLEANUP_CODE bound, only the admin key works ---------- */
wipe(); seed();
h.env.CLEANUP_CODE = '';
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': 'anything' }, body: {} });
check('an unbound code is not a way in', r.status === 401, r.data);
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-key': KEY }, body: {} });
check('the admin key still is', r.status === 200 && r.data.deleted.users === 10, r.data.deleted);
h.env.CLEANUP_CODE = CODE;

/* ---------- 7. a delete that fails part way says how far it got ---------- */
wipe(); seed();
h.sql.exec('DROP TABLE bridge_envelopes');
r = await call(worker, h, '/api/admin/cleanup-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
check('a failing delete is a 409, not a silent half-run', r.status === 409 && r.data.code === 'cleanup_failed', [r.status, r.data]);
check('and the counts say what happened', r.data.deleted && r.data.deleted.users === 0, r.data.deleted);
check('the accounts are still there, so the run can be repeated', count('users') === 15, count('users'));

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
