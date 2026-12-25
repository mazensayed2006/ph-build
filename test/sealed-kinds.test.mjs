/* test/sealed-kinds.test.mjs — a poll, a contact card and a location travel sealed.

   The server may carry them and may not read them. For a poll it keeps the box, the picks, and the
   fact that the message changed; what it must never do is parse the box, guess how many options the
   poll has, or decide for itself whether one voter may pick one option or several. For a contact
   card it keeps neither the name nor the number. For a location it keeps no coordinate. */
import { makeEnv, call, loadWorker } from './harness.mjs';

const worker = await loadWorker();

let pass = 0, fail = 0;
const check = (n, ok, d) => { if (ok) { pass++; console.log('ok   ', n); } else { fail++; console.log('FAIL ', n, JSON.stringify(d === undefined ? '' : d).slice(0, 400)); } };

const h = makeEnv();
h.env.MAX_ACCOUNTS = '4';
const a = await call(worker, h, '/api/register', { body: { username: 'alice', password: 'alice-password-1', deviceId: 'phone-a' } });
const b = await call(worker, h, '/api/register', { body: { username: 'bob', password: 'bob-password-1', deviceId: 'phone-b' } });
const tA = a.data.token, tB = b.data.token;
await call(worker, h, '/api/manage/peer/pair', { token: tA, body: { confirm: 'PAIR', username: 'bob' } });

/* an envelope as the phone makes one: opaque, base64-ish, and not JSON in any way */
const POLL = 'PH1.' + 'q8ZtR2mK9wXb'.repeat(12);
const CARD = 'PH1.' + 'Lm4Vc7Hn2PqR'.repeat(6);

let r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'poll', body: POLL } });
check('a sealed poll is stored exactly as it arrived', r.status === 200 && r.data.message && r.data.message.body === POLL, r.data);
const pollId = r.data.message && r.data.message.id;

r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'contact', body: CARD } });
check('a sealed contact card is stored exactly as it arrived', r.status === 200 && r.data.message && r.data.message.body === CARD, r.data);

const PLACE = 'PH1.' + 'Zx9Kd3Tq7LmB'.repeat(5);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'location', body: PLACE } });
check('a sealed location is stored exactly as it arrived', r.status === 200 && r.data.message && r.data.message.body === PLACE, r.data);

r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'location', body: '' } });
check('an empty location is refused', r.status === 400, r.data);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'location', body: 'x'.repeat(4001) } });
check('a location over the cap is refused, not cut', r.status === 400, r.data);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'location', body: '{"lat":"not a number","lng":null}' } });
check('the server no longer reads a location either: plain JSON is just a box', r.status === 200
  && r.data.message.body === '{"lat":"not a number","lng":null}', r.data);

r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'poll', body: '' } });
check('an empty poll is refused', r.status === 400, r.data);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'poll', body: 'x'.repeat(4001) } });
check('an envelope over the cap is refused, not cut', r.status === 400, r.data);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'contact', body: 'x'.repeat(4001) } });
check('and so is a contact card over it', r.status === 400, r.data);
r = await call(worker, h, '/api/send', { token: tA, body: { kind: 'poll', body: JSON.stringify({ q: 'tea?', o: ['yes', 'no'] }) } });
check('the server no longer reads a poll body at all: plain JSON is just an opaque box', r.status === 200, r.data);

/* what the other phone sees before voting */
const t0 = (await call(worker, h, '/api/thread?since=0&t=0', { token: tB })).data.t;
let thread = await call(worker, h, '/api/thread?since=0&t=0', { token: tB });
let poll = (thread.data.messages || []).find(m => m.id === pollId);
check('the poll arrives with an empty tally as a map', poll && poll.votes && Object.keys(poll.votes).length === 0 && Array.isArray(poll.myVotes), poll && poll.votes);

r = await call(worker, h, '/api/vote', { token: tB, body: { id: pollId, opt: 2 } });
check('a vote is taken on a sealed poll', r.status === 200 && r.data.votes && r.data.votes['2'] === 1, r.data);
check('and the voter is told which option is his', JSON.stringify(r.data.myVotes) === '[2]', r.data);

r = await call(worker, h, '/api/vote', { token: tB, body: { id: pollId, opt: 0 } });
check('voting again replaces the pick instead of adding one', r.status === 200 && r.data.votes['0'] === 1 && !r.data.votes['2'], r.data);

r = await call(worker, h, '/api/vote', { token: tB, body: { id: pollId, opts: [1, 1, 3, 999, -2, 'x'] } });
check('out-of-range and duplicated picks are dropped, and the rest are kept', r.status === 200
  && JSON.stringify(r.data.myVotes) === '[1,3]', r.data);

/* the half that used to be missing: a vote on one phone reaches the other */
thread = await call(worker, h, '/api/thread?since=0&t=' + t0, { token: tA });
const upd = (thread.data.updates || []).find(m => m.id === pollId);
check('the sender gets the vote as an update, not as a stale bubble', !!upd, thread.data.updates);
check('the update carries the new tally', upd && upd.votes && upd.votes['1'] === 1 && upd.votes['3'] === 1, upd && upd.votes);

const again = await call(worker, h, '/api/thread?since=0&t=0', { token: tA });
const shown = (again.data.messages || []).find(m => m.id === pollId);
check('a fresh read of the thread carries the same tally', shown && shown.votes['1'] === 1 && shown.votes['3'] === 1, shown && shown.votes);
check('the sender has cast nothing', shown && Array.isArray(shown.myVotes) && shown.myVotes.length === 0, shown && shown.myVotes);

/* a vote that names no poll */
r = await call(worker, h, '/api/vote', { token: tB, body: { id: 999999, opt: 0 } });
check('a vote on a message that is not there is a 404', r.status === 404, r.data);
const text = await call(worker, h, '/api/send', { token: tA, body: { kind: 'text', body: 'not a poll' } });
r = await call(worker, h, '/api/vote', { token: tB, body: { id: text.data.message.id, opt: 0 } });
check('a vote on a text message is a 404 too', r.status === 404, r.data);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
