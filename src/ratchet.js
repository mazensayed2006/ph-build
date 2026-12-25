/* ---------- the double ratchet ----------
   Ported from libsignal (signalapp/libsignal, rust/protocol):
     - chain keys: ratchet/keys.rs:148-149 (MESSAGE_KEY_SEED 0x01, CHAIN_KEY_SEED 0x02) and
       :179-182 (base material = HMAC-SHA256(chain key, seed))
     - message keys: ratchet/keys.rs:100-110, HKDF-SHA256 expand b"WhisperMessageKeys" into
       80 bytes: 32 cipher key, 32 mac key, 16 iv
     - root ratchet: ratchet/keys.rs:206-207, HKDF-SHA256 with the current root key as salt and
       the DH output as input key material, info b"WhisperRatchet", 64 bytes: new root + chain
     - the cipher: crypto.rs:36-64, AES-256-CTR with a zero nonce, then HMAC-SHA256 over the
       ciphertext
   One declared difference: libsignal's X3DH prepends 32 bytes of 0xFF to the shared secret for
   X25519 only. This app's identity keys are P-256 (WebCrypto), so that prefix does not apply and
   is not used. Everything else follows the files above. */
(function(root){
  const enc = new TextEncoder();
  const INFO_MSG = enc.encode('WhisperMessageKeys');
  const INFO_RATCHET = enc.encode('WhisperRatchet');
  const SEED_MSG = new Uint8Array([1]);
  const SEED_CHAIN = new Uint8Array([2]);
  const MAX_SKIP = 2000;          /* how far ahead a chain may jump before a message is refused */

  const webc = (typeof crypto !== 'undefined' && crypto.subtle) ? crypto.subtle : null;

  function cat(parts){
    let n = 0; parts.forEach(p => n += p.length);
    const out = new Uint8Array(n); let o = 0;
    parts.forEach(p => { out.set(p, o); o += p.length; });
    return out;
  }
  async function hmac(key, data){
    if(!webc) throw new Error('no webcrypto');
    const k = await webc.importKey('raw', key, {name: 'HMAC', hash: 'SHA-256'}, false, ['sign']);
    return new Uint8Array(await webc.sign('HMAC', k, data));
  }
  /* HKDF-SHA256, the same construction libsignal uses through the hkdf crate */
  async function hkdf(ikm, salt, info, len){
    const s = salt && salt.length ? salt : new Uint8Array(32);
    const base = await webc.importKey('raw', ikm, 'HKDF', false, ['deriveBits']);
    const bits = await webc.deriveBits({name: 'HKDF', hash: 'SHA-256', salt: s, info: info}, base, len * 8);
    return new Uint8Array(bits);
  }
  /* one step of the sending or receiving chain: the message key material and the next chain key */
  async function chainStep(chainKey){
    const material = await hmac(chainKey, SEED_MSG);
    const next = await hmac(chainKey, SEED_CHAIN);
    return {material: material, next: next};
  }
  async function messageKeys(material, counter){
    const okm = await hkdf(material, null, INFO_MSG, 80);
    return {cipherKey: okm.slice(0, 32), macKey: okm.slice(32, 64), iv: okm.slice(64, 80), counter: counter};
  }
  async function rootStep(rootKey, dhOut){
    const okm = await hkdf(dhOut, rootKey, INFO_RATCHET, 64);
    return {rootKey: okm.slice(0, 32), chainKey: okm.slice(32, 64)};
  }
  async function aesCtr(data, key, encrypt){
    const k = await webc.importKey('raw', key, 'AES-CTR', false, [encrypt ? 'encrypt' : 'decrypt']);
    const counter = new Uint8Array(16);            /* libsignal: zero nonce, crypto.rs:36 */
    return new Uint8Array(await webc[encrypt ? 'encrypt' : 'decrypt']({name: 'AES-CTR', counter: counter, length: 64}, k, data));
  }

  /* ---------- the session ---------- */
  function newState(){
    return {
      rk: null, cks: null, ckr: null,            /* root key, sending chain, receiving chain */
      n: 0, nr: 0, pn: 0,                         /* counters: sent, received, previous chain */
      dhs: null, dhr: null,                       /* our ratchet key pair, their public key */
      skipped: {}                                 /* "dhrB64:n" -> message keys, bounded below */
    };
  }
  async function dh(privJwk, pubB64){
    const priv = await webc.importKey('jwk', privJwk, {name: 'ECDH', namedCurve: 'P-256'}, false, ['deriveBits']);
    const pub = await webc.importKey('raw', b64ToBytes(pubB64), {name: 'ECDH', namedCurve: 'P-256'}, false, []);
    return new Uint8Array(await webc.deriveBits({name: 'ECDH', public: pub}, priv, 256));
  }
  function b64ToBytes(b){
    const s = atob(b); const out = new Uint8Array(s.length);
    for(let i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  }
  function bytesToB64(u){
    let s = ''; for(let i = 0; i < u.length; i++) s += String.fromCharCode(u[i]);
    return btoa(s);
  }
  async function newRatchetPair(){
    const kp = await webc.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
    const privJwk = await webc.exportKey('jwk', kp.privateKey);
    const pub = bytesToB64(new Uint8Array(await webc.exportKey('raw', kp.publicKey)));
    return {privJwk: privJwk, pub: pub};
  }

  /* X3DH: the shared secret both sides can compute before the first message */
  async function x3dhInit(myIdPrivJwk, myIdPub, myEphPrivJwk, myEphPub, theirIdPub, theirSignedPub, theirOneTimePub){
    const dh1 = await dh(myIdPrivJwk, theirSignedPub);
    const dh2 = await dh(myEphPrivJwk, theirIdPub);
    const dh3 = await dh(myEphPrivJwk, theirSignedPub);
    const parts = [dh1, dh2, dh3];
    if(theirOneTimePub) parts.push(await dh(myEphPrivJwk, theirOneTimePub));
    return await hkdf(cat(parts), null, enc.encode('WhisperText'), 32);
  }
  async function x3dhRespond(myIdPrivJwk, mySignedPrivJwk, myOneTimePrivJwk, theirIdPub, theirEphPub){
    const dh1 = await dh(mySignedPrivJwk, theirIdPub);
    const dh2 = await dh(myIdPrivJwk, theirEphPub);
    const dh3 = await dh(mySignedPrivJwk, theirEphPub);
    const parts = [dh1, dh2, dh3];
    if(myOneTimePrivJwk) parts.push(await dh(myOneTimePrivJwk, theirEphPub));
    return await hkdf(cat(parts), null, enc.encode('WhisperText'), 32);
  }

  /* the side that starts the conversation: a fresh ratchet key of its own */
  async function initSender(sk, peerRatchetPub){
    const st = newState();
    st.dhs = await newRatchetPair();
    st.dhr = peerRatchetPub;
    const step = await rootStep(sk, await dh(st.dhs.privJwk, peerRatchetPub));
    st.rk = step.rootKey; st.cks = step.chainKey;
    return st;
  }
  /* the side that answers: its signed prekey pair is the first ratchet key */
  async function initReceiver(sk, mySignedPair, theirRatchetPub){
    const st = newState();
    st.dhs = mySignedPair; st.dhr = theirRatchetPub;
    const step = await rootStep(sk, await dh(mySignedPair.privJwk, theirRatchetPub));
    st.rk = step.rootKey; st.ckr = step.chainKey;
    return st;
  }

  function header(st){
    return {dh: st.dhs.pub, pn: st.pn, n: st.n};
  }
  async function encrypt(st, plaintext){
    /* the answering side has no sending chain until it says something: that first message
       carries a fresh ratchet key of its own, which is the DH step back */
    if(!st.cks){
      if(!st.dhr) throw new Error('no peer key');
      st.dhs = await newRatchetPair();
      const first = await rootStep(st.rk, await dh(st.dhs.privJwk, st.dhr));
      st.rk = first.rootKey; st.cks = first.chainKey;
      st.pn = st.n; st.n = 0;
    }
    const step = await chainStep(st.cks);
    st.cks = step.next;
    const mk = await messageKeys(step.material, st.n);
    const h = header(st);
    const body = typeof plaintext === 'string' ? enc.encode(plaintext) : plaintext;
    const ct = await aesCtr(body, mk.cipherKey, true);
    const mac = await hmac(mk.macKey, cat([enc.encode(JSON.stringify(h)), ct]));
    st.n += 1;
    return {h: h, c: bytesToB64(ct), m: bytesToB64(mac)};
  }
  function skipKey(st, pub, n){ return pub + ':' + n; }
  async function skipMessageKeys(st, until){
    if(st.nr + MAX_SKIP < until) throw new Error('too many skipped messages');
    if(!st.ckr) throw new Error('no receiving chain');
    while(st.nr < until){
      const step = await chainStep(st.ckr);
      st.ckr = step.next;
      st.skipped[skipKey(st, st.dhr, st.nr)] = await messageKeys(step.material, st.nr);
      st.nr += 1;
    }
    const keys = Object.keys(st.skipped);
    if(keys.length > MAX_SKIP) keys.slice(0, keys.length - MAX_SKIP).forEach(k => { delete st.skipped[k]; });
  }
  async function ratchetForward(st, theirPub){
    if(st.ckr) await skipMessageKeys(st, st.nr);   /* nothing to skip on the very first step */
    st.pn = st.n; st.n = 0;
    st.dhr = theirPub;
    const step = await rootStep(st.rk, await dh(st.dhs.privJwk, theirPub));
    st.rk = step.rootKey; st.ckr = step.chainKey;
    st.dhs = await newRatchetPair();
    const send = await rootStep(st.rk, await dh(st.dhs.privJwk, theirPub));
    st.rk = send.rootKey; st.cks = send.chainKey;
  }
  async function decrypt(st, msg){
    const h = msg.h || {};
    if(!h.dh) throw new Error('no header');
    let mk = st.skipped[skipKey(st, h.dh, h.n)];
    if(mk){ delete st.skipped[skipKey(st, h.dh, h.n)]; }
    else {
      if(!st.dhr || h.dh !== st.dhr) await ratchetForward(st, h.dh);
      await skipMessageKeys(st, h.n);
      const step = await chainStep(st.ckr);
      st.ckr = step.next;
      mk = await messageKeys(step.material, h.n);
      st.nr = h.n + 1;
    }
    const ct = b64ToBytes(msg.c || '');
    const mac = bytesToB64(await hmac(mk.macKey, cat([enc.encode(JSON.stringify(h)), ct])));
    if(mac !== msg.m) throw new Error('bad mac');
    const body = await aesCtr(ct, mk.cipherKey, false);
    return new TextDecoder().decode(body);
  }

  const api = {hkdf: hkdf, hmac: hmac, chainStep: chainStep, messageKeys: messageKeys, rootStep: rootStep,
               newState: newState, newRatchetPair: newRatchetPair, dh: dh,
               x3dhInit: x3dhInit, x3dhRespond: x3dhRespond,
               initSender: initSender, initReceiver: initReceiver,
               encrypt: encrypt, decrypt: decrypt, bytesToB64: bytesToB64, b64ToBytes: b64ToBytes,
               MAX_SKIP: MAX_SKIP};
  if(typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.PHRatchet = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
