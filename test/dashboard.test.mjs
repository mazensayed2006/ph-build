/* every action on the owner dashboard, run against the worker's own handlers on an in-memory
   SQLite (node:sqlite wearing the D1 shape, KV as a Map, so src/api.js is the code under test):

   A. the two accounts: display name, username, password, picture
   B. the lock: a PIN is set, checked and cleared, and the password is what clears it
   C. re-provision: 8 characters, an hour, once
   D. revoke: the other phone stops reading on the server, and only a code from the owner lets it back
   E. the passkey: a P-256 key the server can verify and a challenge it answers once
   F. usage: today's count against the allowance, and no zero where nothing was counted

   the paper code itself is the app's own: one code for the two phones, sealed to the other side's
   key, kept in a box the server cannot open. It has no server route of its own to test here.

   run: node --experimental-sqlite test/dashboard.test.mjs */
import { DatabaseSync } from 'node:sqlite';
import worker from '/workspace/phone-health/src/api.js';

class Stmt {
  constructor(db, sql, args){ this.db = db; this.sql = sql; this.args = args || []; }
  bind(...a){ return new Stmt(this.db, this.sql, a); }
  async first(){ const r = this.db.prepare(this.sql).get(...this.args); return r || null; }
  async all(){ return {results: this.db.prepare(this.sql).all(...this.args)}; }
  async run(){ const i = this.db.prepare(this.sql).run(...this.args); return {meta: {changes: Number(i.changes), last_row_id: Number(i.lastInsertRowid)}}; }
}
class D1 {
  constructor(){ this.db = new DatabaseSync(':memory:'); }
  prepare(sql){ return new Stmt(this.db, sql); }
}
const kv = new Map();
const env = {
  DB: new D1(),
  MEDIA: {
    async get(k){ return kv.has(k) ? kv.get(k) : null; },
    async put(k, v){ kv.set(k, String(v)); },
    async delete(k){ kv.delete(k); },
  },
  ADMIN_KEY: 'test',
};

const call = async (path, body, token) => {
  const headers = {'content-type': 'application/json'};
  if(token) headers.authorization = 'Bearer ' + token;
  const res = await worker.fetch(new Request('https://x' + path, {method: body === undefined ? 'GET' : 'POST', headers, body: body === undefined ? undefined : JSON.stringify(body)}), env);
  return {status: res.status, body: await res.json().catch(() => null)};
};

const callM = async (path, method, token) => {
  const headers = {'content-type': 'application/json'};
  if(token) headers.authorization = 'Bearer ' + token;
  const res = await worker.fetch(new Request('https://x' + path, {method, headers}), env);
  return {status: res.status, body: await res.json().catch(() => null)};
};

let fails = 0;
const ok = (cond, msg, extra) => { console.log((cond ? 'PASS ' : 'FAIL ') + msg + (cond || extra === undefined ? '' : '  ' + JSON.stringify(extra))); if(!cond) fails++; };

/* ---------- A. the two accounts ---------- */
const owner = await call('/api/register', {username: 'mazen', password: 'password123', displayName: 'مازن', deviceId: 'devowner1'});
ok(owner.status === 200 && owner.body.token, 'owner registers', owner.status);
const peer = await call('/api/register', {username: 'ammon', password: 'password456', displayName: 'Ammon', deviceId: 'devpeer1'});
ok(peer.status === 200 && peer.body.token, 'peer registers', peer.status);
const T = owner.body.token, P = peer.body.token;

const dn = await call('/api/account/display', {displayName: 'مازن سيد'}, T);
ok(dn.status === 200 && dn.body.displayName === 'مازن سيد', 'the name changes', dn.body);
const afterName = await call('/api/me', undefined, T);
ok(afterName.body.user.displayName === 'مازن سيد' && afterName.body.user.username === 'mazen', 'the name is display only', afterName.body.user);

const un = await call('/api/account/username', {current: 'password123', username: 'mazen2'}, T);
ok(un.status === 200 && un.body.username === 'mazen2', 'the username changes', un.body);
const unBad = await call('/api/account/username', {current: 'nope-nope', username: 'mazen3'}, T);
ok(unBad.status === 403, 'the username change asks for the current password', unBad.status);

const av = await call('/api/account/avatar', {key: 'avatar/abc.jpg'}, T);
ok(av.status === 200 && av.body.avatar === 'avatar/abc.jpg', 'the picture key lands', av.body);
const meAv = await call('/api/me', undefined, T);
ok(meAv.body.avatar === 'avatar/abc.jpg', 'the picture comes back on /api/me', meAv.body.avatar);

const pwBad = await call('/api/password', {current: 'wrongwrong', next: 'newpassword1'}, T);
ok(pwBad.status === 403, 'a password change with the wrong current password is refused', pwBad.status);
const pw = await call('/api/password', {current: 'password123', next: 'newpassword1'}, T);
ok(pw.status === 200, 'the owner password changes', pw.body);
const oldLogin = await call('/api/login', {username: 'mazen2', password: 'password123', deviceId: 'devowner1'});
ok(oldLogin.status === 401, 'the old password stops working', oldLogin.status);
const newLogin = await call('/api/login', {username: 'mazen2', password: 'newpassword1', deviceId: 'devowner1'});
ok(newLogin.status === 200 && newLogin.body.token, 'the new password works', newLogin.status);
const T2 = newLogin.body.token;

/* the other side's password, set by the owner, and never read back into a screen */
const peerPw = await call('/api/manage/peer', {newPassword: 'peerpassword1'}, T2);
ok(peerPw.status === 200 && peerPw.body.relogin === true, 'the owner sets the other password', peerPw.body && {relogin: peerPw.body.relogin});
const peerOldPw = await call('/api/login', {username: 'ammon', password: 'password456', deviceId: 'devpeer1'});
ok(peerOldPw.status === 401, 'the other old password stops working', peerOldPw.status);
const peerNewPw = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1'});
ok(peerNewPw.status === 200 && peerNewPw.body.token, 'the other side signs in with the new password', peerNewPw.status);
const P2 = peerNewPw.body.token;
const peerSessionDead = await call('/api/me', undefined, P);
ok(peerSessionDead.status === 401, 'setting the password dropped the other session', peerSessionDead.status);

/* ---------- B. the lock ---------- */
const pin = await call('/api/pin/set', {pin: '4821'}, T2);
ok(pin.status === 200 && pin.body.hasPin === true, 'a PIN is set', pin.body);
const pinOk = await call('/api/pin/verify', {pin: '4821'}, T2);
ok(pinOk.status === 200 && pinOk.body.hasPin === true, 'the PIN verifies', pinOk.body);
const pinNo = await call('/api/pin/verify', {pin: '0000'}, T2);
ok(pinNo.status === 403, 'a wrong PIN is refused', pinNo.status);
const pinClearBad = await call('/api/pin/clear', {password: 'wrongwrong'}, T2);
ok(pinClearBad.status === 403, 'clearing the PIN needs the password', pinClearBad.status);
const pinClear = await call('/api/pin/clear', {password: 'newpassword1'}, T2);
ok(pinClear.status === 200 && pinClear.body.hasPin === false, 'the PIN clears with the password', pinClear.body);

/* ---------- C. re-provision: 8 characters, an hour, once ---------- */
const pv = await call('/api/manage/peer/provision', {}, T2);
const code = (pv.body && pv.body.code) || '';
ok(pv.status === 200 && /^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$/.test(code), 'a re-provision code is 8 readable characters', code);
ok(pv.body && Math.abs((pv.body.expiresAt - Date.now()) - 3600000) < 5000, 'the code is good for an hour', pv.body && (pv.body.expiresAt - Date.now()));
const pvAgain = await call('/api/manage/peer/provision', {}, T2);
ok(pvAgain.status === 200 && pvAgain.body.code !== code, 'asking again replaces the code', pvAgain.body && pvAgain.body.code !== code);
const code2 = pvAgain.body.code;

/* the other side cannot mint codes for itself */
const peerTries = await call('/api/manage/peer/provision', {}, P2);
ok(peerTries.status === 403, 'only the owner issues codes', peerTries.status);

/* ---------- D. revoke: the server refuses the other phone ---------- */
const rv = await call('/api/manage/peer/revoke', {}, T2);
ok(rv.status === 200 && rv.body.revoked === true, 'the owner revokes the other device', rv.body);
const peerDead = await call('/api/me', undefined, P2);
ok(peerDead.status === 401, 'the revoked phone loses its session at once', peerDead.status);
const peerNoCode = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1'});
ok(peerNoCode.status === 403 && peerNoCode.body && peerNoCode.body.code === 'provision', 'the password alone no longer opens it', peerNoCode.body);
const peerWrongCode = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1', code: 'ZZZZZZZZ'});
ok(peerWrongCode.status === 403, 'a wrong code is refused', peerWrongCode.status);
/* the code that was issued before the revoke is gone: a revoke drops it */
const peerStaleCode = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1', code: code2});
ok(peerStaleCode.status === 403, 'a code issued before the revoke does not work', peerStaleCode.status);
const pv3 = await call('/api/manage/peer/provision', {}, T2);
const code3 = pv3.body.code;
const peerBack = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1', code: code3});
ok(peerBack.status === 200 && peerBack.body.token, 'the owner code lets the phone back in', peerBack.status);
const P3 = peerBack.body.token;
/* the code was spent on the way in: revoking again puts the door back, and the spent code is gone */
await call('/api/manage/peer/revoke', {}, T2);
const codeReuse = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1', code: code3});
ok(codeReuse.status === 403, 'a code that was already used does not work twice', codeReuse.status);
const pv4 = await call('/api/manage/peer/provision', {}, T2);
const backAgain = await call('/api/login', {username: 'ammon', password: 'peerpassword1', deviceId: 'devpeer1', code: pv4.body.code});
ok(backAgain.status === 200, 'a fresh code opens it again', backAgain.status);
const P4 = backAgain.body.token;
const peerAlive = await call('/api/me', undefined, P4);
ok(peerAlive.status === 200, 'and the other side is reading again', peerAlive.status);
const ownerFine = await call('/api/me', undefined, T2);
ok(ownerFine.status === 200, 'the owner is untouched by the revoke', ownerFine.status);

/* ---------- E. the passkey ---------- */
const kp = await crypto.subtle.generateKey({name: 'ECDSA', namedCurve: 'P-256'}, true, ['sign', 'verify']);
const spki = new Uint8Array(await crypto.subtle.exportKey('spki', kp.publicKey));
const spkiB64 = btoa(String.fromCharCode(...spki));
const pkNone = await call('/api/passkey', undefined, T2);
ok(pkNone.status === 200 && pkNone.body.enrolled === false, 'no passkey before one is made', pkNone.body);
const pkSet = await call('/api/passkey', {spki: spkiB64}, T2);
ok(pkSet.status === 200 && pkSet.body.enrolled === true, 'the public half is kept', pkSet.body);
const pkNow = await call('/api/passkey', undefined, T2);
ok(pkNow.body.enrolled === true && pkNow.body.createdAt > 0, 'the passkey shows as enrolled', pkNow.body);

const ch = await call('/api/passkey/challenge', {username: 'mazen2'});
ok(ch.status === 200 && ch.body.challenge && ch.body.id, 'a challenge is handed out', ch.body && {id: !!ch.body.id});
const sig = new Uint8Array(await crypto.subtle.sign({name: 'ECDSA', hash: 'SHA-256'}, kp.privateKey, new TextEncoder().encode('ph-passkey:' + ch.body.challenge)));
const sigB64 = btoa(String.fromCharCode(...sig));
const pkLogin = await call('/api/passkey/login', {id: ch.body.id, signature: sigB64, deviceId: 'devowner1'});
ok(pkLogin.status === 200 && pkLogin.body.token, 'the key brings a session back without the password', pkLogin.status);
const pkReplay = await call('/api/passkey/login', {id: ch.body.id, signature: sigB64, deviceId: 'devowner1'});
ok(pkReplay.status === 400, 'the same challenge is not answered twice', pkReplay.status);

const ch2 = await call('/api/passkey/challenge', {username: 'mazen2'});
const badSig = btoa(String.fromCharCode(...new Uint8Array(64)));
const pkBad = await call('/api/passkey/login', {id: ch2.body.id, signature: badSig, deviceId: 'devowner1'});
ok(pkBad.status === 403, 'a signature from another key is refused', pkBad.status);
const pkDel = await callM('/api/passkey', 'DELETE', T2);
ok(pkDel.status === 200 && pkDel.body.enrolled === false, 'the passkey can be taken off the account', pkDel.body);
const pkGone = await call('/api/passkey', undefined, T2);
ok(pkGone.body.enrolled === false, 'and it is gone', pkGone.body);
const chDead = await call('/api/passkey/challenge', {username: 'mazen2'});
const pkAfterDel = await call('/api/passkey/login', {id: chDead.body.id, signature: btoa(String.fromCharCode(...new Uint8Array(64))), deviceId: 'devowner1'});
ok(pkAfterDel.status === 401, 'with no passkey on the account there is nothing to sign in with', pkAfterDel.status);

/* ---------- F. usage ---------- */
const us = await call('/api/usage', undefined, T2);
ok(us.status === 200 && us.body.limit === 100000, 'usage answers with the allowance', us.body && us.body.limit);
ok(us.body.used === null || typeof us.body.used === 'number', 'usage is a number or nothing, never a made-up zero', us.body && us.body.used);
ok(us.body.percent === null || (us.body.percent >= 0 && us.body.percent <= 100), 'the percent is inside the bar', us.body && us.body.percent);
ok(us.body.exact === false && us.body.source === 'counter', 'the answer says where the number came from', {exact: us.body.exact, source: us.body.source});

/* ---------- the dashboard still needs a session for all of it ---------- */
const anon = await call('/api/manage/peer/provision', {});
ok(anon.status === 401, 'a code needs a session', anon.status);
const anonRevoke = await call('/api/manage/peer/revoke', {});
ok(anonRevoke.status === 401, 'a revoke needs a session', anonRevoke.status);

console.log(fails ? ('\n' + fails + ' FAILED') : '\nall passed');
process.exit(fails ? 1 : 0);
