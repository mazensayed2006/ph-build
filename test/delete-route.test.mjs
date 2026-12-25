/* test/delete-route.test.mjs - the sender takes a message back, and the other side stops seeing it. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';
const a = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'phone-a' } });
const b = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b' } });
const tA = a.data.token, tB = b.data.token;
await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });

const sent = await call(worker, h, '/api/send', { token: tA, body: { kind: 'text', body: 'delete me' } });
check('a message is sent', sent.status === 200 && !!sent.data.message && sent.data.message.id > 0, sent.data);
const id = (sent.data.message && sent.data.message.id) || sent.data.id;

let r = await call(worker, h, '/api/delete', { body: { id } });
check('no session, no delete', r.status === 401, r.data);
r = await call(worker, h, '/api/delete', { token: tB, body: { id } });
check('the recipient cannot delete what he did not send', r.status === 403, r.data);
r = await call(worker, h, '/api/delete', { token: tA, body: { id } });
check('the sender deletes his own message', r.status === 200 && r.data.deleted === 1, r.data);
r = await call(worker, h, '/api/delete', { token: tA, body: { id } });
check('deleting twice is not an error', r.status === 200 && r.data.deleted === 0, r.data);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
