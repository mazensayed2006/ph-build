import { webcrypto as c } from 'node:crypto';
import fs from 'node:fs';
const kp = await c.subtle.generateKey({name:'ECDSA', namedCurve:'P-256'}, true, ['sign','verify']);
const jwk = await c.subtle.exportKey('jwk', kp.privateKey);
const raw = new Uint8Array(await c.subtle.exportKey('raw', kp.publicKey));
const b64url = b => Buffer.from(b).toString('base64').replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
fs.writeFileSync('/downloads/phone-health/.secrets/vapid.json', JSON.stringify({privateJwk: jwk, publicRaw: b64url(raw)}));
fs.chmodSync('/downloads/phone-health/.secrets/vapid.json', 0o600);
console.log('vapid keys written (not printed)');
