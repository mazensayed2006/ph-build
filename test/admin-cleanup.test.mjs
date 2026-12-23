/* test/admin-cleanup.test.mjs - the test-account cleanup route (docs/bridge-identity-contract.md §10).

   This route deletes rows, so the only thing worth testing is how narrow it is:

     - it needs the cleanup code or the owner's session; nobody else reaches it
     - it deletes exactly the three names and the numbers written in the source, nothing else
     - a body, a query or a header cannot name an account: the list is code
     - if a listed account is the owner, or is paired, or a listed bridge account is in use by an
       account outside the list, the whole run stops with 409 and nothing at all is deleted
     - a listed account's own rows go with it (sessions, link, device, prekeys, envelopes, tokens,
       key backup), and the accounts around them are untouched and still usable
     - running it again on a clean table is a 200 with zeros

   One environment for the whole file: the worker builds its schema once per process, so each
   scenario starts from an emptied database instead of a new one. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import fs from 'node:fs';
import path from 'node:path';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const ROOT = path.dirname(new URL(import.meta.url).pathname) + '/..';

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 600)); } };

const NAMES = ['test_pk_19528f', 'nophone_1797987681', 'nophone_b_1291e8'];
const EXACT = ['+20100000001', '+20100000002', '+20100000003', '+20100000004', '+20100000005', '+20100000006',
               '+20100000007', '+20100000008', '+20100000009', '+20100000010', '+20100000011', '+20100000012'];
const PLACEHOLDERS = ['app:28:aa11', 'app:29:bb22'];
const CODE = 'the-cleanup-code';

const h = makeEnv();
h.env.MAX_ACCOUNTS = '20';
h.env.CLEANUP_CODE = CODE;

await call(worker, h, '/api/me');   /* the app tables are made on the first request */
/* the bridge's own tables: in production they live in Turso and the bridge worker writes them.
   Here they are rows in the same database, the one-database case (tests, standby). */
fs.readFileSync(path.join(ROOT, 'schema-bridge.sql'), 'utf8')
  .split('\n').map(function(l){ return l.replace(/--.*$/, ''); }).join('\n').split(';')
  .map(function(t){ return t.trim(); }).filter(Boolean)
  .forEach(function(t){ h.sql.exec(t); });

const TABLES = ['sessions', 'users', 'bridge_links', 'bridge_prekeys', 'bridge_devices', 'bridge_envelopes',
                'bridge_push_tokens', 'bridge_key_backups', 'bridge_accounts', 'peer_invites'];
function wipe(){
  TABLES.forEach(function(t){ h.sql.exec('DELETE FROM ' + t); });
  h.env.MEDIA.delete('cfg/owner');
}
const count = (t) => Number(h.sql.prepare('SELECT count(*) AS n FROM ' + t).get().n);

/* three app accounts with the listed names (each with a session), one bridge account per listed
   number plus the two placeholder prefixes, each with a device, a prekey, an envelope, a push
   token and a key backup - and two accounts that must survive: a real number and a placeholder
   outside the listed prefixes */
function seed(){
  const now = Date.now();
  const app = [];
  NAMES.forEach(function(n){
    const info = h.sql.prepare('INSERT INTO users (username, display_name, salt, hash, created_at) VALUES (?, ?, ?, ?, ?)').run(n, n, 'salt', 'hash', now);
    const id = Number(info.lastInsertRowid);
    h.sql.prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)').run('tok-' + n, id, now, now + 86400000);
    app.push({id: id, name: n});
  });
  const acc = [];
  EXACT.concat(PLACEHOLDERS).concat(['app:2a:real1', '+20155555555']).forEach(function(num, i){
    const info = h.sql.prepare('INSERT INTO bridge_accounts (e164, aci, pni, password, registration_id, pni_registration_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)')
      .run(num, 'aci-' + num, 'pni-' + num, 'pw', 1, 1, now);
    const id = Number(info.lastInsertRowid);
    h.sql.prepare('INSERT INTO bridge_devices (account_id, device_id, aci_identity_key, pni_identity_key, created_at) VALUES (?, 1, ?, ?, ?)').run(id, 'k', 'k', now);
    const dev = Number(h.sql.prepare('SELECT id FROM bridge_devices WHERE account_id = ?').get(id).id);
    h.sql.prepare('INSERT INTO bridge_prekeys (device_row_id, identity, kind, key_id, public_key, created_at) VALUES (?, ?, ?, ?, ?, ?)').run(dev, 'aci', 'spk', 1, 'pk', now);
    h.sql.prepare("INSERT INTO bridge_envelopes (destination_account, source_aci, type, content, client_timestamp, server_timestamp, server_guid, created_at) VALUES (?, 'src', 1, X'00', ?, ?, ?, ?)").run(id, now, now, 'g-' + id, now);
    h.sql.prepare('INSERT INTO bridge_push_tokens (account_id, token, updated_at) VALUES (?, ?, ?)').run(id, 't-' + id, now);
    h.sql.prepare("INSERT INTO bridge_key_backups (account_id, kdf_salt, kdf_iterations, wrapped_identity, created_at, updated_at) VALUES (?, 's', 1, X'00', ?, ?)").run(id, now, now);
    acc.push({id: id, e164: num});
  });
  return {app: app, acc: acc};
}
const accOf = (seeded, num) => seeded.acc.filter(function(a){ return a.e164 === num; })[0];

/* ---------- 1. who reaches the route ---------- */
wipe();
{
  /* alice registers first, so she is the owner and the listed names below are not */
  const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  const bob = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1' } });
  const seeded = seed();
  const tOwner = alice.data.token, tGuest = bob.data.token;

  let r = await call(worker, h, '/api/admin/cleanup-test-accounts', { body: {} });
  check('no code and no session is a 401', r.status === 401 && r.data.code === 'unauthorized', r.data);

  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { token: tGuest, body: {} });
  check('a non-owner session is a 403', r.status === 403 && r.data.code === 'owner_only', r.data);

  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': 'wrong' }, body: {} });
  check('a wrong code with no session is a 401', r.status === 401, r.data);

  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { token: tGuest, headers: { 'x-cleanup-code': 'wrong' }, body: {} });
  check('a wrong code does not lift a non-owner session to owner', r.status === 403, r.data);

  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { token: tOwner });
  check('GET is not a delete', r.status !== 200 || count('users') > 0, r.status);
  check('and none of the refusals deleted anything', count('users') === 5 && count('bridge_accounts') === 16, [count('users'), count('bridge_accounts')]);

  /* the code is enough on its own */
  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('the cleanup code alone opens the route', r.status === 200 && r.data.ok === true, r.data);
  check('the three names are gone', count('users') === 2, count('users'));
  /* the row no longer holds the name (users.username is its HMAC), so "still there" is asked the
     way a person asks it: the account still signs in */
  check('alice and bob are still there',
    (await call(worker, h, '/api/login', { body: { username: 'alice', password: 'alice-password-1' } })).status === 200 &&
    (await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1' } })).status === 200);
  check('their sessions survive', h.sql.prepare('SELECT count(*) AS n FROM sessions WHERE token IN (?, ?)').get(tOwner, tGuest).n === 2);
  check('none of the listed names is left', NAMES.every(function(n){ return h.sql.prepare('SELECT count(*) AS n FROM users WHERE username = ?').get(n).n === 0; }));
  check('the listed sessions went with them', h.sql.prepare("SELECT count(*) AS n FROM sessions WHERE token LIKE 'tok-%'").get().n === 0);
  check('the listed numbers are gone', count('bridge_accounts') === 2, count('bridge_accounts'));
  check('the placeholder prefixes are gone too', h.sql.prepare("SELECT count(*) AS n FROM bridge_accounts WHERE e164 LIKE 'app:28:%' OR e164 LIKE 'app:29:%'").get().n === 0);
  check('a placeholder outside those prefixes stays', h.sql.prepare("SELECT count(*) AS n FROM bridge_accounts WHERE e164 = 'app:2a:real1'").get().n === 1);
  check('a real number outside the list stays', h.sql.prepare("SELECT count(*) AS n FROM bridge_accounts WHERE e164 = '+20155555555'").get().n === 1);
  check('no device is left behind', count('bridge_devices') === 2, count('bridge_devices'));
  check('no prekey is left behind', count('bridge_prekeys') === 2, count('bridge_prekeys'));
  check('no envelope is left behind', count('bridge_envelopes') === 2, count('bridge_envelopes'));
  check('no push token is left behind', count('bridge_push_tokens') === 2, count('bridge_push_tokens'));
  check('no key backup is left behind', count('bridge_key_backups') === 2, count('bridge_key_backups'));
  check('the answer counts what it deleted', r.data.deleted.users === 3 && r.data.deleted.sessions === 3 && r.data.deleted.bridge_accounts === 14 && r.data.deleted.bridge_devices === 14 && r.data.deleted.bridge_envelopes === 14 && r.data.deleted.bridge_prekeys === 14, r.data.deleted);
  check('and names every account it deleted', Array.isArray(r.data.accounts) && r.data.accounts.length === 17, r.data.accounts && r.data.accounts.length);
  check('the names it lists are the whitelist, nothing else', r.data.accounts.filter(function(a){ return a.kind === 'app'; }).every(function(a){ return NAMES.indexOf(a.username) >= 0; }), r.data.accounts);
  check('and the bridge rows it lists are the listed numbers', r.data.accounts.filter(function(a){ return a.kind === 'bridge'; }).every(function(a){ return EXACT.indexOf(a.e164) >= 0 || /^app:(28|29):/.test(a.e164); }), r.data.accounts);
  check('nothing was skipped', Array.isArray(r.data.skipped) && r.data.skipped.length === 0, r.data.skipped);

  const me = await call(worker, h, '/api/me', { token: tOwner });
  check('the owner account still works', me.status === 200 && me.data.paired === false, me.data && me.status);
  const login = await call(worker, h, '/api/login', { body: { username: 'bob', password: 'bob-password-1' } });
  check('and the other real account can still log in', login.status === 200 && !!login.data.token, login.data);

  r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('a second run finds nothing and says so', r.status === 200 && r.data.deleted.users === 0 && r.data.deleted.bridge_accounts === 0 && r.data.accounts.length === 0, r.data);
}

/* ---------- 2. the list is code: nothing in the request can name an account ---------- */
wipe();
{
  const reg = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  seed();
  h.sql.prepare('INSERT INTO users (username, display_name, salt, hash, created_at) VALUES (?, ?, ?, ?, ?)').run('test_pk_19528f2', 'x', 's', 'h', Date.now());
  /* the row no longer holds the name: users.username is the HMAC of it, so the id comes from the
     answer to the sign-up rather than from a SELECT by name */
  const aliceId = reg.data.user.id;

  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', {
    headers: { 'x-cleanup-code': CODE },
    body: { username: 'alice', names: ['alice', 'test_pk_19528f2'], users: [aliceId], e164: '+20155555555' }
  });
  check('a body naming another account changes nothing', r.status === 200 && h.sql.prepare('SELECT count(*) AS n FROM users WHERE id = ?').get(aliceId).n === 1, r.data);
  const r2 = await call(worker, h, '/api/admin/cleanup-test-accounts?username=alice&name=test_pk_19528f2', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('a query naming another account changes nothing', r2.status === 200 && h.sql.prepare('SELECT count(*) AS n FROM users WHERE id = ?').get(aliceId).n === 1, r2.data);
  check('a name that only starts the same is kept', h.sql.prepare("SELECT count(*) AS n FROM users WHERE username = 'test_pk_19528f2'").get().n === 1);
  check('a real number named in the request is kept', h.sql.prepare("SELECT count(*) AS n FROM bridge_accounts WHERE e164 = '+20155555555'").get().n === 1);
  check('and the account named in the request still logs in', (await call(worker, h, '/api/login', { body: { username: 'alice', password: 'alice-password-1' } })).status === 200);
  check('while the listed ones still went', h.sql.prepare("SELECT count(*) AS n FROM users WHERE username = 'test_pk_19528f'").get().n === 0);
}

/* ---------- 3. the owner's own session opens it, with no code bound ---------- */
wipe();
{
  const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  seed();
  h.env.CLEANUP_CODE = '';
  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', { token: alice.data.token, body: {} });
  check('with no CLEANUP_CODE bound, the owner session still opens it', r.status === 200 && r.data.deleted.users === 3, r.data);
  const again = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': '' }, body: {} });
  check('and an empty code header is not a way in', again.status === 401, again.data);
  h.env.CLEANUP_CODE = CODE;
}

/* ---------- 4. a listed account that is the owner stops the run ---------- */
wipe();
{
  seed();
  await h.env.MEDIA.put('cfg/owner', 'test_pk_19528f');
  const before = [count('users'), count('bridge_accounts'), count('bridge_devices')];
  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('the owner on the list is a 409', r.status === 409 && r.data.code === 'cleanup_blocked', r.data);
  check('and the blocked list says why', Array.isArray(r.data.blocked) && r.data.blocked.some(function(b){ return b.kind === 'app' && b.username === 'test_pk_19528f' && b.reason === 'owner'; }), r.data.blocked);
  check('nothing at all was deleted', count('users') === before[0] && count('bridge_accounts') === before[1] && count('bridge_devices') === before[2], [before, count('users'), count('bridge_accounts'), count('bridge_devices')]);
  await h.env.MEDIA.delete('cfg/owner');
}

/* ---------- 5. a listed account that is paired stops the run ---------- */
wipe();
{
  const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  seed();
  h.sql.prepare("UPDATE users SET peer_id = ? WHERE username = 'nophone_1797987681'").run(alice.data.user.id);
  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('a paired account on the list is a 409', r.status === 409 && r.data.code === 'cleanup_blocked', r.data);
  check('the blocked list names it as paired', r.data.blocked && r.data.blocked.some(function(b){ return b.reason === 'paired' && b.username === 'nophone_1797987681'; }), r.data.blocked);
  check('and the other listed names were not deleted either', NAMES.every(function(n){ return h.sql.prepare('SELECT count(*) AS n FROM users WHERE username = ?').get(n).n === 1; }), count('users'));
  check('nor any listed number', count('bridge_accounts') === 16, count('bridge_accounts'));
}

/* ---------- 6. a listed bridge account in use outside the list stops the run ---------- */
wipe();
{
  const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  const seeded = seed();
  const listed = accOf(seeded, '+20100000001');
  h.sql.prepare('INSERT INTO bridge_links (user_id, account_id, created_at) VALUES (?, ?, ?)').run(alice.data.user.id, listed.id, Date.now());
  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('a listed number a real account is using is a 409', r.status === 409 && r.data.code === 'cleanup_blocked', r.data);
  check('the blocked list names the number', r.data.blocked && r.data.blocked.some(function(b){ return b.kind === 'bridge' && b.e164 === '+20100000001'; }), r.data.blocked);
  check('and the account it belongs to is untouched', h.sql.prepare('SELECT count(*) AS n FROM bridge_accounts WHERE id = ?').get(listed.id).n === 1);
  check('nor was the app account it links to', h.sql.prepare('SELECT count(*) AS n FROM users WHERE id = ?').get(alice.data.user.id).n === 1);
  check('nothing else was deleted in that run', count('users') === 4 && count('bridge_accounts') === 16, [count('users'), count('bridge_accounts')]);
  check('and the link row is still there', count('bridge_links') === 1, count('bridge_links'));
}

/* ---------- 7. a link that stays inside the list is not a block ---------- */
wipe();
{
  const alice = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1' } });
  const seeded = seed();
  const listed = accOf(seeded, '+20100000002');
  const app = seeded.app[0];
  h.sql.prepare('INSERT INTO bridge_links (user_id, account_id, created_at) VALUES (?, ?, ?)').run(app.id, listed.id, Date.now());
  h.sql.prepare('UPDATE bridge_accounts SET user_id = ? WHERE id = ?').run(app.id, listed.id);
  const r = await call(worker, h, '/api/admin/cleanup-test-accounts', { headers: { 'x-cleanup-code': CODE }, body: {} });
  check('a link inside the list is not a block', r.status === 200 && r.data.deleted.users === 3 && r.data.deleted.bridge_accounts === 14, r.data);
  check('and the link rows went with them', count('bridge_links') === 0, count('bridge_links'));
  check('the unlisted account is still there', h.sql.prepare('SELECT count(*) AS n FROM users WHERE id = ?').get(alice.data.user.id).n === 1);
}

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
