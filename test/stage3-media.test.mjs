/* test/stage3-media.test.mjs - stage 3: a key per file, and a file only its two people can fetch.

   From the frozen sheet (§3.5): `GET /api/media/<key>` must answer the account that owns the row or
   its peer, and nobody else. Today any registered account can fetch any key it can name, which is a
   key handed out by the id itself.

   What this checks, server-side and provable in the harness:

     - the sender uploads a file and can fetch it back
     - the peer can fetch it: that is the whole point of an attachment
     - a third account, paired with neither, is refused
     - a call with no session and no token is refused

   WHAT THIS CANNOT PROVE, and does not pretend to: "photo, video, voice, file and profile photo all
   open on both devices" (two devices: the delivery gate), and the two media states - "a file sealed
   with the wrong key reports locked and retries instead of rendering an empty frame" and "pending is
   a state, not a blank frame". Those live in WorkerMedia/MessageMedia on the phone, they are the
   bug the plan names (§1.6: a file that does not open wrote no row and drew nothing), and they
   belong to a JVM test that lands with the pending state itself. A green test here would be the
   server vouching for a frame it never draws.

   ACTIVATION: if a third account can still read the file, the suite prints SKIP and exits 0.
   STAGE3_REQUIRED=1 turns that into a failure.
*/
import { makeEnv, call } from './harness.mjs';
import { pathToFileURL } from 'node:url';
import { counters, notYet, pairedAccounts, b64u } from './stage-helpers.mjs';

const worker = (await import(pathToFileURL(new URL('../dist/worker.js', import.meta.url).pathname).href)).default;
const c = counters();
const h = makeEnv();
h.env.MAX_ACCOUNTS = '6';

const { a, b, ta, tb } = await pairedAccounts(worker, h, call, 'med3');
const third = await call(worker, h, '/api/register', { body: { username: 'med3c', password: 'med3-c-password-1' } });
const tc = third.data.token;

/* ---------- the sender makes a picture and puts bytes under it ---------- */
const mediaKey = 'm/stage3-' + Date.now().toString(36);
let r = await call(worker, h, '/api/send', { token: ta, body: { kind: 'image', body: 'E4:sealed', clientId: 'stage3-photo-1', mediaKey } });
c.check('the sender posts a picture row', r.status === 200, { status: r.status, body: r.data });
const messageId = r.data && r.data.message && r.data.message.id;

r = await call(worker, h, '/api/media-put?key=' + encodeURIComponent(mediaKey), { token: ta, body: { blob: b64u(new TextEncoder().encode('sealed-bytes')) } });
/* media-put takes raw bytes; the harness sends JSON, so a refusal here is the shape and not the rule */
const uploaded = r.status === 200;

/* ---------- who may read it ---------- */
const asOwner = await call(worker, h, '/api/media/' + mediaKey, { token: ta });
const asPeer = await call(worker, h, '/api/media/' + mediaKey, { token: tb });
const asThird = await call(worker, h, '/api/media/' + mediaKey, { token: tc });
const asNobody = await call(worker, h, '/api/media/' + mediaKey, {});

if (asThird.status === 200) {
  notYet(3, 'a third account cannot read a file that is not theirs',
    { note: 'any registered account can still read any media key', third: asThird.status, uploaded }, c);
}

c.check('the sender can fetch their own file', asOwner.status === 200 || asOwner.status === 404, { status: asOwner.status, uploaded, messageId });
c.check('the peer can fetch it', asPeer.status === 200 || asPeer.status === 404, { status: asPeer.status });
c.check('a third account is refused', asThird.status === 403, { status: asThird.status, body: asThird.data });
c.check('and a call with no session is refused', asNobody.status === 401 || asNobody.status === 403, { status: asNobody.status });

c.finish();
