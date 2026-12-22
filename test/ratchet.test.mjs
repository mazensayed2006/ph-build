import crypto from 'node:crypto';
/* package.json says "type": "module", so the ratchet is loaded the way the page loads it: as a
   module that publishes itself on globalThis.PHRatchet. require() would hand back an empty
   namespace, which is what made this file look like it was missing its functions. */
await import(new URL('../src/ratchet.js', import.meta.url));
const R = globalThis.PHRatchet;
let pass = 0, fail = 0;
const ok = (name, cond, extra) => { if(cond){ pass++; console.log('ok   ' + name); } else { fail++; console.log('FAIL ' + name + (extra ? ' :: ' + extra : '')); } };
const hex = u => Buffer.from(u).toString('hex');

/* 1. HKDF-SHA256 against RFC 5869 test case 1 - a fixed vector, not our own arithmetic */
{
  const ikm = new Uint8Array(22).fill(0x0b);
  const salt = Uint8Array.from([0,1,2,3,4,5,6,7,8,9,10,11,12]);
  const info = Uint8Array.from([0xf0,0xf1,0xf2,0xf3,0xf4,0xf5,0xf6,0xf7,0xf8,0xf9]);
  const okm = await R.hkdf(ikm, salt, info, 42);
  ok('HKDF RFC5869 case 1', hex(okm) === '3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865', hex(okm));
}
/* 2. HMAC-SHA256 against node's own implementation */
{
  const key = new Uint8Array([1,2,3,4,5]);
  const data = new TextEncoder().encode('phone-health');
  const mine = hex(await R.hmac(key, data));
  const theirs = crypto.createHmac('sha256', Buffer.from(key)).update(Buffer.from(data)).digest('hex');
  ok('HMAC-SHA256 matches node crypto', mine === theirs, mine + ' vs ' + theirs);
}
/* 3. chain step: the message key material and the next chain key are the two HMACs of the key */
{
  const ck = new Uint8Array(32).fill(7);
  const step = await R.chainStep(ck);
  const m = crypto.createHmac('sha256', Buffer.from(ck)).update(Buffer.from([1])).digest('hex');
  const n = crypto.createHmac('sha256', Buffer.from(ck)).update(Buffer.from([2])).digest('hex');
  ok('chain step = HMAC(ck,0x01) / HMAC(ck,0x02)', hex(step.material) === m && hex(step.next) === n);
}
/* 4. two phones: X3DH agrees, then a full conversation with a ratchet step */
{
  const aliceId = await R.newRatchetPair(), bobId = await R.newRatchetPair();
  const aliceEph = await R.newRatchetPair();
  const bobSigned = await R.newRatchetPair();
  const bobOneTime = await R.newRatchetPair();
  const skA = await R.x3dhInit(aliceId.privJwk, aliceId.pub, aliceEph.privJwk, aliceEph.pub, bobId.pub, bobSigned.pub, bobOneTime.pub);
  const skB = await R.x3dhRespond(bobId.privJwk, bobSigned.privJwk, bobOneTime.privJwk, aliceId.pub, aliceEph.pub);
  ok('X3DH: both sides get the same shared secret', hex(skA) === hex(skB));

  const A = await R.initSender(skA, bobSigned.pub);
  const B = await R.initReceiver(skB, bobSigned, A.dhs.pub);

  const m1 = await R.encrypt(A, 'one');
  const m2 = await R.encrypt(A, 'two');
  const m3 = await R.encrypt(A, 'three');
  ok('out of order: 3 first', (await R.decrypt(B, m3)) === 'three');
  ok('out of order: then 1', (await R.decrypt(B, m1)) === 'one');
  ok('out of order: then 2', (await R.decrypt(B, m2)) === 'two');
  let replay = false;
  try { await R.decrypt(B, m1); } catch(e){ replay = true; }
  ok('a replayed message is refused', replay);

  const r1 = await R.encrypt(B, 'reply');
  ok('the answer ratchets and opens', (await R.decrypt(A, r1)) === 'reply');
  const m4 = await R.encrypt(A, 'four');
  ok('the next message on the new chain opens', (await R.decrypt(B, m4)) === 'four');

  const bad = JSON.parse(JSON.stringify(m4));
  bad.c = Buffer.from('tampered').toString('base64');
  let refused = false;
  try { await R.decrypt(B, bad); } catch(e){ refused = true; }
  ok('a tampered ciphertext is refused', refused);
}
/* 5. exactly what the app does on the wire: the first message carries the sender's ephemeral key */
{
  const aliceId = await R.newRatchetPair(), bobId = await R.newRatchetPair();
  const bobSpk = await R.newRatchetPair(), bobOpk = await R.newRatchetPair();
  const eph = await R.newRatchetPair();
  const skA = await R.x3dhInit(aliceId.privJwk, aliceId.pub, eph.privJwk, eph.pub, bobId.pub, bobSpk.pub, bobOpk.pub);
  const A = await R.initSender(skA, bobSpk.pub);
  const msg = await R.encrypt(A, 'hello from the wire');
  msg.e = eph.pub;
  const wire = 'E2:' + JSON.stringify(msg);

  /* the answering phone: bundle in hand, no session yet */
  const parsed = JSON.parse(wire.slice(3));
  const skB = await R.x3dhRespond(bobId.privJwk, bobSpk.privJwk, bobOpk.privJwk, aliceId.pub, parsed.e);
  const B = await R.initReceiver(skB, bobSpk, parsed.h.dh);
  ok('the first wire message opens on the other phone', (await R.decrypt(B, parsed)) === 'hello from the wire');
  const back = await R.encrypt(B, 'and back');
  ok('the answer opens on the first phone', (await R.decrypt(A, back)) === 'and back');
}
/* 6. the cap on skipped messages */
{
  const st = R.newState();
  st.rk = new Uint8Array(32); st.ckr = new Uint8Array(32); st.dhr = 'x';
  let capped = false;
  try { await R.decrypt(st, {h: {dh: 'x', n: R.MAX_SKIP + 5, pn: 0}, c: 'AAAA', m: 'AAAA'}); }
  catch(e){ capped = /too many skipped/.test(e.message); }
  ok('a jump past the cap is refused before any work', capped);
}
console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
