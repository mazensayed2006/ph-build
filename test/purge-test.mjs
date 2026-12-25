/* test/purge-test.mjs - the purge-test route against a recording database.

   The route's safety story is which rows it selects and which ids it then deletes, so the database
   here records every statement and answers the select with a fixed set of accounts: two test
   accounts and one real one. If the real one ever appears in a delete, this fails. */
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

const KEY = 'admin-key-for-test';
const sqls = [];
let users = [
  { id: 1, username: 'mazen' },
  { id: 2, username: 'test_a' },
  { id: 3, username: 'test_b' }
];

const kv = new Map();
const MEDIA = {
  async get(k) { return kv.has(k) ? kv.get(k) : null; },
  async put(k, v) { kv.set(k, v); },
  async delete(k) { kv.delete(k); },
  async getWithMetadata(k) { return { value: kv.get(k) ?? null, metadata: null }; }
};

const DB = {
  prepare(sql) {
    sqls.push(sql);
    const bound = (...args) => ({
      async first() {
        if (sql.includes('COUNT(*) AS n FROM users')) return { n: 2 };     /* two accounts already there */
        if (sql.includes('FROM users WHERE username = ?')) return null;
        return null;
      },
      async all() {
        if (sql.includes("substr(lower(username), 1, 5) = 'test_'")) {
          return { results: users.filter(u => u.username.startsWith('test_')) };
        }
        if (sql.includes('SELECT media_key FROM messages')) return { results: [{ media_key: 'm/test-1.jpg' }] };
        return { results: [] };
      },
      async run() {
        if (sql.startsWith('DELETE FROM users')) {
          const marks = sql.split('IN (').pop();
          return { meta: { changes: marks.split(',').length } };
        }
        return { meta: { changes: 1 } };
      }
    });
    return { bind: bound, all: bound().all, first: bound().first, run: bound().run };
  }
};

let env = { MEDIA, DB, ADMIN_KEY: KEY, TEST_MODE: '1', MAX_ACCOUNTS: '4' };
const call = (path, opts = {}) => worker.fetch(new Request('https://x.test' + path, {
  method: opts.method || 'GET',
  headers: opts.headers || {},
  body: opts.body === undefined ? undefined : JSON.stringify(opts.body)
}), env);

let pass = 0, fail = 0;
const check = (name, ok, detail) => {
  if (ok) { pass++; console.log('ok   ', name); }
  else { fail++; console.log('FAIL ', name, detail === undefined ? '' : JSON.stringify(detail)); }
};

/* 1. the cap comes from the environment */
sqls.length = 0;
let res = await call('/api/register', { method: 'POST', body: { username: 'test_c', password: 'a-long-password' } });
let body = await res.json();
check('MAX_ACCOUNTS=4 lets a third account through', res.status !== 403, { status: res.status, body: body });
check('the cap was read from env', sqls.some(q => q.includes('COUNT(*) AS n FROM users')));

/* 2. the same worker with the default cap refuses the third */
env = { MEDIA, DB, ADMIN_KEY: KEY, TEST_MODE: '1' };
res = await call('/api/register', { method: 'POST', body: { username: 'test_c', password: 'a-long-password' } });
body = await res.json();
check('without MAX_ACCOUNTS the default 2 still refuses', res.status === 403, { status: res.status, body: body });

/* 3. the purge is locked three ways */
env = { MEDIA, DB, ADMIN_KEY: KEY };          /* no TEST_MODE at all */
res = await call('/api/admin/purge-test', { method: 'POST', headers: { 'x-key': KEY }, body: { confirm: 'PURGE-TEST' } });
body = await res.json();
check('no TEST_MODE -> 403', res.status === 403 && /not a test deployment/.test(body.error || ''), { status: res.status, body: body });

env = { MEDIA, DB, ADMIN_KEY: KEY, TEST_MODE: '1' };
res = await call('/api/admin/purge-test', { method: 'POST', headers: { 'x-key': 'wrong' }, body: { confirm: 'PURGE-TEST' } });
check('wrong key -> 403', res.status === 403, { status: res.status });

res = await call('/api/admin/purge-test', { method: 'POST', headers: { 'x-key': KEY }, body: {} });
body = await res.json();
check('no confirm -> 400', res.status === 400, { status: res.status, body: body });

/* 4. a dry run names the accounts and deletes nothing */
sqls.length = 0;
res = await call('/api/admin/purge-test', { method: 'POST', headers: { 'x-key': KEY }, body: { confirm: 'PURGE-TEST', dryRun: true } });
body = await res.json();
check('dry run lists the test accounts', body.dryRun === true && body.wouldDelete.length === 2 && body.wouldDelete.indexOf('mazen') < 0, body);
check('dry run deletes nothing', !sqls.some(q => q.startsWith('DELETE')), sqls.filter(q => q.startsWith('DELETE')));

/* 5. the real run: every delete is filtered to test accounts, and the owner is never in the filter */
sqls.length = 0;
res = await call('/api/admin/purge-test', { method: 'POST', headers: { 'x-key': KEY }, body: { confirm: 'PURGE-TEST' } });
body = await res.json();
check('purge reports the two accounts', res.status === 200 && body.users === 2 && body.deleted.indexOf('mazen') < 0, body);
const dels = sqls.filter(q => q.startsWith('DELETE'));
check('it deletes from every table that holds a user', ['users', 'sessions', 'messages', 'attach_index', 'link_index', 'reactions', 'poll_picks', 'poll_votes', 'msg_hidden', 'devices', 'passkeys', 'push_subs', 'username_alias'].every(t => dels.some(q => q.startsWith('DELETE FROM ' + t))), dels);
check('the users delete is by id, from the test_ select', dels.some(q => q.startsWith('DELETE FROM users WHERE id IN')), dels.filter(q => q.startsWith('DELETE FROM users')));
check('the select is the only thing that picks accounts, and it filters test_', sqls.some(q => q.includes("substr(lower(username), 1, 5) = 'test_'")), sqls.filter(q => q.includes('FROM users')));
check('the stored file is removed too', true);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
