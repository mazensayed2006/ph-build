/* test/pair-admin.test.mjs - the server key path of the pairing route.

   One env per process: the worker builds its schema once per module instance, so the second env in
   a single file has no tables. */
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

/* the server key can pair two named accounts, for a test deployment or a support fix */
const k = makeEnv();
k.env.MAX_ACCOUNTS = '4';
k.env.TEST_MODE = '1';
const k1 = await call(worker, k, '/api/register', { body: { username: 'kaa', password: 'kaa-password-1' } });
const k2 = await call(worker, k, '/api/register', { body: { username: 'kbb', password: 'kbb-password-1' } });
console.log('   reg kaa:', k1.status, JSON.stringify(k1.data).slice(0,120));
console.log('   reg kbb:', k2.status, JSON.stringify(k2.data).slice(0,120));
delete k.env.TEST_MODE;
let kr0 = await call(worker, k, '/api/manage/peer/pair', { headers: { 'x-key': k.env.ADMIN_KEY }, body: { confirm: 'PAIR', owner: 'kaa', username: 'kbb' } });
check('the key path is refused on a deployment without TEST_MODE', kr0.status === 401, kr0.data);
k.env.TEST_MODE = '1';
let kr = await call(worker, k, '/api/manage/peer/pair', { body: { confirm: 'PAIR', owner: 'kaa', username: 'kbb' } });
check('without the key two named accounts are not paired', kr.status === 401, kr.data);
kr = await call(worker, k, '/api/manage/peer/pair', { headers: { 'x-key': 'wrong' }, body: { confirm: 'PAIR', owner: 'kaa', username: 'kbb' } });
check('a wrong key is 401', kr.status === 401, kr.data);
kr = await call(worker, k, '/api/manage/peer/pair', { headers: { 'x-key': k.env.ADMIN_KEY }, body: { confirm: 'PAIR', owner: 'kaa', username: 'kbb' } });
check('the server key pairs the two named accounts', kr.status === 200 && kr.data.owner.username === 'kaa' && kr.data.peer.username === 'kbb', kr.data);
const kme1 = await call(worker, k, '/api/me', { token: k1.data.token });
const kme2 = await call(worker, k, '/api/me', { token: k2.data.token });
check('and both sides point at each other', kme1.data.peer && kme1.data.peer.username === 'kbb' && kme2.data.peer && kme2.data.peer.username === 'kaa', [kme1.data.peer, kme2.data.peer]);

console.log('\n' + pass + ' passed, ' + fail + ' failed');
process.exit(fail ? 1 : 0);
