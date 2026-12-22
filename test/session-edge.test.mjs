/* the two session edge cases the app relies on:
   A. several messages lose the same session at once -> all of them come back on ONE new session
   B. the answering phone still holds a session, the other side started a new one -> the message
      that carries the new session's ephemeral key starts it here, no re-send needed */
/* loaded the way the page loads it: the module publishes itself on globalThis.PHRatchet */
await import(new URL('../src/ratchet.js', import.meta.url));
const R = globalThis.PHRatchet;
let fails = 0;
const ok = (c, n) => { console.log((c ? 'PASS ' : 'FAIL ') + n); if(!c) fails++; };

async function pair(){
  const id = await R.newRatchetPair();
  const spk = await R.newRatchetPair();
  const opk = await R.newRatchetPair();
  return {id, spk, opk};
}
async function senderStart(me, peer){
  const eph = await R.newRatchetPair();
  const sk = await R.x3dhInit(me.id.privJwk, me.id.pub, eph.privJwk, eph.pub, peer.id.pub, peer.spk.pub, peer.opk.pub);
  const st = await R.initSender(sk, peer.spk.pub);
  st.eph = eph.pub;
  return st;
}
async function receiverStart(me, peerPub, msg){
  const sk = await R.x3dhRespond(me.id.privJwk, me.spk.privJwk, me.opk.privJwk, peerPub, msg.e);
  return await R.initReceiver(sk, {privJwk: me.spk.privJwk, pub: me.spk.pub}, msg.h.dh);
}

const A = await pair(), B = await pair();

/* A: three messages, one session, B starts with nothing */
let sa = await senderStart(A, B);
const m = [];
for(const t of ['one', 'two', 'three']){
  const msg = await R.encrypt(sa, t);
  if(m.length === 0) msg.e = sa.eph;
  m.push(msg);
}
let sb = await receiverStart(B, A.id.pub, m[0]);
ok(await R.decrypt(sb, m[0]) === 'one', 'A: first message of the batch opens the new session');
ok(await R.decrypt(sb, m[1]) === 'two', 'A: second message opens on the same session');
ok(await R.decrypt(sb, m[2]) === 'three', 'A: third message opens on the same session');

/* B: B holds a session, A throws it away and starts again (what resetServe does) */
const s2 = await senderStart(A, B);
const fresh = await R.encrypt(s2, 'after reset');
fresh.e = s2.eph;
let threw = false;
try { await R.decrypt(sb, fresh); } catch(e){ threw = true; }
ok(threw, 'B: the old session refuses the message written on the new one');
const sb2 = await receiverStart(B, A.id.pub, fresh);
ok(await R.decrypt(sb2, fresh) === 'after reset', 'B: the carried ephemeral key starts the new session and opens it');

/* the reply goes back the other way on the rebuilt session */
const reply = await R.encrypt(sb2, 'reply');
ok(await R.decrypt(s2, reply) === 'reply', 'B: the reply opens on the other side');

console.log(fails ? fails + ' FAILED' : 'all session edge cases pass');
process.exit(fails ? 1 : 0);
