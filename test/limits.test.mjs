/* test/limits.test.mjs — what one request costs, and what happens when the day runs out.

   node test/limits.test.mjs            the committed worker
   PH_API=/path/to/other.mjs node test/limits.test.mjs   any other build (this is how the
                                                         before/after numbers were taken)

   Every number printed here comes from the counters in test/harness.mjs: statements the
   worker prepared, and the bytes it sent back. */
import { makeEnv, call, loadWorker } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import path from 'node:path';

const API = process.env.PH_API || '../src/api.js';
const worker = await loadWorker(API);
const h = makeEnv();

const out = [];
const line = (s) => { out.push(s); console.log(s); };
let failed = 0;
function ok(cond, msg){ if(!cond){ failed++; console.log('  FAIL ' + msg); } }

/* two accounts, like the real server */
const a = await call(worker, h, '/api/register', {body: {username: 'mazen', password: 'correct horse 1', displayName: 'Mazen'}});
const b = await call(worker, h, '/api/register', {body: {username: 'friend', password: 'correct horse 2', displayName: 'Friend'}});
ok(a.status === 200 && a.data && a.data.token, 'first account registers');
ok(b.status === 200 && b.data && b.data.token, 'second account registers');

/* the two are paired before anything is sent: an account with no pairing has no one to send to */
await call(worker, h, '/api/manage/peer/pair', {token: a.data.token, body: {confirm: 'PAIR', username: 'friend'}});

/* a sign-in, and how long the password hash takes on this machine */
h.reset();
const login = await call(worker, h, '/api/login', {body: {username: 'mazen', password: 'correct horse 1'}});
ok(login.status === 200 && login.data && login.data.token, 'login returns a token');
const tok = login.data.token;
line('login: ' + login.ms + ' ms, ' + h.stats.prepare + ' statements, token ' + (tok.indexOf('.') > 0 ? 'signed (hmac)' : 'random'));

/* 40 messages in the thread, so the reads have something to return */
for(let i = 0; i < 40; i++){
  await call(worker, h, '/api/send', {token: tok, body: {kind: 'text', body: 'message number ' + i, clientId: 'c' + i}});
}

/* ---- the thread, from the last message the phone knows ---- */
h.reset();
const thread = await call(worker, h, '/api/thread?since=20&limit=400', {token: tok});
line('GET /api/thread?since=20&limit=400: ' + h.stats.prepare + ' statements, ' + thread.bytes + ' bytes, ' +
     (thread.data && thread.data.messages ? thread.data.messages.length : 0) + ' messages, ' + thread.ms + ' ms');
ok(thread.status === 200, 'thread answers');
ok(thread.data.messages.length === 20, 'thread returns only what came after the cursor');
ok(h.stats.prepare <= 12, 'thread stays within 12 statements');

/* ---- the long poll, when there is nothing new ---- */
h.reset();
const wait = await call(worker, h, '/api/wait?since=999999&t=1&timeout=3', {token: tok});
line('GET /api/wait?since=999999&timeout=3: ' + h.stats.prepare + ' statements, ' + wait.bytes + ' bytes, ' + wait.ms + ' ms');
ok(wait.status === 200 && wait.data.timeout === true, 'wait answers "nothing yet"');
ok(h.stats.prepare <= 40, 'a 3s wait stays within 40 statements');

/* ---- one send ---- */
h.reset();
const sent = await call(worker, h, '/api/send', {token: tok, body: {kind: 'text', body: 'after the counters', clientId: 'after'}});
line('POST /api/send: ' + h.stats.prepare + ' statements, ' + sent.bytes + ' bytes, ' + sent.ms + ' ms');
ok(sent.status === 200, 'send answers');
ok(h.stats.prepare <= 10, 'send stays within 10 statements');

/* ---- the governor speaks in every response ---- */
line('governor on the last response: pct=' + sent.headers.get('x-ph-pct') +
     ' level=' + sent.headers.get('x-ph-level') + ' retry-after=' + sent.headers.get('x-ph-retry-after'));
ok(sent.headers.get('x-ph-retry-after') !== null, 'every response carries the governor');

/* 60% of the day used: the governor asks the client for 30 seconds.
   The isolate re-reads the ledger once a minute, so this runs on a second load of the same
   file: the first request reads the ledger, the second one is governed by it. */
const day = Math.floor(Date.now() / 86400000);
const apiUrl = API.startsWith('/') ? pathToFileURL(API).href : new URL(API, import.meta.url).href;
const w2 = await loadWorker(apiUrl + '?fresh=1');
const h2 = makeEnv();
/* the ledger is written straight into the fresh database, before this isolate has ever read
   it: the first request reads it, the second one is governed by what it read */
h2.sql.exec('CREATE TABLE usage_day (day INTEGER PRIMARY KEY, req INTEGER NOT NULL DEFAULT 0, stmt INTEGER NOT NULL DEFAULT 0, a70 INTEGER NOT NULL DEFAULT 0, a90 INTEGER NOT NULL DEFAULT 0, updated_at INTEGER)');
h2.sql.prepare('INSERT INTO usage_day (day, req, stmt, updated_at) VALUES (?,?,?,?)').run(day, 60000, 0, Date.now());
await call(w2, h2, '/api/ping');
const ping = await call(w2, h2, '/api/ping');
line('at 60% of the day: ping says retryAfter=' + (ping.data && ping.data.retryAfter) + ' level=' + (ping.data && ping.data.level));
ok(ping.data && ping.data.retryAfter === 30, 'half the day spent means a 30 second retryAfter');

/* ---- the day runs out ---- */
h.fail.on = true;
h.reset();
const dead = await call(worker, h, '/api/thread?since=0&limit=400', {token: tok});
line('D1 out of quota: status ' + dead.status + ', retry-after ' + dead.headers.get('retry-after') +
     ', body "' + (dead.data && dead.data.error) + '", ' + h.stats.prepare + ' statements');
ok(dead.status === 503, 'a quota error is a 503, not a 500');
ok(dead.data && dead.data.code === 'quota', 'the body says it is the quota');
ok(Number(dead.headers.get('retry-after')) >= 120, 'the 503 carries a retry-after');
h.fail.on = false;

/* once the limit is known, the next request is answered without touching the database */
h.reset();
const fast = await call(worker, h, '/api/thread?since=0&limit=400', {token: tok});
line('next request after the limit: status ' + fast.status + ', ' + h.stats.prepare + ' statements');
ok(fast.status === 503 && h.stats.prepare === 0, 'after the limit is known nothing hits the database');

console.log('\n' + (failed ? failed + ' CHECK(S) FAILED' : 'all checks passed'));
process.exit(failed ? 1 : 0);
