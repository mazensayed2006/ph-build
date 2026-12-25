import { webcrypto as c } from 'node:crypto';
import fs from 'node:fs';
const mod = await import('./dist/worker.js');
const enc = new TextEncoder();
const b64u = b => Buffer.from(b).toString('base64').replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
const unb64u = s => Buffer.from(s.replace(/-/g,'+').replace(/_/g,'/'), 'base64');

// --- UA (browser) subscription keys ---
const ua = await c.subtle.generateKey({name:'ECDH', namedCurve:'P-256'}, true, ['deriveBits']);
const uaPub = new Uint8Array(await c.subtle.exportKey('raw', ua.publicKey));
const authSecret = c.getRandomValues(new Uint8Array(16));

// --- server side (worker functions) ---
const sec = JSON.parse(fs.readFileSync('.secrets/vapid.json','utf8'));
const env = { VAPID_PRIVATE: JSON.stringify(sec.privateJwk), VAPID_PUBLIC: sec.publicRaw, VAPID_SUB: 'mailto:phonehealth@example.com' };
const payload = {title:'Phone Health', body:'البطارية 87٪ · الأداء مستقر', tag:'ph-status', url:'/'};
const body = await mod.encryptPush(b64u(uaPub), b64u(authSecret), enc.encode(JSON.stringify(payload)));
const authHeader = await mod.vapidAuthHeader(env, 'https://fcm.googleapis.com/fcm/send/abc123');

// --- UA decryption (RFC 8291 / 8188) ---
const buf = new Uint8Array(body);
const salt = buf.slice(0, 16);
const rs = new DataView(buf.buffer, 16, 4).getUint32(0);
const idlen = buf[20];
const keyid = buf.slice(21, 21 + idlen);
const ct = buf.slice(21 + idlen);
const uaPrivKey = ua.privateKey;
const asPubKey = await c.subtle.importKey('raw', keyid, {name:'ECDH', namedCurve:'P-256'}, false, []);
const shared = new Uint8Array(await c.subtle.deriveBits({name:'ECDH', public: asPubKey}, uaPrivKey, 256));
const cat = (...a) => { const t = a.reduce((x,y)=>x+y.length,0); const o = new Uint8Array(t); let p=0; for(const v of a){o.set(v,p);p+=v.length;} return o; };
const keyInfo = cat(enc.encode('WebPush: info\0'), uaPub, keyid);
const ikmKey = await c.subtle.importKey('raw', shared, 'HKDF', false, ['deriveBits']);
const ikm = new Uint8Array(await c.subtle.deriveBits({name:'HKDF', hash:'SHA-256', salt: authSecret, info: keyInfo}, ikmKey, 256));
const ikmK = await c.subtle.importKey('raw', ikm, 'HKDF', false, ['deriveBits']);
const cek = new Uint8Array(await c.subtle.deriveBits({name:'HKDF', hash:'SHA-256', salt: salt, info: enc.encode('Content-Encoding: aes128gcm\0')}, ikmK, 128));
const nonce = new Uint8Array(await c.subtle.deriveBits({name:'HKDF', hash:'SHA-256', salt: salt, info: enc.encode('Content-Encoding: nonce\0')}, ikmK, 96));
const aesKey = await c.subtle.importKey('raw', cek, 'AES-GCM', false, ['decrypt']);
const rec = new Uint8Array(await c.subtle.decrypt({name:'AES-GCM', iv: nonce, tagLength:128}, aesKey, ct));
const end = rec[rec.length-1] === 2 ? rec.length - 1 : rec.length;
const plain = JSON.parse(new TextDecoder().decode(rec.slice(0, end)));
console.log('record size header:', rs, 'idlen:', idlen);
console.log('decrypted payload:', JSON.stringify(plain));
console.log('payload matches:', JSON.stringify(plain) === JSON.stringify(payload));

// --- verify VAPID JWT ---
const m = /^vapid t=([^,]+), k=(.+)$/.exec(authHeader);
const jwt = m[1];
const [h, p, s] = jwt.split('.');
const sig = unb64u(s);
const pubKey = await c.subtle.importKey('raw', unb64u(env.VAPID_PUBLIC), {name:'ECDSA', namedCurve:'P-256'}, false, ['verify']);
const ok = await c.subtle.verify({name:'ECDSA', hash:'SHA-256'}, pubKey, sig, enc.encode(h + '.' + p));
const claims = JSON.parse(Buffer.from(p.replace(/-/g,'+').replace(/_/g,'/'), 'base64').toString());
console.log('vapid header key matches public:', m[2] === env.VAPID_PUBLIC);
console.log('jwt signature valid:', ok, '| aud:', claims.aud, '| exp in hrs:', Math.round((claims.exp - Date.now()/1000)/3600));
