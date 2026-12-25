/* test/flags.test.mjs — the feature-flag endpoint, and the one rule it must never break.

   node test/flags.test.mjs

   A flag exists to stop a broken screen, so the only failure this endpoint can afford is "nothing is
   off". Every case below that is not a deliberate `false` asserts exactly that: no KV value, a value
   that is not JSON, a value that is a string where a boolean belongs, a write with no key. All of
   them read as every area on.

   The last check is the cost: the app asks this before anybody has signed in, so it must not touch
   the database at all. */
import { makeEnv, call, loadWorker } from './harness.mjs';

const worker = await loadWorker(process.env.PH_API || '../src/api.js');
const h = makeEnv();

let failed = 0;
function ok(cond, msg){ if(!cond){ failed++; console.log('  FAIL ' + msg); } }

/* ---- nothing stored: every area on ---- */
h.reset();
const ping = await call(worker, h, '/api/ping');
const pingCost = h.stats.prepare;

h.reset();
const empty = await call(worker, h, '/api/flags');
ok(empty.status === 200, 'the endpoint answers with no session and no stored flags');
ok(empty.data && empty.data.flags && Object.keys(empty.data.flags).length === 0, 'nothing stored reads as nothing off');
ok(h.stats.prepare <= pingCost, 'reading the flags costs no more than /api/ping (' + h.stats.prepare + ' vs ' + pingCost + ')');

/* ---- HEAD, for a curl -I check ---- */
const head = await call(worker, h, '/api/flags', {method: 'HEAD'});
ok(head.status === 200 && head.text === '', 'HEAD answers 200 with no body');

/* ---- writing needs the admin key ---- */
const refused = await call(worker, h, '/api/admin/flags', {body: {media_editor: false}});
ok(refused.status === 403, 'a write with no x-key is refused');

/* ---- one area off ---- */
const off = await call(worker, h, '/api/admin/flags', {
  headers: {'x-key': 'test-admin-key'},
  body: {media_editor: false}
});
ok(off.status === 200 && off.data.changed === 1, 'the admin write stores one boolean');
ok(off.data.flags.media_editor === false, 'and answers with what the app will read');

const afterOff = await call(worker, h, '/api/flags');
ok(afterOff.data.flags.media_editor === false, 'the app now reads media_editor as off');
ok(Object.keys(afterOff.data.flags).length === 1, 'and nothing else moved');

/* ---- a value that is not a boolean is dropped, not obeyed ---- */
const stringy = await call(worker, h, '/api/admin/flags', {
  headers: {'x-key': 'test-admin-key'},
  body: {flags: {stories: 'false', groups: 0, calls: null}}
});
ok(stringy.status === 200 && stringy.data.changed === 0, 'a string, a number and a null are all refused');
const afterStringy = await call(worker, h, '/api/flags');
ok(afterStringy.data.flags.stories === undefined, 'and none of them turned an area off');

/* ---- a name nobody knows is ignored on both sides ---- */
const unknown = await call(worker, h, '/api/admin/flags', {
  headers: {'x-key': 'test-admin-key'},
  body: {not_a_flag: false}
});
ok(unknown.status === 200 && unknown.data.changed === 0, 'an unknown name changes nothing');

/* ---- turning it back on ---- */
await call(worker, h, '/api/admin/flags', {
  headers: {'x-key': 'test-admin-key'},
  body: {media_editor: true}
});
const backOn = await call(worker, h, '/api/flags');
ok(backOn.data.flags.media_editor === true, 'sending true turns the area back on');

/* ---- a KV value somebody edited into nonsense ---- */
await h.env.MEDIA.put('flags', 'this is not json');
const broken = await call(worker, h, '/api/flags');
ok(broken.status === 200, 'a broken stored value still answers');
ok(broken.data && broken.data.flags && Object.keys(broken.data.flags).length === 0, 'and reads as nothing off');

/* ---- the write route refuses a body that is not JSON ---- */
const badBody = await call(worker, h, '/api/admin/flags', {
  headers: {'x-key': 'test-admin-key', 'content-type': 'application/json'},
  method: 'POST'
});
ok(badBody.status === 400 || badBody.status === 403, 'an empty body is refused rather than stored');

if(failed){ console.log('FAILED ' + failed); process.exit(1); }
console.log('all flag checks passed');
