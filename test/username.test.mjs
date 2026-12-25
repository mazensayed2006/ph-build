/* what a username is and is not, run against the worker's own handlers on an in-memory SQLite
   (node:sqlite wearing the D1 shape, KV as a Map, so src/api.js is the code under test):

   A. a display name is display only - it moves nothing else on either account
   B. renaming either account keeps the same account, the same pairing and the same thread
   C. a name that was given up stays with the account that gave it up: nobody else can register it
      or rename into it, and whoever still has it signs in to the same person
   D. the key endpoint names the other account by row id, which is what the safety code is built on

   run: node test/username.test.mjs */
import { DatabaseSync } from 'node:sqlite';
import worker from '../src/api.js';   /* relative: the file moves with the repo */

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

let fails = 0;
const ok = (cond, msg, extra) => { console.log((cond ? 'PASS ' : 'FAIL ') + msg + (cond || extra === undefined ? '' : '  ' + JSON.stringify(extra))); if(!cond) fails++; };

/* two accounts: the owner first, then the other side */
const owner = await call('/api/register', {username: 'mazen', password: 'password123', displayName: 'مازن'});
ok(owner.status === 200 && owner.body.token, 'owner registers', owner);
const peer = await call('/api/register', {username: 'ammon', password: 'password456', displayName: 'Ammon'});
ok(peer.status === 200 && peer.body.token, 'peer registers', peer);
const T = owner.body.token, P = peer.body.token;

/* paired first: an account with no pairing has no one to send to, and these checks are about the
   rename not moving the conversation */
await call('/api/manage/peer/pair', {confirm: 'PAIR', username: 'ammon'}, T);

/* the display name is display only: the row id and the pairing do not move */
const before = await call('/api/me', undefined, T);
const renamed = await call('/api/account/display', {displayName: 'مازن الخطيب'}, T);
ok(renamed.status === 200 && renamed.body.displayName === 'مازن الخطيب', 'display name changes', renamed);
const after = await call('/api/me', undefined, T);
ok(after.body.user.id === before.body.user.id && after.body.user.username === before.body.user.username, 'display name leaves the account and the username alone', after.body.user);
ok(after.body.peer.id === before.body.peer.id && after.body.peer.username === 'ammon', 'display name leaves the other side alone', after.body.peer);

/* the owner renames himself */
const rn = await call('/api/account/username', {current: 'password123', username: 'mazen2'}, T);
ok(rn.status === 200 && rn.body.username === 'mazen2', 'owner renames', rn);
const me2 = await call('/api/me', undefined, T);
ok(me2.body.user.id === before.body.user.id, 'the same account after the rename', me2.body.user);
ok(me2.body.user.isOwner === true, 'still the owner after the rename', me2.body.user);

/* the conversation is the same conversation: the old messages and the pairing did not move */
const sent = await call('/api/send', {kind: 'text', body: 'hello', clientId: 'c1'}, T);
ok(sent.status === 200, 'a message goes out after the rename', sent.status);
const thread = await call('/api/thread?since=0', undefined, T);
const ids = (thread.body && (thread.body.messages || thread.body.msgs || thread.body.rows)) || [];
ok(thread.status === 200 && ids.length >= 1, 'the same thread carries the message after the rename', {status: thread.status, n: ids.length});
const peerThread = await call('/api/thread?since=0', undefined, P);
const pids = (peerThread.body && (peerThread.body.messages || peerThread.body.msgs || peerThread.body.rows)) || [];
ok(peerThread.status === 200 && pids.length >= 1, 'the other side sees it in the same thread', {status: peerThread.status, n: pids.length});

/* the old name is not free for anyone else */
const stolen = await call('/api/register', {username: 'mazen', password: 'password999', displayName: 'stranger'});
ok(stolen.status === 409, 'a stranger cannot register the old name', stolen);
const stealRename = await call('/api/manage/peer', {newUsername: 'mazen'}, T);
ok(stealRename.status === 409, 'the other account cannot take the old name either', stealRename);

/* whoever still has the old name reaches the same account */
const viaOld = await call('/api/login', {username: 'mazen', password: 'password123'});
ok(viaOld.status === 200 && viaOld.body.user.id === before.body.user.id, 'signing in with the old name reaches the same account', viaOld.body);
ok(viaOld.body.user.username === 'mazen2', 'and it answers with the current name', viaOld.body.user);
const wrongPass = await call('/api/login', {username: 'mazen', password: 'nope-nope'});
ok(wrongPass.status === 401, 'the old name still asks for the password', wrongPass.status);

/* the same rules on the other side, renamed by the owner */
const prn = await call('/api/manage/peer', {newUsername: 'ammon2'}, T);
ok(prn.status === 200 && prn.body.peer.username === 'ammon2', 'the owner renames the other side', prn.body);
const peerMe = await call('/api/me', undefined, P);
ok(peerMe.body.user.id === before.body.peer.id && peerMe.body.user.username === 'ammon2', 'the other side is the same account', peerMe.body.user);
const peerOld = await call('/api/login', {username: 'ammon', password: 'password456'});
ok(peerOld.status === 200 && peerOld.body.user.id === before.body.peer.id, 'the other side can sign in with its old name', peerOld.body.user);
const peerSteal = await call('/api/register', {username: 'ammon', password: 'password777', displayName: 'x'});
ok(peerSteal.status === 409, 'nobody can register the other side old name', peerSteal);

/* the key exchange now answers with the account id, which is what the safety number is built on */
const keys = await call('/api/keys', undefined, T);
ok(keys.status === 200 && Number(keys.body.id) === Number(before.body.peer.id), 'the key endpoint names the account by id', keys.body && {id: keys.body.id});

console.log(fails ? ('\n' + fails + ' FAILED') : '\nall passed');
process.exit(fails ? 1 : 0);
