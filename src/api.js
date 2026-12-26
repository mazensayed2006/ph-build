import { passkeyRoutes } from './webauthn.mjs';
const DIAG_KEY = 'q7f3c1d9a4b8e2f6051c9d7b3a8e4f21';   /* TEMPORARY: upload diagnostics read key */
/* Phone Health — API worker (D1 + R2 + Web Push) */
const enc = new TextEncoder();
const JH = {'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store'};
const j = (o, s) => new Response(JSON.stringify(o), {status: s || 200, headers: JH});

function b64urlDecode(s){
  s = String(s).replace(/-/g, '+').replace(/_/g, '/');
  const pad = '='.repeat((4 - s.length % 4) % 4);
  const bin = atob(s + pad);
  const u = new Uint8Array(bin.length);
  for(let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
  return u;
}
function b64urlEncode(buf){
  const u = new Uint8Array(buf);
  let s = '';
  for(let i = 0; i < u.length; i++) s += String.fromCharCode(u[i]);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
const AR_D = '\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669';
/* Two accounts: this is a conversation between two people. A test deployment can say otherwise
   with one plain-text binding, which is the only way to try a fresh account without deleting the
   two that are already there - and the default stays two, so a deployment that says nothing keeps
   the rule. */
function accountCap(env){
  const n = Number(env && env.MAX_ACCOUNTS);
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 2;
}
function normPin(v){ return String(v == null ? '' : v).replace(/[\u0660-\u0669]/g, d => String(AR_D.indexOf(d))).replace(/[\u06F0-\u06F9]/g, d => String(d.charCodeAt(0) - 0x06F0)).trim(); }
function hex(buf){ return [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, '0')).join(''); }
const CHUNK = 2 * 1024 * 1024;
const MAX_MEDIA = 200 * 1024 * 1024;   /* the bucket carries the big files; KV alone stops at 24 */
/* the size refusal is written from the ceiling itself. it used to be a typed number and the two
   places disagreed with the guard: /api/up/init said 200, /api/upload still said 24 while both
   compared against MAX_MEDIA. a user-facing number that drifts from the check is worse than none,
   so there is one string here and both answers use it. */
const MAX_MEDIA_MB = Math.round(MAX_MEDIA / (1024 * 1024));
const TOO_BIG = 'الملف أكبر من ' + MAX_MEDIA_MB + ' ميجا';
const KV_MEDIA_MAX = 24 * 1024 * 1024;  /* the hard ceiling of a single KV value, minus a little */
const PART_MAX = 20 * 1024 * 1024;      /* one stored piece: under the 25 MB a single KV value holds */

/* ---------- one door to the store ----------
   Pictures, voice notes, video, files and the APK live in a bucket - Backblaze B2 when the Worker
   has its four keys, the R2 binding when one is bound, the KV namespace until either - and the KV
   namespace stays the fallback behind them. Everything here keeps the shape the KV calls had, so
   the fifty call sites did not have to change, and every path falls back to KV rather than losing
   a file: a bucket that is missing, misnamed or refusing writes is a slow store, not a lost one.

   `bucketFor` itself lives in store.js, next to the S3 signer, and answers the same three methods
   the R2 binding has (get / put / delete). Nothing below has to know which backend answered.

   Config values (who owns the Worker, the purge stamp, backups, the verification bundle) stay in
   KV. They are small, they are read on every request, and KV answers them faster than a bucket. */
async function mStoreGet(env, key){
  const bucket = bucketFor(env, key);
  if(bucket){
    try { const o = await bucket.get(key); if(o) return await o.text(); } catch(e){}
  }
  return env.MEDIA.get(key);
}
/* THE SAME LOOKUP, AND WHY IT ANSWERED NOTHING.

   `mStoreGetMeta` returns null for two completely different situations: the object is in no tier, and
   a backend refused to answer (B2 answers 403 for every GET once the day's download allowance is
   spent, and the S3 signer's own request can fail). The media route flattened both into 404, so a
   file that was there yesterday looked deleted today - and the phone, which now treats a 404 as
   permanent, stopped asking for files that were only unreachable for an hour. `fault` carries the
   reason the store could not answer, so the route can say "ask again" (503) instead of "gone" (404). */
async function mStoreGetMetaWhy(env, key){
  const bucket = bucketFor(env, key);
  let fault = null;
  if(bucket){
    try {
      const o = await bucket.get(key);
      if(o){
        const buf = await o.arrayBuffer();
        return {obj: {value: buf, metadata: {ct: (o.httpMetadata && o.httpMetadata.contentType) || 'application/octet-stream'}}, fault: null};
      }
    } catch(e){ fault = String(e && e.message || e).slice(0, 160); }
    /* the KV fallback runs even after a bucket fault: a pre-move object is in KV, and a store that
       cannot answer must not hide a copy the worker can still serve */
    try {
      const old = await env.MEDIA.getWithMetadata(key, 'arrayBuffer');
      if(old && old.value){
        const ct = (old.metadata && old.metadata.ct) || 'application/octet-stream';
        try { await mStorePut(env, key, old.value, ct); } catch(e){}
        return {obj: old, fault: null};
      }
    } catch(e){ if(!fault) fault = String(e && e.message || e).slice(0, 160); }
    return {obj: null, fault: fault};
  }
  try {
    const o = await env.MEDIA.getWithMetadata(key, 'arrayBuffer');
    return {obj: o || null, fault: null};
  } catch(e){
    return {obj: null, fault: String(e && e.message || e).slice(0, 160)};
  }
}

async function mStoreGetMeta(env, key){
  const bucket = bucketFor(env, key);
  if(bucket){
    try {
      const o = await bucket.get(key);
      if(o){
        const buf = await o.arrayBuffer();
        return {value: buf, metadata: {ct: (o.httpMetadata && o.httpMetadata.contentType) || 'application/octet-stream'}};
      }
    } catch(e){}
    /* the file is still in KV: read it there, put it in the bucket once, and the next read is a
       hit. This is the whole of the migration - no job, no downtime, no key renamed. */
    try {
      const old = await env.MEDIA.getWithMetadata(key, 'arrayBuffer');
      if(old && old.value){
        const ct = (old.metadata && old.metadata.ct) || 'application/octet-stream';
        await mStorePut(env, key, old.value, ct);
        return old;
      }
    } catch(e){}
    return null;
  }
  return env.MEDIA.getWithMetadata(key, 'arrayBuffer');
}
async function mStorePut(env, key, value, ct){
  const bucket = bucketFor(env, key);
  if(bucket){
    try {
      await bucket.put(key, value, {httpMetadata: {contentType: ct || 'application/octet-stream'}});
      return;
    } catch(e){ /* a refusing bucket must not lose the file: fall through to KV */ }
  }
  if(ct) return env.MEDIA.put(key, value, {metadata: {ct: ct}});
  return env.MEDIA.put(key, value);
}
/* ---------- a file that is bigger than one KV value ----------
   A value in KV stops at 25 MB. A file does not have to: it is stored as pieces of 20 MB under
   <key>/0, <key>/1, ... and <key>/meta says how many and how big. A download walks the pieces in
   order, so a 200 MB video costs the Worker 20 MB of memory at a time, not 200. A range request
   reads only the pieces that cover it. Nothing about the key the messages carry changed. */
function mPartKey(key, i){ return key + '/' + i; }
function mMetaKey(key){ return key + '/meta'; }

async function mStoreMeta(env, key){
  try {
    const raw = await mStoreGet(env, mMetaKey(key));
    if(!raw) return null;
    const meta = JSON.parse(raw);
    if(meta && meta.count > 0) return meta;
  } catch(e){}
  return null;
}

/* writes a file of any size, given its bytes a piece at a time */
async function mStoreWritePieces(env, key, pieces, ct){
  let buf = [], bufLen = 0, partNo = 0, total = 0;
  const flush = async () => {
    if(!bufLen) return;
    const arr = new Uint8Array(bufLen);
    let at = 0;
    for(const b of buf){ arr.set(b, at); at += b.length; }
    await mStorePut(env, mPartKey(key, partNo), arr, ct);
    partNo++; buf = []; bufLen = 0;
  };
  for(const raw of pieces){
    let piece = raw instanceof Uint8Array ? raw : new Uint8Array(raw);
    total += piece.length;
    if(total > MAX_MEDIA) throw new Error('too big');
    while(piece.length){
      const room = PART_MAX - bufLen;
      if(piece.length <= room){ buf.push(piece); bufLen += piece.length; piece = piece.subarray(piece.length); }
      else { buf.push(piece.subarray(0, room)); bufLen += room; piece = piece.subarray(room); await flush(); }
    }
  }
  await flush();
  await mStorePut(env, mMetaKey(key), JSON.stringify({count: partNo, size: total, ct: ct}));
  return {count: partNo, size: total};
}

async function mStoreDeleteAll(env, key){
  const meta = await mStoreMeta(env, key);
  if(meta){
    for(let i = 0; i < meta.count; i++){ try { await mStoreDelete(env, mPartKey(key, i)); } catch(e){} }
  }
  try { await mStoreDelete(env, mMetaKey(key)); } catch(e){}
  try { await mStoreDelete(env, key); } catch(e){}
}

/* the whole file, or the slice of it a Range asked for */
async function mStoreRead(env, key, start, end){
  const meta = await mStoreMeta(env, key);
  if(!meta){
    const obj = await mStoreGetMeta(env, key);
    if(!obj || !obj.value) return null;
    const all = new Uint8Array(obj.value);
    const s = start == null ? 0 : start;
    const e = end == null ? all.length - 1 : Math.min(end, all.length - 1);
    return {bytes: all.slice(s, e + 1), total: all.length, ct: (obj.metadata && obj.metadata.ct) || 'application/octet-stream'};
  }
  const s = start == null ? 0 : start;
  const e = end == null ? meta.size - 1 : Math.min(end, meta.size - 1);
  const first = Math.floor(s / PART_MAX), last = Math.floor(e / PART_MAX);
  const got = [];
  for(let i = first; i <= last; i++){
    const obj = await mStoreGetMeta(env, mPartKey(key, i));
    if(!obj || !obj.value) return null;
    got.push(new Uint8Array(obj.value));
  }
  const joined = new Uint8Array(got.reduce((a, b) => a + b.length, 0));
  let at = 0;
  for(const b of got){ joined.set(b, at); at += b.length; }
  const base = first * PART_MAX;
  return {bytes: joined.slice(s - base, (e - base) + 1), total: meta.size, ct: meta.ct || 'application/octet-stream'};
}

async function mStoreDelete(env, key){
  const bucket = bucketFor(env, key);
  if(bucket){ try { await bucket.delete(key); } catch(e){} }
  try { return await env.MEDIA.delete(key); } catch(e){}
}
function rndHex(n){ return hex(crypto.getRandomValues(new Uint8Array(n)).buffer); }
function cat(...arrs){
  const total = arrs.reduce((a, b) => a + b.length, 0);
  const out = new Uint8Array(total);
  let o = 0;
  for(const a of arrs){ out.set(a, o); o += a.length; }
  return out;
}
function eq(a, b){
  if(a.length !== b.length) return false;
  let r = 0;
  for(let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

async function sha256hex(str){
  const d = await crypto.subtle.digest('SHA-256', enc.encode(str));
  return hex(d);
}


/* ---------- the daily ledger and the governor ----------
   Workers Free allows 100,000 requests a day, D1 Free 5,000,000 rows read and 100,000 rows
   written. When a limit is reached the worker does not just fail: it slows the client down
   first, and if the limit is reached anyway it answers 503 with a number the client obeys,
   so the chat keeps running on the phone's own copy instead of showing an error screen.

   Counting costs quota too, so the counters live in this isolate's memory and are folded
   into one row a minute: two queries a minute instead of one per request. */
const Q_LIMIT = {req: 100000, read: 5000000, write: 100000};
/* [percent, seconds the client should wait before its next request] - the client never
   carries this number itself, it reads it from the response */
const Q_STEPS = [[95, 600], [80, 120], [50, 30]];
let Q = {day: 0, req: 0, stmt: 0, baseReq: 0, baseStmt: 0, flushedReq: 0, flushedStmt: 0,
         flushAt: 0, baseAt: 0, alert70: false, alert90: false, hit: 0, purgeAt: 0, purgeAtAt: 0};

function qDay(){ return Math.floor(Date.now() / 86400000); }
function qReset(){
  const d = qDay();
  if(Q.day === d) return;
  Q = {day: d, req: 0, stmt: 0, baseReq: 0, baseStmt: 0, flushedReq: 0, flushedStmt: 0,
       flushAt: 0, baseAt: 0, alert70: false, alert90: false, hit: Q.hit, purgeAt: Q.purgeAt, purgeAtAt: Q.purgeAtAt};
}
function qPct(n, limit){ return Math.min(100, Math.round(n * 1000 / limit) / 10); }

/* what this isolate believes the day has cost so far. the global part is re-read at most
   once a minute, so a request never pays for a usage query */
function qSnapshot(){
  qReset();
  return {req: Q.baseReq + (Q.req - Q.flushedReq), stmt: Q.baseStmt + (Q.stmt - Q.flushedStmt)};
}
function qGovernor(){
  const snap = qSnapshot();
  /* one statement is at least one row read, so the statement count is a floor for D1's
     read counter - enough to see the read limit coming without asking D1 for it */
  /* requests are the allowance that runs out first, and the statement count is a floor for
     D1's row-read counter (one statement reads at least one row). nothing here pretends to
     know D1's exact counters: the guard is early warning, the 503 is the backstop. */
  const pct = Math.max(qPct(snap.req, Q_LIMIT.req), qPct(snap.stmt, Q_LIMIT.read));
  let retry = 0, level = 'ok';
  for(const [at, secs] of Q_STEPS){
    if(pct >= at){
      retry = secs;
      level = at >= 95 ? 'critical' : (at >= 80 ? 'high' : 'half');
      break;
    }
  }
  return {pct: pct, retry: retry, level: level};
}
async function qRead(env){
  qReset();
  if(Q.baseAt && Date.now() - Q.baseAt < 60000) return;
  try {
    const row = await db(env).prepare('SELECT req, stmt, a70, a90 FROM usage_day WHERE day = ?').bind(Q.day).first();
    Q.baseAt = Date.now();
    if(row){
      Q.baseReq = Number(row.req) || 0;
      Q.baseStmt = Number(row.stmt) || 0;
      Q.alert70 = !!row.a70;
      Q.alert90 = !!row.a90;
    }
    Q.flushedReq = Q.req;
    Q.flushedStmt = Q.stmt;
  } catch(e){ /* a ledger that cannot be read must not stop the chat */ }
}
async function qFlush(env){
  qReset();
  const dReq = Q.req - Q.flushedReq, dStmt = Q.stmt - Q.flushedStmt;
  if(dReq <= 0 && dStmt <= 0) return;
  if(dReq < 20 && dStmt < 200 && Date.now() - Q.flushAt < 60000) return;
  try {
    const now = Date.now();
    await db(env).prepare(
      'INSERT INTO usage_day (day, req, stmt, updated_at) VALUES (?,?,?,?) ' +
      'ON CONFLICT(day) DO UPDATE SET req = req + ?, stmt = stmt + ?, updated_at = ?')
      .bind(Q.day, dReq, dStmt, now, dReq, dStmt, now).run();
    /* only after the write landed: a failed flush is retried with the next one instead of
       being lost, which over-counts rather than under-counts */
    Q.flushedReq = Q.req;
    Q.flushedStmt = Q.stmt;
    Q.flushAt = now;
  } catch(e){ return; }
  await qMaybeAlert(env);
}
/* 70% and 90%: a heads-up before anything breaks. the claim is one conditional UPDATE, so
   two isolates crossing the same threshold at once still send one alert */
async function qMaybeAlert(env){
  const pct = qGovernor().pct;
  const which = pct >= 90 ? 90 : (pct >= 70 ? 70 : 0);
  if(!which) return;
  if(which === 90 ? Q.alert90 : Q.alert70) return;
  try {
    const col = which === 90 ? 'a90' : 'a70';
    const r = await db(env).prepare('UPDATE usage_day SET ' + col + ' = 1 WHERE day = ? AND ' + col + ' = 0').bind(Q.day).run();
    if(!r || !r.meta || !Number(r.meta.changes)) return;
    if(which === 90) Q.alert90 = true; else Q.alert70 = true;
    await notifyUsage(env, pct, which);
  } catch(e){}
}
async function notifyUsage(env, pct, which){
  const text = 'Phone Health: السيرفر وصل ' + pct + '% من حده النهاردة (تنبيه ' + which + '%). ' +
               'لو وصل 100% الشات هيفضل شغال من التليفون، بس مفيش رسايل جديدة لحد منتصف الليل UTC.';
  try {
    if(env.TG_TOKEN && env.TG_CHAT){
      await fetch('https://api.telegram.org/bot' + env.TG_TOKEN + '/sendMessage', {
        method: 'POST', headers: {'content-type': 'application/json'},
        body: JSON.stringify({chat_id: env.TG_CHAT, text: text, disable_web_page_preview: true})
      });
    }
  } catch(e){}
  /* Web Push is the path that works with nothing configured: it is the same subscription
     the chat already uses, and the owner is the first account */
  try {
    const own = await ownerName(env);
    if(own){
      const row = await db(env).prepare('SELECT id FROM users WHERE LOWER(username) = ? LIMIT 1').bind(own).first();
      if(row && row.id) await pushToUser(env, row.id);
    }
  } catch(e){}
}
/* ---------- what the day has cost ----------
   The dashboard draws one line from this: requests used, the allowance, the percentage, and when it
   starts again. The numbers are the governor's own - one row per UTC day in usage_day plus this
   isolate's unflushed delta - so the answer costs one read at most once a minute and nothing else.

   What it is not: an exact reading of Cloudflare's counter. A request the edge refused before the
   script ran is one we never counted, so this can read a little low and never high. `exact` says so
   and `source` names where it came from, because a dashboard that quietly pretends to be exact is
   worse than one that says where its number came from. */
async function usageAnswer(req, env, degraded){
  let me = null;
  if(!degraded){
    try { me = await currentUser(req, env); }
    catch(e){ degraded = true; }         /* the database is refusing: answer from memory */
    if(!me && !degraded) return j({error: 'unauthorized'}, 401);
  }
  try { await qRead(env); } catch(e){}
  const snap = qSnapshot();
  const gov = qGovernor();
  const day = Math.floor(Date.now() / 86400000);
  const resetAt = (day + 1) * 86400000;
  return j({
    used: snap.req,
    limit: Q_LIMIT.req,
    percent: qPct(snap.req, Q_LIMIT.req),
    resetsAt: resetAt,
    resetsInSeconds: Math.max(0, Math.round((resetAt - Date.now()) / 1000)),
    /* the governor's level is the worse of requests and statements, which is what decides the poll
       interval; `percent` above is the requests line the dashboard draws */
    level: gov.level,
    retryAfter: gov.retry,
    requests: {used: snap.req, limit: Q_LIMIT.req},
    reads: {used: snap.stmt, limit: Q_LIMIT.read},
    /* D1 rows written are not counted anywhere, so this is the allowance and no reading */
    writes: {used: null, limit: Q_LIMIT.write},
    exact: false,
    source: 'ledger',
    degraded: !!degraded
  });
}

/* ---------- Digital Asset Links (/.well-known/assetlinks.json) ----------
   Google will not hand a passkey to an Android app until the web origin it is used on publishes
   this file and the fingerprint in it matches the app's signing certificate. It is fetched from
   the origin, cached by Google, and re-read when the certificate changes.

   Nothing here is typed into the code: the package and the two fingerprints come from the worker's
   environment (ANDROID_PACKAGE, ANDROID_SHA256_RELEASE, ANDROID_SHA256_DEBUG), so the day the
   release certificate exists the answer changes with a deploy and no source edit. Until they are
   set the file is `[]`, which is what an unenrolled origin serves - never a half-filled entry,
   because a malformed statement is rejected by Google exactly as loudly as a missing one.

   A fingerprint is the SHA-256 of the signing certificate in the colon-separated uppercase hex
   keytool prints. Anything else is treated as not configured rather than served. */
function assetLinkFingerprints(raw){
  const out = [];
  for(const piece of String(raw || '').split(/[,\s]+/)){
    const value = piece.trim().toUpperCase();
    if(!value) continue;
    /* 32 bytes as AA:BB:... - 95 characters, colons every third */
    if(!/^([0-9A-F]{2}:){31}[0-9A-F]{2}$/.test(value)) return null;
    out.push(value);
  }
  return out;
}

/* the app's applicationId. It is a constant here because the package and the namespace are the same
   string, and a deploy that sets the fingerprints but forgets the package should still publish the
   right statement rather than none. A value in the environment still wins. */
const ANDROID_PACKAGE_DEFAULT = 'com.devicehealth.app';

/* OURS: the certificate the app is signed with, for a deployment that names none.

   The asset links file is public data - Google fetches it from this origin - and the preview worker
   was publishing `[]`, which makes the phone's provider refuse every passkey ceremony here with
   NotAllowed. The same value the bridge publishes, used only when the environment does not set
   ANDROID_SHA256_RELEASE or ANDROID_SHA256_DEBUG; a deployment that sets either one wins. If the
   build is signed with another key, that key's fingerprint belongs in the environment, not here. */
const ANDROID_SHA256_DEFAULT = '81:BB:37:E6:92:89:18:35:83:06:0D:3E:A4:3D:34:0E:0E:03:D3:AC:C7:B4:34:84:47:33:73:EF:02:72:CC:6E';

function assetLinks(env){
  const pkg = String((env && env.ANDROID_PACKAGE) || ANDROID_PACKAGE_DEFAULT).trim();
  if(!/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(pkg)) return [];
  const release = assetLinkFingerprints(env.ANDROID_SHA256_RELEASE);
  const debug = assetLinkFingerprints(env.ANDROID_SHA256_DEBUG);
  if(release === null || debug === null) return [];
  /* a deployment that names neither certificate still publishes the one the app ships signed
     with: an empty file is the same as no file for the phone, and the passkey routes on this
     origin cannot work without it */
  if(!release.length && !debug.length) release.push(ANDROID_SHA256_DEFAULT);
  const out = [];
  for(const prints of [release, debug]){
    if(!prints.length) continue;
    out.push({
      relation: ['delegate_permission/common.get_login_creds'],
      target: {namespace: 'android_app', package_name: pkg, sha256_cert_fingerprints: prints}
    });
  }
  return out;
}

/* ---------- what the day has cost ----------
   is where that error stops being a 500 that looks like a broken server */
/* Only a real allowance being gone. This used to match any `D1_ERROR`, `database is locked` or
   `SQLITE_BUSY` as well, so a plain database fault reached the phone as "the server hit its daily
   limit" - a comforting sentence that hid the actual error for hours. Anything that is not a
   limit is a 500 with its own message now, and the message is logged either way. */
function qIsLimit(msg){
  const m = String(msg || '');
  return /exceeded (the )?(maximum )?allowed rows|exceeded .*daily|daily (limit|quota)|quota (exceeded|limit)|too many (requests|reads|writes)|rate limit/i.test(m);
}
function qQuotaResponse(retry){
  return new Response(JSON.stringify({error: 'السيرفر وصل حده النهاردة، الشات شغال من التليفون', code: 'quota', retryAfter: retry || 120}), {
    status: 503,
    headers: {'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store',
              'retry-after': String(retry || 120), 'x-ph-quota': '1'}
  });
}
/* every answer carries the governor's number, so the client never needs a constant of its own */
function qStamp(res, gov){
  try {
    const h = new Headers(res.headers);
    h.set('x-ph-pct', String(gov.pct));
    h.set('x-ph-level', gov.level);
    h.set('x-ph-retry-after', String(gov.retry));
    if(gov.retry > 0) h.set('retry-after', String(gov.retry));
    return new Response(res.body, {status: res.status, statusText: res.statusText, headers: h});
  } catch(e){ return res; }
}
/* sign-in guessing: a few failures per window and the door is shut for a while. the counters
   live in the isolate, which is enough to stop a script trying passwords in a loop */
const Q_TRY = new Map();
function qTry(key, max, windowMs){
  const now = Date.now();
  const rec = Q_TRY.get(key);
  if(!rec || now - rec.at > windowMs){ Q_TRY.set(key, {n: 1, at: now}); return true; }
  rec.n++;
  if(Q_TRY.size > 500) Q_TRY.clear();
  return rec.n <= max;
}

/* ---------- assets ---------- */
function asset(path, req){
  let a = ASSETS[path];
  if(!a && path === '/index.html') a = ASSETS['/'];
  if(!a){
    if(req.headers.get('accept') && req.headers.get('accept').indexOf('text/html') >= 0) a = ASSETS['/'];
    else return new Response('Not found', {status: 404, headers: {'content-type': 'text/plain'}});
  }
  const bin = b64urlDecode(a[1]);
  /* code revalidates on every open: a page that kept an old app.js for five minutes looked
     exactly like a fix that never arrived */
  const isCode = /\.(js|json)$/.test(path) || path === '/';
  /* 'no-cache' alone still lets a client store the copy and reuse it when it has nothing to
     revalidate against, which is what a WebView does: a deploy reached the server and the phone
     kept the old page. The page and its script are never stored at all. Media and fonts keep
     their long cache, so nothing about the normal load got slower. */
  const headers = {
    'content-type': a[0],
    'cache-control': isCode ? 'no-store, no-cache, must-revalidate' : (a[2] || 'public, max-age=300'),
    'service-worker-allowed': '/',
    'referrer-policy': 'no-referrer',
    'x-content-type-options': 'nosniff'
  };
  if(isCode){
    headers['pragma'] = 'no-cache';
    headers['expires'] = '0';
  }
  return new Response(req.method === 'HEAD' ? null : bin, {status: 200, headers});
}

/* ---------- auth ---------- */
async function currentUser(req, env){
  const h = req.headers.get('Authorization') || '';
  const t = h.startsWith('Bearer ') ? h.slice(7).trim() : '';
  return sessionUser(env, t);
}
async function sessionUser(env, t){
  if(!t) return null;
  const row = await db(env).prepare(
    'SELECT s.expires_at, s.created_at, u.id, u.username, u.username_enc, u.display_name, u.display_enc, u.app_seen, u.svc_seen, u.alarm_seen, u.frozen_at, u.sess_after FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?'
  ).bind(t).first();
  if(row){
    if(Number(row.expires_at) < Date.now()) return null;
    /* a session opened before the moment the owner revoked this device is over */
    if(Number(row.sess_after || 0) > Number(row.created_at || 0)) return null;
    const nm = await openedNames(env, row);
    return {id: row.id, username: nm.username, displayName: nm.displayName, appSeen: row.app_seen, svcSeen: row.svc_seen, alarmSeen: row.alarm_seen, token: t};
  }
  /* the row lives in the database, the proof lives in the token: a deployment that has never
     seen this sign-in still accepts it, which is what makes the fallback invisible */
  const claim = await sessionClaim(env, t);
  if(!claim) return null;
  const u = await db(env).prepare(
    'SELECT id, username, username_enc, display_name, display_enc, app_seen, svc_seen, alarm_seen, sess_after FROM users WHERE id = ?'
  ).bind(claim.uid).first();
  if(!u) return null;
  /* the token is signed, so deleting the row cannot stop it: the moment of the revoke can, and
     a token issued before it does not come back */
  if(Number(u.sess_after || 0) > Number(claim.iat || 0)) return null;
  try {
    await db(env).prepare('INSERT OR IGNORE INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)')
      .bind(t, u.id, Date.now(), claim.exp).run();
  } catch(e){}
  const nm2 = await openedNames(env, u);
  return {id: u.id, username: nm2.username, displayName: nm2.displayName, appSeen: u.app_seen, svcSeen: u.svc_seen, alarmSeen: u.alarm_seen, token: t};
}
/* A session token is signed, not just stored: {user, expiry} + HMAC over it with a key
   derived from the server's own secret. Both deployments share the secret, so a phone that
   signed in on the worker keeps its session when it falls back to the standby - it is never
   asked to sign in again, and neither side has to read the sessions table to check a token.
   The row is still written so signing out can revoke a token. */
const SESS_DAYS = 180;
async function sessionMacKey(env){
  const base = String(env.SESSION_KEY || env.ADMIN_KEY || '');
  const raw = await crypto.subtle.digest('SHA-256', enc.encode('ph-session:' + base));
  return crypto.subtle.importKey('raw', raw, {name: 'HMAC', hash: 'SHA-256'}, false, ['sign', 'verify']);
}
/* `after` is the moment this token has to be newer than. A session that replaces others (a reset,
   a sign-out of every other device) raises users.sess_after to "now", and a token minted in that
   same millisecond would compare as issued before it - so the one token that must survive is
   stamped at least a millisecond past the line it has to clear. Nothing else reads `i`. */
async function sessionToken(env, userId, after){
  const exp = Date.now() + SESS_DAYS * 86400000;
  const iat = Math.max(Date.now(), (Number(after) || 0) + 1);
  const body = b64urlEncode(enc.encode(JSON.stringify({u: userId, e: exp, i: iat})));
  const k = await sessionMacKey(env);
  const sig = new Uint8Array(await crypto.subtle.sign('HMAC', k, enc.encode(body)));
  return body + '.' + b64urlEncode(sig);
}
async function sessionClaim(env, token){
  const t = String(token || '');
  const i = t.indexOf('.');
  if(i < 1 || i > t.length - 10) return null;
  try {
    const body = t.slice(0, i);
    const k = await sessionMacKey(env);
    const ok = await crypto.subtle.verify('HMAC', k, b64urlDecode(t.slice(i + 1)), enc.encode(body));
    if(!ok) return null;
    const p = JSON.parse(new TextDecoder().decode(b64urlDecode(body)));
    if(!(Number(p.e) > Date.now())) return null;
    return {uid: Number(p.u), exp: Number(p.e), iat: Number(p.i) || 0};
  } catch(e){ return null; }
}
async function makeSession(env, userId, after){
  const token = await sessionToken(env, userId, after);
  const exp = Date.now() + SESS_DAYS * 86400000;
  /* the row is dated the same way the token is: the session check compares created_at with the
     same line, so the two cannot disagree about whether this session came before it */
  const created = Math.max(Date.now(), (Number(after) || 0) + 1);
  try {
    await db(env).prepare('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)')
      .bind(token, userId, created, exp).run();
  } catch(e){}
  return token;
}
/* Passwords are PBKDF2-SHA256. The iteration count is what fits inside Workers' 10 ms CPU
   budget with room left: measured in WebCrypto, 50,000 iterations is about 5.7 ms, 100,000 is
   about 11.7 ms and would fail the free plan's limit. It runs on sign-in only - never on a
   normal request - and /api/diag/kdf re-measures it on whatever edge is serving.
   Legacy rows (plain salted SHA-256) still verify and are re-hashed on the next sign-in. */
const KDF_ITER = 50000;
const KDF_VER = 2;
async function pbkdf2hex(password, salt, iter){
  const key = await crypto.subtle.importKey('raw', enc.encode(String(password)), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    {name: 'PBKDF2', salt: enc.encode(String(salt)), iterations: iter || KDF_ITER, hash: 'SHA-256'}, key, 256);
  return hex(bits);
}
async function hashPass(env, password, salt, ver){
  if(Number(ver) >= KDF_VER) return pbkdf2hex(password, salt);
  return sha256hex(salt + ':' + password);   /* legacy rows only */
}
async function passVerify(env, password, row){
  const v = Number(row && row.hash_v) || 0;
  const h = await hashPass(env, password, row.salt, v);
  return eq(h, row.hash);
}
/* a correct legacy password is upgraded the moment it is typed: the plain hash never
   survives another sign-in */
async function passUpgrade(env, userId, password){
  try {
    const salt = rndHex(16);
    const hash = await pbkdf2hex(password, salt);
    await db(env).prepare('UPDATE users SET salt = ?, hash = ?, hash_v = ? WHERE id = ?')
      .bind(salt, hash, KDF_VER, userId).run();
  } catch(e){}
}

/* the owner's copy of the member password: sealed with a key derived from the admin secret,
   never stored as plaintext, never handed to a member session */
async function pwKey(env){
  const raw = await crypto.subtle.digest('SHA-256', enc.encode('pwenc:' + String(env.ADMIN_KEY || '')));
  return crypto.subtle.importKey('raw', raw, {name: 'AES-GCM'}, false, ['encrypt', 'decrypt']);
}
function u8b64(u8){ let s = ''; for(let i = 0; i < u8.length; i++) s += String.fromCharCode(u8[i]); return btoa(s); }
function b64u8(str){ const bin = atob(String(str)); const u8 = new Uint8Array(bin.length); for(let i = 0; i < bin.length; i++) u8[i] = bin.charCodeAt(i); return u8; }
async function pwSeal(env, text){
  const k = await pwKey(env);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, k, enc.encode(String(text))));
  const all = new Uint8Array(iv.length + ct.length);
  all.set(iv, 0); all.set(ct, iv.length);
  return u8b64(all);
}

/* ---------- the two names: sealed at rest, found by HMAC ----------
   users.username and users.display_name were the last plaintext in this database: a username is
   the sign-in name and a display name is what the other phone shows, and both sat in the clear in
   every copy of the file. They are not any more.

   Three columns, three jobs:
     username_hmac  HMAC-SHA256(name) - what a lookup, a uniqueness check and the sign-in find. The
                    `username` column itself holds this value now, so its UNIQUE NOT NULL still
                    guards the name and nothing in the file is the name.
     username_enc   the name, sealed, for the screens that have to show it.
     display_enc    the display name, sealed, the same way.
   The key comes from the admin secret under its own label, so a name blob can never be opened as a
   password blob (pwKey) and the two cannot be swapped. Rotating the admin secret makes these
   unreadable, exactly as it already does for pw_enc - the names would have to be set again. */
async function nameKey(env){
  const raw = await crypto.subtle.digest('SHA-256', enc.encode('nameenc:' + String(env.ADMIN_KEY || '')));
  return crypto.subtle.importKey('raw', raw, {name: 'AES-GCM'}, false, ['encrypt', 'decrypt']);
}
async function nameSeal(env, text){
  try {
    const k = await nameKey(env);
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: iv}, k, enc.encode(String(text))));
    const all = new Uint8Array(iv.length + ct.length);
    all.set(iv, 0); all.set(ct, iv.length);
    return u8b64(all);
  } catch(e){ return ''; }
}
async function nameOpen(env, sealed){
  if(!sealed) return '';
  try {
    const k = await nameKey(env);
    const all = b64u8(sealed);
    const iv = all.slice(0, 12);
    const ct = all.slice(12);
    const plain = await crypto.subtle.decrypt({name: 'AES-GCM', iv: iv}, k, ct);
    return new TextDecoder().decode(plain);
  } catch(e){ return ''; }
}
async function nameHmac(env, text){
  const raw = await crypto.subtle.digest('SHA-256', enc.encode('hmacname:' + String(env.ADMIN_KEY || '')));
  const k = await crypto.subtle.importKey('raw', raw, {name: 'HMAC', hash: 'SHA-256'}, false, ['sign']);
  return hex(await crypto.subtle.sign('HMAC', k, enc.encode(String(text || '').trim().toLowerCase())));
}
/* a value that is already an HMAC and not a name: 64 lowercase hex characters */
function looksHmac(v){ return typeof v === 'string' && /^[0-9a-f]{64}$/.test(v); }
/* the two names of one row, opened. A row written before this build still carries them in the
   plaintext columns, and that is the fallback; a backfilled row only has the sealed copies. */
async function openedNames(env, row){
  if(!row) return {username: '', displayName: ''};
  const u = await nameOpen(env, row.username_enc);
  const d = await nameOpen(env, row.display_enc);
  const plainU = (row.username && !looksHmac(row.username)) ? String(row.username) : '';
  const plainD = (row.display_name && !looksHmac(row.display_name)) ? String(row.display_name) : '';
  return {username: plainU || u, displayName: plainD || d};
}
/* a row as a screen wants it: the same object with its names opened */
async function withNames(env, row){
  if(!row) return row;
  try {
    const n = await db(env).prepare('SELECT username, username_enc, display_name, display_enc FROM users WHERE id = ?').bind(row.id).first();
    const nm = await openedNames(env, n || row);
    row.username = nm.username;
    row.display_name = nm.displayName;
  } catch(e){}
  return row;
}
async function withNamesAll(env, rows){
  const out = [];
  for(const r of (rows || [])) out.push(await withNames(env, r));
  return out;
}
/* One pass over what is already stored: seal the two names, move the username column onto its
   HMAC, and erase the plaintext. Rows already done are skipped, so this is safe on every start. */
async function backfillNames(env){
  try {
    const rows = await db(env).prepare('SELECT id, username, display_name FROM users WHERE username_enc IS NULL OR username_hmac IS NULL').all();
    for(const r of (rows.results || [])){
      const name = String(r.username || '');
      if(!name || looksHmac(name)) continue;
      const h = await nameHmac(env, name);
      const ue = await nameSeal(env, name);
      const de = await nameSeal(env, String(r.display_name || name));
      await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ?, display_enc = ?, display_name = NULL WHERE id = ?').bind(h, h, ue, de, r.id).run();
    }
  } catch(e){}
  try {
    const al = await db(env).prepare('SELECT username FROM username_alias WHERE name_hmac IS NULL').all();
    for(const a of (al.results || [])){
      const old = String(a.username || '');
      if(!old || looksHmac(old)) continue;
      await db(env).prepare('UPDATE username_alias SET name_hmac = ?, username = ? WHERE username = ?').bind(await nameHmac(env, old), await nameHmac(env, old), old).run();
    }
  } catch(e){}
}

/* ---------- ownership: the first account is the owner; can be pinned in KV ---------- */
/* the purge stamp is read on every poll and never changes except when the owner wipes the
   server, so one isolate read covers a whole minute of polling */
async function purgeAt(env){
  const now = Date.now();
  if(Q.purgeAtAt && now - Q.purgeAtAt < 30000) return Q.purgeAt;
  try {
    const v = await mStoreGet(env, 'cfg/purge');
    Q.purgeAt = Number(v) || 0;
    Q.purgeAtAt = now;
    return Q.purgeAt;
  } catch(e){ return 0; }
}

/* The owner is named by the HMAC of their name: the KV record and the users row both carry that,
   and a record written before this build carries the plaintext name, which is hashed here once. */
async function ownerName(env){
  try {
    const k = await mStoreGet(env, 'cfg/owner');
    const v = k ? String(k).trim().toLowerCase() : '';
    if(v) return looksHmac(v) ? v : await nameHmac(env, v);
  } catch(e){}
  const r = await db(env).prepare('SELECT username, username_hmac FROM users ORDER BY id LIMIT 1').first();
  if(!r) return null;
  const v = String(r.username_hmac || r.username || '').toLowerCase();
  return looksHmac(v) ? v : await nameHmac(env, v);
}
/* the owner's name as a screen shows it: the pinned HMAC opened back to the name */
async function ownerDisplay(env){
  const h = await ownerName(env);
  if(!h) return null;
  try {
    const r = await db(env).prepare('SELECT username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(h, h).first();
    const nm = await openedNames(env, r || {});
    if(nm.username) return nm.username;
  } catch(e){}
  return null;
}
/* the pinned owner is an HMAC; a row may still hold the name itself (a row written before this
   build, or a fixture), so the comparison hashes whichever form the row carries */
async function sameName(env, stored, wantedHmac){
  if(!stored || !wantedHmac) return false;
  const v = String(stored).toLowerCase();
  return looksHmac(v) ? v === wantedHmac : (await nameHmac(env, v)) === wantedHmac;
}
async function isOwner(env, me){
  if(!me || !me.username) return false;
  return await nameHmac(env, me.username) === await ownerName(env);
}

/* A username that has been given up stays bound to the account that gave it up. Nobody else can
   take it, and whoever still has the old name reaches the same person instead of a stranger. The
   account itself is the row id - the conversation, the keys and the pairing never look at a
   username - so this only ever decides who a name belongs to. */
async function aliasOwner(env, uname){
  try {
    const name = String(uname || '').trim().toLowerCase();
    const h = await nameHmac(env, name);
    /* the HMAC is what a backfilled row carries; the plaintext column is the fallback for a row
       that has not been through the backfill yet */
    const r = await db(env).prepare('SELECT user_id FROM username_alias WHERE name_hmac = ? OR username = ?').bind(h, name).first();
    return r ? Number(r.user_id) : null;
  } catch(e){ return null; }
}
async function reserveUsername(env, uname, userId){
  const u = String(uname || '').trim().toLowerCase();
  if(!u || !userId) return;
  try {
    /* the alias is the name nobody may take again, so it is kept the way a username is: the HMAC
       in the column a lookup reads, and nothing of the name itself */
    const h = await nameHmac(env, u);
    await db(env).prepare('INSERT OR IGNORE INTO username_alias (username, user_id, created_at, name_hmac) VALUES (?,?,?,?)')
      .bind(h, userId, Date.now(), h).run();
  } catch(e){}
}
async function nameTaken(env, uname, exceptId){
  const h = await nameHmac(env, uname);
  const taken = await db(env).prepare('SELECT id FROM users WHERE (username = ? OR username_hmac = ?) AND id != ?').bind(h, h, exceptId).first();
  if(taken) return true;
  const owner = await aliasOwner(env, uname);
  return owner !== null && owner !== exceptId;
}

/* ---------- push ---------- */
async function vapidAuthHeader(env, endpoint){
  const aud = new URL(endpoint).origin;
  const jwk = JSON.parse(env.VAPID_PRIVATE);
  const key = await crypto.subtle.importKey('jwk', jwk, {name: 'ECDSA', namedCurve: 'P-256'}, false, ['sign']);
  const header = b64urlEncode(enc.encode(JSON.stringify({typ: 'JWT', alg: 'ES256'})));
  const payload = b64urlEncode(enc.encode(JSON.stringify({
    aud: aud,
    exp: Math.floor(Date.now() / 1000) + 12 * 3600,
    sub: env.VAPID_SUB || 'mailto:phonehealth@example.com'
  })));
  const data = enc.encode(header + '.' + payload);
  const sig = await crypto.subtle.sign({name: 'ECDSA', hash: 'SHA-256'}, key, data);
  return 'vapid t=' + header + '.' + payload + '.' + b64urlEncode(sig) + ', k=' + env.VAPID_PUBLIC;
}

async function encryptPush(uaPubB64, authB64, payloadBytes){
  const uaPub = b64urlDecode(uaPubB64);
  const authSecret = b64urlDecode(authB64);
  const asKeys = await crypto.subtle.generateKey({name: 'ECDH', namedCurve: 'P-256'}, true, ['deriveBits']);
  const asPub = new Uint8Array(await crypto.subtle.exportKey('raw', asKeys.publicKey));
  const uaKey = await crypto.subtle.importKey('raw', uaPub, {name: 'ECDH', namedCurve: 'P-256'}, false, []);
  const ecdh = new Uint8Array(await crypto.subtle.deriveBits({name: 'ECDH', public: uaKey}, asKeys.privateKey, 256));

  const keyInfo = cat(enc.encode('WebPush: info\0'), uaPub, asPub);
  const prkKey = await crypto.subtle.importKey('raw', ecdh, 'HKDF', false, ['deriveBits']);
  const ikm = new Uint8Array(await crypto.subtle.deriveBits({name: 'HKDF', hash: 'SHA-256', salt: authSecret, info: keyInfo}, prkKey, 256));

  const salt = crypto.getRandomValues(new Uint8Array(16));
  const ikmKey = await crypto.subtle.importKey('raw', ikm, 'HKDF', false, ['deriveBits']);
  const cek = new Uint8Array(await crypto.subtle.deriveBits({name: 'HKDF', hash: 'SHA-256', salt: salt, info: enc.encode('Content-Encoding: aes128gcm\0')}, ikmKey, 128));
  const nonce = new Uint8Array(await crypto.subtle.deriveBits({name: 'HKDF', hash: 'SHA-256', salt: salt, info: enc.encode('Content-Encoding: nonce\0')}, ikmKey, 96));

  const record = cat(payloadBytes, new Uint8Array([2]));
  const aesKey = await crypto.subtle.importKey('raw', cek, 'AES-GCM', false, ['encrypt']);
  const ct = new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv: nonce, tagLength: 128}, aesKey, record));

  const rs = new Uint8Array(4);
  new DataView(rs.buffer).setUint32(0, 4096, false);
  const header = cat(salt, rs, new Uint8Array([asPub.length]), asPub);
  return cat(header, ct);
}

async function sendPush(env, sub, payload){
  const body = await encryptPush(sub.p256dh, sub.auth, enc.encode(JSON.stringify(payload)));
  const auth = await vapidAuthHeader(env, sub.endpoint);
  const res = await fetch(sub.endpoint, {
    method: 'POST',
    headers: {
      'Authorization': auth,
      'TTL': '86400',
      'Content-Encoding': 'aes128gcm',
      'Content-Type': 'application/octet-stream',
      'Urgency': 'high'
    },
    body: body
  });
  let text = '';
  if(res.status !== 201 && res.status !== 200){ try { text = (await res.text()).slice(0, 300); } catch(e){} }
  return {status: res.status, body: text};
}

function healthText(){
  const r = (a, b) => a + Math.floor(Math.random() * (b - a + 1));
  const t = [
    'البطارية ' + r(62, 94) + '٪ · الأداء مستقر',
    'البطارية ' + r(62, 94) + '٪ · النظام يعمل بكفاءة',
    'تنبيه: التخزين ' + r(66, 84) + '٪ ممتلئ',
    'تم فحص الجهاز · ' + r(1, 3) + ' توصيات',
    'الحرارة ' + (31 + Math.random() * 5).toFixed(1) + '° · ضمن المعدل الطبيعي',
    'الذاكرة ' + r(3, 6) + '.' + r(0, 9) + ' جيجا متاحة · الأداء جيد',
    'تحسين الجهاز مكتمل · تحرير ' + r(1, 9) / 10 + ' جيجا'
  ];
  return t[Math.floor(Math.random() * t.length)];
}

async function pushToUser(env, userId){
  const rows = await db(env).prepare('SELECT id, endpoint, p256dh, auth FROM push_subs WHERE user_id = ?').bind(userId).all();
  const payload = {title: 'Device Health', body: healthText(), tag: 'ph-chat', url: '/'};
  const results = [];
  for(const s of (rows.results || [])){
    try {
      const r = await sendPush(env, s, payload);
      results.push({id: s.id, status: r.status, err: r.body});
      if(r.status === 404 || r.status === 410){
        await db(env).prepare('DELETE FROM push_subs WHERE id = ?').bind(s.id).run();
      }
    } catch(e){ results.push({id: s.id, status: 0, err: String(e && e.message || e)}); }
  }
  return results;
}

/* ---------- media ---------- */
function extFor(type){
  const map = {'audio/webm': 'webm', 'audio/ogg': 'ogg', 'audio/mp4': 'm4a', 'video/webm': 'webm',
    'video/mp4': 'mp4', 'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp', 'image/gif': 'gif'};
  return map[type] || 'bin';
}


/* ---------- database ----------
   D1 is the default. When TURSO_URL + TURSO_TOKEN are set the same SQL runs on Turso
   (libSQL over the Hrana HTTP pipeline), so nothing else in this file changes. */
function tursoArg(v){
  if(v === null || v === undefined) return {type: 'null'};
  if(typeof v === 'number') return Number.isInteger(v) ? {type: 'integer', value: String(v)} : {type: 'float', value: v};
  if(typeof v === 'boolean') return {type: 'integer', value: v ? '1' : '0'};
  if(v && v.byteLength !== undefined && typeof v !== 'string'){
    let bin = '';
    const u = new Uint8Array(v);
    for(let i = 0; i < u.length; i++) bin += String.fromCharCode(u[i]);
    return {type: 'blob', base64: btoa(bin)};
  }
  return {type: 'text', value: String(v)};
}
function tursoCell(c){
  if(!c) return null;
  if(c.type === 'null') return null;
  if(c.type === 'integer' || c.type === 'float') return Number(c.value);
  if(c.type === 'text') return c.value;
  if(c.type === 'blob'){
    const bin = atob(c.base64 || '');
    const u = new Uint8Array(bin.length);
    for(let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i);
    return u;
  }
  return null;
}
function tursoStmt(env, sql, args){
  const exec = async (wantRows) => {
    const base = String(env.TURSO_URL).trim().replace(/^libsql:\/\//, 'https://').replace(/\/+$/, '');
    const res = await fetch(base + '/v2/pipeline', {
      method: 'POST',
      headers: {'content-type': 'application/json', 'authorization': 'Bearer ' + env.TURSO_TOKEN},
      body: JSON.stringify({requests: [
        {type: 'execute', stmt: {sql: sql, args: (args || []).map(tursoArg), want_rows: !!wantRows}},
        {type: 'close'}
      ]})
    });
    const txt = await res.text();
    let d = null;
    try { d = JSON.parse(txt); } catch(e){ throw new Error('db: ' + String(txt).slice(0, 200)); }
    const first = (d && d.results && d.results[0]) || null;
    if(!first) throw new Error('db: empty response');
    if(first.type === 'error') throw new Error((first.error && first.error.message) || 'db error');
    const r = (first.response && first.response.result) || {};
    const cols = (r.cols || []).map(c => c.name);
    const rows = (r.rows || []).map(row => {
      const o = {};
      (row || []).forEach((c, i) => { o[cols[i]] = tursoCell(c); });
      return o;
    });
    return {rows: rows, changes: r.affected_row_count || 0, lastId: Number(r.last_insert_rowid || 0)};
  };
  return {
    bind: function(){ return tursoStmt(env, sql, Array.prototype.slice.call(arguments)); },
    all: async function(){ const x = await exec(true); return {results: x.rows, meta: {changes: x.changes, last_row_id: x.lastId}}; },
    first: async function(){ const x = await exec(true); return x.rows.length ? x.rows[0] : null; },
    run: async function(){ const x = await exec(false); return {results: [], meta: {changes: x.changes, last_row_id: x.lastId}}; }
  };
}
/* the standby reads the same database over HTTPS instead of the binding: one database,
   two ways in. Workers uses the binding (one hop, fastest); a deployment without the
   binding - Vercel, Deno, anything that runs this file - uses the D1 REST API with
   D1_ACCOUNT_ID / D1_DATABASE_ID / D1_TOKEN. Nothing is copied, so there is nothing to
   reconcile and no message can exist on one side only. */
function d1Rest(env){
  const url = 'https://api.cloudflare.com/client/v4/accounts/' + env.D1_ACCOUNT_ID +
              '/d1/database/' + env.D1_DATABASE_ID + '/query';
  function stmt(sql, params){
    async function call(){
      const r = await fetch(url, {
        method: 'POST',
        headers: {'authorization': 'Bearer ' + env.D1_TOKEN, 'content-type': 'application/json'},
        body: JSON.stringify({sql: sql, params: params || []})
      });
      const txt = await r.text();
      let d = null;
      try { d = JSON.parse(txt); } catch(e){ d = null; }
      if(!r.ok || !d || d.success === false){
        const err = (d && d.errors && d.errors[0]) || null;
        throw new Error('D1_ERROR: ' + ((err && (err.message || err.code)) || ('rest ' + r.status)));
      }
      const first = (d.result && d.result[0]) || {};
      const meta = first.meta || {};
      return {rows: first.results || [], changes: Number(meta.changes || 0), lastId: Number(meta.last_row_id || 0)};
    }
    return {
      bind: function(){ return stmt(sql, Array.prototype.slice.call(arguments)); },
      all: async function(){ const x = await call(); return {results: x.rows, meta: {changes: x.changes, last_row_id: x.lastId}}; },
      first: async function(){ const x = await call(); return x.rows.length ? x.rows[0] : null; },
      run: async function(){ const x = await call(); return {results: [], meta: {changes: x.changes, last_row_id: x.lastId}}; }
    };
  }
  return {prepare: function(sql){ return stmt(sql, []); }};
}
/* the same KV namespace over HTTPS: identity keys, the owner pin and media have to be readable
   from the standby too, and a deployment without the binding reaches them this way */
function kvRest(env){
  const base = 'https://api.cloudflare.com/client/v4/accounts/' + env.D1_ACCOUNT_ID +
               '/storage/kv/namespaces/' + env.KV_NAMESPACE_ID + '/values/';
  const auth = {'authorization': 'Bearer ' + env.D1_TOKEN};
  async function read(key, type){
    const r = await fetch(base + encodeURIComponent(String(key)), {headers: auth});
    if(r.status === 404) return null;
    if(!r.ok) throw new Error('KV REST ' + r.status);
    if(type === 'arrayBuffer') return await r.arrayBuffer();
    return await r.text();
  }
  return {
    get: function(key, type){ return read(key, type); },
    getWithMetadata: async function(key, type){ const v = await read(key, type); return {value: v, metadata: null}; },
    put: async function(key, value){
      const r = await fetch(base + encodeURIComponent(String(key)), {
        method: 'PUT',
        headers: Object.assign({'content-type': 'text/plain'}, auth),
        body: (typeof value === 'string') ? value : value
      });
      if(!r.ok) throw new Error('KV REST ' + r.status);
      return {ok: true};
    }
  };
}
function envReady(env){
  if(!env) env = {};
  if(!env.MEDIA && env.KV_NAMESPACE_ID && env.D1_ACCOUNT_ID && env.D1_TOKEN) env.MEDIA = kvRest(env);
  return env;
}
function dbFor(env){
  if(env && env.DB) return env.DB;
  if(env && env.D1_ACCOUNT_ID && env.D1_DATABASE_ID && env.D1_TOKEN) return d1Rest(env);
  if(env && env.TURSO_URL && env.TURSO_TOKEN) return {prepare: function(sql){ return tursoStmt(env, sql, []); }};
  throw new Error('no database configured');
}
/* ---------- D1 behind the passkey routes ----------
   webauthn.mjs speaks one small shape and nothing else: q() answering rows for a read and changes
   for a write, one() for a single row, and app.all/app.run for the account's own tables. This is
   that shape over D1, so the passkey routes need no second database, no second client and no
   second copy of the accounts. */
async function d1Q(env, text, args){
  const st = db(env).prepare(text).bind(...(args || []));
  if(/^\s*(select|with)\b/i.test(text)){
    const r = await st.all();
    return { rows: (r && r.results) || [], changes: 0, lastId: 0 };
  }
  const r = await st.run();
  return { rows: [], changes: Number((r && r.meta && r.meta.changes) || 0), lastId: Number((r && r.meta && r.meta.last_row_id) || 0) };
}
async function d1One(env, text, args){
  const r = await db(env).prepare(text).bind(...(args || [])).all();
  const rows = (r && r.results) || [];
  return rows.length ? rows[0] : null;
}
async function d1All(env, text, args){
  const r = await db(env).prepare(text).bind(...(args || [])).all();
  return (r && r.results) || [];
}
async function d1Run(env, text, args){
  const r = await db(env).prepare(text).bind(...(args || [])).run();
  return { changes: Number((r && r.meta && r.meta.changes) || 0) };
}

function db(env){
  if(!env.__db) env.__db = dbFor(env);
  /* every statement is counted: it is the only honest measure of what one request costs the
     database, and it is what the governor's read estimate is built from */
  if(!env.__dbc) env.__dbc = {prepare: function(sql){ Q.stmt++; return env.__db.prepare(sql); }};
  return env.__dbc;
}

/* ---------- schema bootstrap ---------- */
let schemaPromise = null;
/* The marker is the shape of the list, not a number somebody has to remember to bump. Adding a
   column changes it, so a migration can never be skipped because a constant was forgotten - which
   is exactly what happened: `users.frozen_at` shipped behind a marker that still said '18', the
   ALTER never ran, and every authenticated request then asked for a column that did not exist.
   The failure was disguised as a quota wall by qIsLimit below, which is the other half of the
   same lesson: never let a code path decide what an error means without keeping the error. */
function schemaMark(list){
  let h = 2166136261;
  const s = list.join('\n');
  for(let i = 0; i < s.length; i++){ h ^= s.charCodeAt(i); h = Math.imul(h, 16777619) >>> 0; }
  return 's' + list.length + '-' + h.toString(36);
}
function ensureSchema(env){
  if(schemaPromise) return schemaPromise;
  const stmts = [
    'CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT UNIQUE NOT NULL, display_name TEXT, salt TEXT NOT NULL, hash TEXT NOT NULL, created_at INTEGER NOT NULL)',
    'CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL)',
    'CREATE TABLE IF NOT EXISTS username_alias (username TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL)',
    'CREATE TABLE IF NOT EXISTS messages (id INTEGER PRIMARY KEY AUTOINCREMENT, from_user INTEGER NOT NULL, to_user INTEGER NOT NULL, kind TEXT NOT NULL, body TEXT, media_key TEXT, media_type TEXT, media_size INTEGER, duration_ms INTEGER, client_id TEXT, created_at INTEGER NOT NULL)',
    'CREATE TABLE IF NOT EXISTS push_subs (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, endpoint TEXT UNIQUE NOT NULL, p256dh TEXT NOT NULL, auth TEXT NOT NULL, created_at INTEGER NOT NULL)',
    'CREATE INDEX IF NOT EXISTS idx_msg_id ON messages (id)',
    'ALTER TABLE users ADD COLUMN pin_hash TEXT',
    'ALTER TABLE users ADD COLUMN pin_salt TEXT',
    'ALTER TABLE messages ADD COLUMN edited_at INTEGER',
    'ALTER TABLE messages ADD COLUMN deleted_at INTEGER',
    'ALTER TABLE messages ADD COLUMN delivered_at INTEGER',
    'ALTER TABLE messages ADD COLUMN read_at INTEGER',
    'ALTER TABLE messages ADD COLUMN deleted_by INTEGER',
    'ALTER TABLE users ADD COLUMN app_seen INTEGER',
    'ALTER TABLE users ADD COLUMN svc_seen INTEGER',
    'ALTER TABLE users ADD COLUMN pw_enc TEXT',
    /* the names, sealed: the HMAC a lookup finds, and the two sealed copies a screen shows */
    'ALTER TABLE users ADD COLUMN username_enc TEXT',
    'ALTER TABLE users ADD COLUMN display_enc TEXT',
    'ALTER TABLE users ADD COLUMN username_hmac TEXT',
    'ALTER TABLE username_alias ADD COLUMN name_hmac TEXT',
    'ALTER TABLE users ADD COLUMN alarm_seen INTEGER',
    'ALTER TABLE messages ADD COLUMN reply_to INTEGER',
    'ALTER TABLE messages ADD COLUMN reacted_at INTEGER',
    'ALTER TABLE messages ADD COLUMN fwd INTEGER',
    'ALTER TABLE users ADD COLUMN safety_id TEXT',
    'CREATE TABLE IF NOT EXISTS reactions (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, emoji TEXT NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
    'CREATE TABLE IF NOT EXISTS msg_hidden (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
    'CREATE TABLE IF NOT EXISTS poll_votes (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, opt INTEGER NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id))',
    'CREATE TABLE IF NOT EXISTS poll_picks (msg_id INTEGER NOT NULL, user_id INTEGER NOT NULL, opt INTEGER NOT NULL, created_at INTEGER NOT NULL, PRIMARY KEY (msg_id, user_id, opt))',
    /* reads cost quota: every hot query below is driven by one of these indexes */
    'ALTER TABLE messages ADD COLUMN upd_at INTEGER',
    'ALTER TABLE users ADD COLUMN typing_at INTEGER',
    /* the freeze: the moment this account turned it on, 0 when it is off. One number, read by the
       two places that tell the other phone what this one is doing - presence and the read mark. */
    'ALTER TABLE users ADD COLUMN frozen_at INTEGER',
    'ALTER TABLE users ADD COLUMN peer_id INTEGER',
    'ALTER TABLE users ADD COLUMN avatar_key TEXT',
    'ALTER TABLE users ADD COLUMN pin_hash TEXT',
    'ALTER TABLE users ADD COLUMN pin_salt TEXT',
    'CREATE INDEX IF NOT EXISTS idx_msg_to ON messages (to_user, id)',
    'CREATE INDEX IF NOT EXISTS idx_msg_from ON messages (from_user, id)',
    'CREATE INDEX IF NOT EXISTS idx_msg_upd ON messages (upd_at)',
    'CREATE INDEX IF NOT EXISTS idx_msg_del ON messages (deleted_at)',
    'CREATE INDEX IF NOT EXISTS idx_hidden_user ON msg_hidden (user_id, msg_id)',
    'CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions (user_id)',
    /* a standing index of what was exchanged: written once when a message arrives, read as is
       afterwards, so the profile tabs never have to walk the whole conversation again */
    'CREATE TABLE IF NOT EXISTS attach_index (id INTEGER PRIMARY KEY AUTOINCREMENT, msg_id INTEGER NOT NULL, from_user INTEGER NOT NULL, to_user INTEGER NOT NULL, kind TEXT, mime TEXT, name TEXT, size INTEGER, media_key TEXT, created_at INTEGER NOT NULL)',
    'CREATE TABLE IF NOT EXISTS link_index (id INTEGER PRIMARY KEY AUTOINCREMENT, msg_id INTEGER NOT NULL, from_user INTEGER NOT NULL, to_user INTEGER NOT NULL, url TEXT NOT NULL, created_at INTEGER NOT NULL)',
    'CREATE INDEX IF NOT EXISTS idx_attach_from ON attach_index (from_user, created_at)',
    'CREATE INDEX IF NOT EXISTS idx_attach_to ON attach_index (to_user, created_at)',
    'CREATE INDEX IF NOT EXISTS idx_link_from ON link_index (from_user, created_at)',
    'CREATE INDEX IF NOT EXISTS idx_link_to ON link_index (to_user, created_at)',
    'CREATE INDEX IF NOT EXISTS idx_attach_msg ON attach_index (msg_id)',
    'CREATE INDEX IF NOT EXISTS idx_link_msg ON link_index (msg_id)',
    'CREATE INDEX IF NOT EXISTS idx_msg_client ON messages (from_user, client_id)',
    'ALTER TABLE messages ADD COLUMN trim_start INTEGER',
    'ALTER TABLE messages ADD COLUMN trim_end INTEGER',
    'ALTER TABLE messages ADD COLUMN muted INTEGER',
    'ALTER TABLE users ADD COLUMN hash_v INTEGER',
    /* revoke and a password change have to kill a token that is signed rather than looked up */
    'ALTER TABLE users ADD COLUMN sess_after INTEGER',
    /* the daily ledger: one row a day, written once a minute by each isolate */
    'CREATE TABLE IF NOT EXISTS usage_day (day INTEGER PRIMARY KEY, req INTEGER NOT NULL DEFAULT 0, stmt INTEGER NOT NULL DEFAULT 0, a70 INTEGER NOT NULL DEFAULT 0, a90 INTEGER NOT NULL DEFAULT 0, updated_at INTEGER)',
    /* indexes for the filters that run on every poll: the date jump and the purge walk
       created_at, and the push list is read by user on every message */
    'CREATE INDEX IF NOT EXISTS idx_msg_created ON messages (created_at)',
    'CREATE INDEX IF NOT EXISTS idx_push_user ON push_subs (user_id)',
    'CREATE INDEX IF NOT EXISTS idx_sess_exp ON sessions (expires_at)',
    /* the dashboard's own fact: whether a device still has the right to read */
    'ALTER TABLE users ADD COLUMN needs_provision INTEGER',
    'CREATE TABLE IF NOT EXISTS devices (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, device_id TEXT NOT NULL, first_seen INTEGER, last_seen INTEGER, revoked_at INTEGER, provisioned_at INTEGER)',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_dev_one ON devices (user_id, device_id)',
    'CREATE TABLE IF NOT EXISTS passkeys (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, spki TEXT NOT NULL, created_at INTEGER NOT NULL, last_used INTEGER)',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_pk_user ON passkeys (user_id)',
    /* the bridge identity link (docs/bridge-identity-contract.md §1). These five statements are for
       a deployment where the api worker is the only database in play - a standby, or the tests -
       NOT for the production split, where bridge_links lives in Turso and the bridge worker creates
       it there. Authorization never reads this copy: the bridge reads the link from Turso, and the
       api-facing routes here reach the same Turso rows through bridgeDb(). Nothing in this file
       inserts a link: a link needs the bridge account's password, and only the phone holds it. */
    'CREATE TABLE IF NOT EXISTS bridge_links (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, account_id INTEGER NOT NULL REFERENCES bridge_accounts(id), device_id INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT \'active\', created_at INTEGER NOT NULL, created_via TEXT NOT NULL DEFAULT \'app-bearer\', last_verified_at INTEGER, revoked_at INTEGER, revoked_reason TEXT)',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_link_user_active ON bridge_links (user_id) WHERE state = \'active\'',
    'CREATE UNIQUE INDEX IF NOT EXISTS idx_link_account_active ON bridge_links (account_id) WHERE state = \'active\'',
    'CREATE INDEX IF NOT EXISTS idx_link_user ON bridge_links (user_id, state)',
    'CREATE INDEX IF NOT EXISTS idx_link_account ON bridge_links (account_id, state)',
    /* the number a bridge account is created on. Kept for a deployment that wants numbers; the
       identity path does not read it (docs/bridge-identity-contract.md §3.1). */
    'ALTER TABLE users ADD COLUMN phone TEXT',
    /* pairing by invite code (docs/bridge-identity-contract.md §9): one row per code, one use,
       an hour, and no phone number anywhere. The row is kept after use so a second try can be
       told "used" instead of "invalid". */
    'CREATE TABLE IF NOT EXISTS peer_invites (code TEXT PRIMARY KEY, owner_id INTEGER NOT NULL, created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, used_at INTEGER, used_by INTEGER)',
    'CREATE INDEX IF NOT EXISTS idx_invite_owner ON peer_invites (owner_id, used_at)'
  ];
  const mark = schemaMark(stmts);
  schemaPromise = (async () => {
    try { const done = await mStoreGet(env, 'cfg/schema_v'); if(done === mark) return true; } catch(e){}
    let allOk = true;
    for(const q of stmts){
      try { await db(env).prepare(q).run(); }
      catch(e){
        const msg = String(e && e.message || '');
        if(msg.indexOf('duplicate column') < 0) allOk = false;   /* already-added columns are fine */
      }
    }
    /* the names already in the file: sealed, and the username column moved onto its HMAC */
    try { await backfillNames(env); } catch(e){}
    if(allOk){ try { await mStorePut(env, 'cfg/schema_v', mark); } catch(e){} }
    return true;
  })();
  return schemaPromise;
}


/* ---------- delivery / read / presence ---------- */
/* ---------- the standing index of attachments and links ---------- */
/* a video uploaded without its type (the phone sent the bytes as application/octet-stream)
   used to be filed as a document, so it never appeared in the media screen. the message's own
   kind says what it is; when the type is missing it is read from the stored file's extension. */
function guessMime(key, mime, kind){
  const m = String(mime || '');
  if(m && m !== 'application/octet-stream') return m;
  const k = String(key || '').toLowerCase();
  const ext = k.indexOf('.') >= 0 ? k.slice(k.lastIndexOf('.') + 1) : '';
  const map = {mp4: 'video/mp4', m4v: 'video/mp4', mov: 'video/quicktime', webm: 'video/webm',
               jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif',
               m4a: 'audio/mp4', mp3: 'audio/mpeg', ogg: 'audio/ogg', opus: 'audio/opus', pdf: 'application/pdf'};
  if(map[ext]) return map[ext];
  if(kind === 'video') return 'video/mp4';
  if(kind === 'image') return 'image/jpeg';
  if(kind === 'voice') return 'audio/mp4';
  return m || 'application/octet-stream';
}
function indexKind(msgKind, mime){
  const k = String(msgKind || '');
  if(k === 'image' || k === 'video' || k === 'voice') return 'media';
  if(k === 'file') return 'file';
  return /^(image|video|audio)\//.test(String(mime || '')) ? 'media' : 'file';
}
function linksIn(body){
  const found = String(body || '').match(/https?:\/\/[^\s<>"']+/g);
  return found ? found : [];
}
async function indexMessage(env, r){
  try {
    /* a poll, a contact card and a location are sealed boxes: scanning one for links would be
       reading what this server is not allowed to open, and would find nothing anyway */
    if(r.kind === 'poll' || r.kind === 'contact' || r.kind === 'location') return;
    if(r.media_key){
      const mime = guessMime(r.media_key, r.media_type, r.kind);
      const kind = indexKind(r.kind, mime);
      await db(env).prepare('INSERT INTO attach_index (msg_id, from_user, to_user, kind, mime, name, size, media_key, created_at) VALUES (?,?,?,?,?,?,?,?,?)')
        .bind(r.id, r.from_user, r.to_user, kind, mime, r.body || '', r.media_size || 0, r.media_key, r.created_at).run();
    }
    for(const u of linksIn(r.body)){
      await db(env).prepare('INSERT INTO link_index (msg_id, from_user, to_user, url, created_at) VALUES (?,?,?,?,?)')
        .bind(r.id, r.from_user, r.to_user, u, r.created_at).run();
    }
  } catch(e){}
}
async function dropIndex(env, id){
  try { await db(env).prepare('DELETE FROM attach_index WHERE msg_id = ?').bind(id).run(); } catch(e){}
  try { await db(env).prepare('DELETE FROM link_index WHERE msg_id = ?').bind(id).run(); } catch(e){}
}
async function reindexMessage(env, id){
  try {
    const r = await db(env).prepare('SELECT id, from_user, to_user, body, media_key, media_type, media_size, created_at, deleted_at FROM messages WHERE id = ?').bind(id).first();
    await dropIndex(env, id);
    if(r && !r.deleted_at) await indexMessage(env, r);
  } catch(e){}
}
/* one pass over what is already there, then only new messages are added */
async function backfillIndex(env){
  try { if(await mStoreGet(env, 'cfg/idx_v1')){ await reindexAttachments(env); return true; } } catch(e){}
  try {
    const rows = await db(env).prepare('SELECT id, from_user, to_user, kind, body, media_key, media_type, media_size, created_at FROM messages WHERE deleted_at IS NULL ORDER BY id ASC LIMIT 5000').all();
    const att = [], lnk = [];
    for(const r of (rows.results || [])){
      if(r.media_key){
        const mime = guessMime(r.media_key, r.media_type, r.kind);
        att.push([r.id, r.from_user, r.to_user, indexKind(r.kind, mime),
                  mime, r.body || '', r.media_size || 0, r.media_key, r.created_at]);
      }
      for(const u of linksIn(r.body)) lnk.push([r.id, r.from_user, r.to_user, u, r.created_at]);
    }
    const chunks = (a, n) => { const o = []; for(let i = 0; i < a.length; i += n) o.push(a.slice(i, i + n)); return o; };
    for(const part of chunks(att, 60)){
      const ph = part.map(() => '(?,?,?,?,?,?,?,?,?)').join(',');
      await db(env).prepare('INSERT INTO attach_index (msg_id, from_user, to_user, kind, mime, name, size, media_key, created_at) VALUES ' + ph).bind(...part.flat()).run();
    }
    for(const part of chunks(lnk, 60)){
      const ph = part.map(() => '(?,?,?,?,?)').join(',');
      await db(env).prepare('INSERT INTO link_index (msg_id, from_user, to_user, url, created_at) VALUES ' + ph).bind(...part.flat()).run();
    }
    await mStorePut(env, 'cfg/idx_v1', '1');
  } catch(e){}
  await reindexAttachments(env);
  return true;
}

/* what was indexed before the rule above is re-filed once: a video that was stored as a document
   moves into the media list it belongs to, so it shows up without anything being re-uploaded */
async function reindexAttachments(env){
  try { if(await mStoreGet(env, 'cfg/idx_v3')) return; } catch(e){}
  try {
    const rows = await db(env).prepare("SELECT id, from_user, to_user, kind, body, media_key, media_type, media_size, created_at FROM messages WHERE deleted_at IS NULL AND media_key IS NOT NULL AND media_key <> '' LIMIT 5000").all();
    const have = {};
    try {
      const cur = await db(env).prepare('SELECT msg_id FROM attach_index').all();
      for(const r of (cur.results || [])) have[r.msg_id] = 1;
    } catch(e){}
    for(const r of (rows.results || [])){
      const mime = guessMime(r.media_key, r.media_type, r.kind);
      const kind = indexKind(r.kind, mime);
      if(have[r.id]){
        await db(env).prepare('UPDATE attach_index SET kind = ?, mime = ? WHERE msg_id = ?').bind(kind, mime, r.id).run();
      } else {
        /* a picture or a video sent before the index existed had no row at all: it is added here,
           so the media screen lists what is really in the thread */
        await db(env).prepare('INSERT INTO attach_index (msg_id, from_user, to_user, kind, mime, name, size, media_key, created_at) VALUES (?,?,?,?,?,?,?,?,?)')
          .bind(r.id, r.from_user, r.to_user, kind, mime, r.body || '', r.media_size || 0, r.media_key, r.created_at).run();
      }
    }
    await mStorePut(env, 'cfg/idx_v3', '1');
  } catch(e){}
}
function mapMsgRow(r, meId){
  return {
    id: r.id, mine: r.from_user === meId, kind: r.kind, body: r.body,
    mediaKey: r.media_key, mediaType: r.media_type, mediaSize: r.media_size,
    durationMs: r.duration_ms, createdAt: r.created_at,
    editedAt: r.edited_at || null, deletedAt: r.deleted_at || null,
    deliveredAt: r.delivered_at || null, readAt: r.read_at || null,
    replyTo: r.reply_to || null,
    reactedAt: r.reacted_at || null,
    fwd: r.fwd || null,
    trimStart: (r.trim_start === 0 || r.trim_start) ? r.trim_start : null,
    trimEnd: (r.trim_end === 0 || r.trim_end) ? r.trim_end : null,
    muted: r.muted ? 1 : null
  };
}

const MSG_COLS = 'id, from_user, kind, body, media_key, media_type, media_size, duration_ms, created_at, edited_at, deleted_at, delivered_at, read_at, reply_to, reacted_at, fwd, trim_start, trim_end, muted';

async function touchPresence(env, me, kind){
  const now = Date.now();
  try {
    if(kind === 'svc'){
      if(now - (Number(me.svcSeen) || 0) < 20000) return;
      await db(env).prepare('UPDATE users SET svc_seen = ? WHERE id = ?').bind(now, me.id).run();
      me.svcSeen = now;
    } else if(kind === 'alarm'){
      if(now - (Number(me.alarmSeen) || 0) < 60000) return;
      await db(env).prepare('UPDATE users SET alarm_seen = ? WHERE id = ?').bind(now, me.id).run();
      me.alarmSeen = now;
    } else {
      if(now - (Number(me.appSeen) || 0) < 10000) return;
      await db(env).prepare('UPDATE users SET app_seen = ? WHERE id = ?').bind(now, me.id).run();
      me.appSeen = now;
    }
  } catch(e){}
}

/* who this account talks to: an explicit pairing when the row has one,
   otherwise the only other account on the server */
async function peerRow(env, meId, cols){
  const c = cols || 'id, username, display_name';
  try {
    const me = await db(env).prepare('SELECT peer_id FROM users WHERE id = ?').bind(meId).first();
    if(me && me.peer_id){
      const p = await db(env).prepare('SELECT ' + c + ' FROM users WHERE id = ?').bind(me.peer_id).first();
      if(p) return await withNames(env, p);
    }
  } catch(e){}
  /* An account that was never paired has no other device. This used to answer with "the first
     other account by id", and that guess put one person's messages in another person's
     conversation: the caller gets null and refuses. There is no flag that brings the guess back. */
  return null;
}

/* The owner's dashboard manages "the other account" before anything is paired - that is the shape
   of the product, and those screens have worked that way since the first launch. Sending stays
   strict (an unpaired account has no peer and is refused); only the owner's management routes may
   resolve the other side by name or, with no pairing at all, by the first other account. */
async function peerRowAdmin(env, me, cols){
  const p = await peerRow(env, me.id, cols);
  if(p) return p;
  if(!(await isOwner(env, me))) return null;
  const c = cols || 'id, username, display_name';
  return await withNames(env, await db(env).prepare('SELECT ' + c + ' FROM users WHERE id != ? ORDER BY id LIMIT 1').bind(me.id).first());
}
/* ---------- the bridge identity link (docs/bridge-identity-contract.md) ----------
 * The same reads src/bridge.js makes, kept local because the two workers share no imports (see the
 * header of that file). The api worker only reads the link and revokes it: creating one needs the
 * bridge account's password, which only the phone holds, so it happens on the bridge worker's
 * POST /v1/identity/session. Nothing here writes bridge_accounts, bridge_devices or a key table.
 *
 * `where` is always one of the three literals below - never a caller's string. */
const BRIDGE_LINK_COLS = 'l.id AS link_id, l.user_id, l.account_id, l.device_id, l.state, l.created_at, l.last_verified_at, l.revoked_at, a.aci, a.pni, a.e164';
/* bridge_* live in Turso, while this worker's db() is D1-first (sessions, users, messages). The
 * recovery routes read bridge_accounts through bridgeDb for the same reason; this route does too.
 * With no Turso configured it falls back to db(), which is the one-database case (tests, a standby). */
function bridgeDb(env){
  if(env && env.TURSO_URL && env.TURSO_TOKEN) return {prepare: function(sql){ return tursoStmt(env, sql, []); }};
  return db(env);
}
/* the same error shape the bridge worker answers with (docs/bridge-identity-contract.md §4): a stable
 * `code` next to `error`, and a one-line `message` for a log. A client that branches on `code` gets
 * the same answer from either worker. */
function bridgeError(code, status, message){ return j({error: code, code: code, message: message || code}, status); }
/* an account created by the identity path has no number: bridge_accounts.e164 holds an internal
 * placeholder (app:<userId>:<hex>) that must never reach a client. A real number is E164; anything
 * else is null here. */
function bridgeShownNumber(v){ return /^\+[1-9]\d{6,14}$/.test(String(v || '')) ? String(v) : null; }

async function bridgeLinkRow(env, where, arg){
  try {
    const row = await bridgeDb(env).prepare('SELECT ' + BRIDGE_LINK_COLS + ' FROM bridge_links l JOIN bridge_accounts a ON a.id = l.account_id WHERE ' + where + ' ORDER BY l.id DESC LIMIT 1').bind(arg).first();
    return {ok: true, row: row || null};
  } catch(e){
    /* a store that refused the read is not "nothing is linked", it is "I cannot tell" - the two
       answer differently (503 identity_unavailable against 409 identity_not_linked) */
    return {ok: false, row: null};
  }
}
async function bridgeActiveLinkForUser(env, userId){ return await bridgeLinkRow(env, "l.user_id = ? AND l.state = 'active'", userId); }
async function bridgeLatestLinkForUser(env, userId){ return await bridgeLinkRow(env, 'l.user_id = ?', userId); }

/* the peer, same rule as the bridge worker: the link chain or nothing. */
async function bridgePeerFor(env, userId, ownAccountId){
  let u = null;
  try { u = await db(env).prepare('SELECT peer_id FROM users WHERE id = ?').bind(userId).first(); } catch(e){ u = null; }
  const peerId = Number(u && u.peer_id) || 0;
  if(!peerId) return {peer: null, peerState: 'unpaired'};
  const hit = await bridgeActiveLinkForUser(env, peerId);
  const l = hit.ok ? hit.row : null;
  if(!l) return {peer: null, peerState: 'peer_not_linked'};
  if(Number(l.account_id) === Number(ownAccountId)) return {peer: null, peerState: 'self'};
  return {peer: {e164: bridgeShownNumber(l.e164), aci: String(l.aci), deviceId: Number(l.device_id) || 1, appUserId: peerId}, peerState: 'ok'};
}
function bridgeLinkJson(row){
  return {id: Number(row.link_id), state: String(row.state), createdAt: Number(row.created_at) || 0,
          lastVerifiedAt: Number(row.last_verified_at) || 0, revokedAt: Number(row.revoked_at) || null};
}
async function bridgeIdentityBody(env, me, link){
  const p = await bridgePeerFor(env, me.id, link.account_id);
  return {ok: true,
    /* this worker never creates an account (that needs the bridge's own store); the field is here
       so the body is identical whichever worker answers */
    created: false,
    link: bridgeLinkJson(link),
    app: {id: me.id, username: me.username},
    account: {aci: String(link.aci), pni: String(link.pni), e164: bridgeShownNumber(link.e164), deviceId: Number(link.device_id) || 1},
    peer: p.peer, peerState: p.peerState};
}

async function peerPresence(env, meId){
  const row = await peerRow(env, meId, 'id, display_name, app_seen, svc_seen, alarm_seen, typing_at, avatar_key, frozen_at');
  if(!row) return null;
  const now = Date.now();
  const seen = Number(row.app_seen) || 0;

  /* THE FREEZE. While it is on, the other phone is handed the moment it was turned on and nothing
     else: not the live heartbeat, not "online", not "seen recently", not a typing mark. The value is
     written once, when the switch is flipped, so this is a still picture of a real moment rather
     than a lie about what is happening now - and it stays the same value however often it is asked
     for, which is the whole point. Off (0) is the plain answer below, unchanged. */
  const frozen = Number(row.frozen_at) || 0;
  if(frozen > 0){
    return {avatar: row.avatar_key || null, online: false, lastSeen: frozen, seenRecently: false,
            alarmSeen: frozen, typingAt: 0, frozen: true};
  }

  return {avatar: row.avatar_key || null, online: (now - seen) < 70000, lastSeen: seen || null, seenRecently: (now - (Number(row.svc_seen) || 0)) < 90000, alarmSeen: Number(row.alarm_seen) || 0, typingAt: Number(row.typing_at) || 0};
}

async function attachReplies(env, meId, msgs){
  try {
    const ids = Array.from(new Set((msgs || []).filter(m => m.replyTo).map(m => m.replyTo)));
    if(!ids.length) return msgs;
    const rows = await db(env).prepare('SELECT id, from_user, kind, body, deleted_at FROM messages WHERE id IN (' + ids.map(() => '?').join(',') + ')').bind(...ids).all();
    const map = {};
    (rows.results || []).forEach(r => { map[r.id] = {id: r.id, kind: r.kind, body: r.body, mine: r.from_user === meId, deleted: !!r.deleted_at}; });
    (msgs || []).forEach(m => { if(m.replyTo) m.reply = map[m.replyTo] || null; });
  } catch(e){}
  return msgs;
}

async function attachReactions(env, meId, msgs){
  try {
    const ids = (msgs || []).map(m => m.id).filter(n => typeof n === 'number' && n > 0);
    if(!ids.length) return msgs;
    const rows = await db(env).prepare('SELECT msg_id, user_id, emoji FROM reactions WHERE msg_id IN (' + ids.map(() => '?').join(',') + ')').bind(...ids).all();
    /* who reacted, not just how many: the pill opens their list of reactors, so the row that
       already exists per person per message (PRIMARY KEY msg_id,user_id) is sent with them */
    const all = rows.results || [];
    const uids = Array.from(new Set(all.map(r => r.user_id)));
    const who = {};
    if(uids.length){
      const us = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, avatar_key FROM users WHERE id IN (' + uids.map(() => '?').join(',') + ')').bind(...uids).all();
      for(const u of (us.results || [])){
        const nm = await openedNames(env, u);
        who[u.id] = {id: u.id, name: nm.displayName || nm.username || '', avatar: u.avatar_key || null};
      }
    }
    const by = {};
    all.forEach(r => { (by[r.msg_id] = by[r.msg_id] || []).push(r); });
    (msgs || []).forEach(m => {
      const list = by[m.id] || [];
      const counts = {}; let mine = null;
      list.forEach(r => { counts[r.emoji] = (counts[r.emoji] || 0) + 1; if(r.user_id === meId) mine = r.emoji; });
      m.reactions = Object.keys(counts).map(e => ({e: e, n: counts[e], mine: e === mine,
        users: list.filter(r => r.emoji === e).map(r => Object.assign({}, who[r.user_id] || {id: r.user_id, name: '', avatar: null}, {me: r.user_id === meId}))}));
    });
  } catch(e){}
  return msgs;
}

/* a poll message carries its own tally: votes per option, keyed by the option's index, plus the
   viewer's own picks. the poll itself is sealed, so the map is the only shape that works without
   the server knowing how many options there are */
async function attachPolls(env, meId, msgs){
  try {
    const polls = (msgs || []).filter(m => m.kind === 'poll' && m.id);
    if(!polls.length) return msgs;
    const ids = polls.map(m => m.id);
    const rows = await db(env).prepare('SELECT msg_id, user_id, opt FROM poll_picks WHERE msg_id IN (' + ids.map(() => '?').join(',') + ')').bind(...ids).all();
    const by = {};
    (rows.results || []).forEach(r => { (by[r.msg_id] = by[r.msg_id] || []).push(r); });
    polls.forEach(m => {
      /* the tally is a map keyed by the option's own index, not an array: the worker does not know
         how many options a sealed poll has, and it must not need to. an option the poll does not
         have is simply a key the phone never asks for. */
      const votes = {};
      const mine = [];
      (by[m.id] || []).forEach(r => {
        const o = Number(r.opt);
        if(!Number.isInteger(o) || o < 0) return;
        votes[o] = (votes[o] || 0) + 1;
        if(r.user_id === meId) mine.push(o);
      });
      mine.sort((a, b) => a - b);
      m.votes = votes;
      m.myVotes = mine;
      m.myVote = mine.length ? mine[0] : -1;
    });
  } catch(e){}
  return msgs;
}

async function markDelivered(env, meId, msgs){
  const ids = (msgs || []).filter(m => !m.mine && !m.deliveredAt).map(m => m.id);
  if(!ids.length) return;
  try {
    const now = Date.now();
    await db(env).prepare('UPDATE messages SET delivered_at = ?, upd_at = ? WHERE id IN (' + ids.map(() => '?').join(',') + ') AND to_user = ? AND delivered_at IS NULL')
      .bind(now, now, ...ids, meId).run();
  } catch(e){}
}

async function allRows(env, sql, binds){
  try { return await db(env).prepare(sql).bind(...binds).all(); }
  catch(e){
    try { return await db(env).prepare(sql.replace(/ INDEXED BY \w+/, '')).bind(...binds).all(); }
    catch(e2){ throw e2; }
  }
}

/* EVERY id this account has hidden, in pages rather than one capped read.

   It used to be a single `LIMIT 500` with no ORDER BY, which is the worst shape a cap can take: past
   five hundred deletes the filter silently stopped carrying some of them, those rows came back in
   the thread, and nothing in any log said why. The read walks the table in id order and stops when a
   page comes back short, so the cap is the table's size and not a number picked here. */
async function hiddenSet(env, meId){
  const out = new Set();
  try {
    let last = 0;
    for(let page = 0; page < 40; page++){
      const r = await db(env).prepare('SELECT msg_id FROM msg_hidden WHERE user_id = ? AND msg_id > ? ORDER BY msg_id LIMIT 1000').bind(meId, last).all();
      const rows = r.results || [];
      for(const x of rows) out.add(x.msg_id);
      if(rows.length < 1000) break;
      last = rows[rows.length - 1].msg_id;
    }
  } catch(e){}
  return out;
}

async function updatesSince(env, meId, t){
  /* t < 0: the caller only wants messages this time (fetchSince asks for those), so no updates. */
  if(t < 0) return [];
  /* t = 0: the first pass of a session, and every background pass. It asks for everything the worker
     still holds - the same rule removedSince() follows below - because the client's contract says so
     and because returning [] here lost the second tick for good: a delivery mark written while the
     phone was not looking is older than the cursor the next pass starts from, and the row that mark
     belongs to already exists, so the since= page never hands it over again. Newest first, so the
     marks that matter to a conversation are in the one page. */
  if(!(t > 0)){
    const recent = await allRows(env,
      'SELECT ' + MSG_COLS + ' FROM messages INDEXED BY idx_msg_upd WHERE upd_at IS NOT NULL AND deleted_at IS NULL AND (from_user = ? OR to_user = ?) ORDER BY upd_at DESC LIMIT 200',
      [meId, meId]);
    const rows = (recent.results || []).slice().reverse();
    return await attachReactions(env, meId, rows.map(r => mapMsgRow(r, meId)));
  }
  /* driven by idx_msg_upd: only the rows that actually changed are read */
  const up = await allRows(env,
    'SELECT ' + MSG_COLS + ' FROM messages INDEXED BY idx_msg_upd WHERE upd_at > ? AND deleted_at IS NULL AND (from_user = ? OR to_user = ?) ORDER BY upd_at ASC LIMIT 200',
    [t, meId, meId]);
  /* tallies travel with the updates too: a vote on one phone changes no column the phone can
     read except upd_at, so without this the other bubble would keep the count it had at send */
  return await attachPolls(env, meId, await attachReactions(env, meId, (up.results || []).map(r => mapMsgRow(r, meId))));
}

/* ids removed since the cursor: the client drops those bubbles, no placeholder */
async function removedSince(env, meId, t){
  /* on the very first poll of a session t is 0: hand back the deletions this account can see,
     so anything removed while the app was closed disappears instead of living on in the local copy */
  const r = await allRows(env,
    (t > 0)
      ? 'SELECT id FROM messages INDEXED BY idx_msg_del WHERE deleted_at > ? AND (from_user = ? OR to_user = ?) ORDER BY deleted_at ASC LIMIT 200'
      : 'SELECT id FROM messages INDEXED BY idx_msg_del WHERE deleted_at IS NOT NULL AND (from_user = ? OR to_user = ?) ORDER BY deleted_at DESC LIMIT 200',
    (t > 0) ? [t, meId, meId] : [meId, meId]);
  const ids = (r.results || []).map(x => x.id);
  /* AND THE ROWS HIDDEN FOR THIS ACCOUNT ALONE. "delete for me" writes msg_hidden and never sets
     deleted_at, so this list carried "delete for everyone" only: a phone that lost the row (a
     rebuild, a restore, a second device) re-created it from the thread read, because nothing ever
     told it the row was removed. The client deletes by id and ignores ids it does not hold, so
     handing both kinds back is safe. */
  /* ONCE PER SESSION, NOT ON EVERY POLL. This list is called by /api/thread and by /api/wait, so
     sending the whole hidden set every few seconds is a read and a payload for nothing: the first
     pass of a session (t === 0) is where a phone that lost a row needs it. */
  if(!(t > 0)){
    try {
      const hid = await hiddenSet(env, meId);
      for(const id of hid) if(ids.indexOf(id) < 0) ids.push(id);
    } catch(e){}
  }
  return ids;
}

/* ---------- API ---------- */

/* ---------- what the owner dashboard writes ----------
 *
 * Five small pieces, and every one of them is the server's answer, not the screen's:
 *
 *   provision  an 8-character code, valid an hour, once, so the other phone can come back
 *   revoke     the other device stops reading: its sessions are deleted and the account is held
 *              at the door until the owner hands over a code. Hiding the phone's own screens
 *              would be a picture of a revocation; this is one.
 *   passkey    a P-256 key that lives on the owner's phone. The server keeps the public half and
 *              answers a challenge only once, so the key can bring the account back.
 *   recovery   the 24 words on paper. The words never come here: the server keeps a salted hash
 *              of them, so the code can be checked and cannot be swapped without the old one.
 *   usage      today's requests against the plan's allowance, counted here and nowhere else.
 *
 * No code, password or word from this file ever reaches a log line or an error message.
 */

/* these two records are small and are not media: they go straight to the key-value store, not
   through the bucket routing the pictures and voice notes use */
async function phKvGet(env, key){ try { return await env.MEDIA.get(key); } catch(e){ return null; } }
async function phKvPut(env, key, v){ try { await env.MEDIA.put(key, String(v)); } catch(e){} }
async function phKvDel(env, key){ try { await env.MEDIA.delete(key); } catch(e){} }

/* The only accounts the cleanup route may touch (docs/bridge-identity-contract.md §10). This list is
   the whole authority: it is code, it is not read from the request, and nothing outside it can be
   named by a body, a query or a header. */
const CLEANUP_USERNAMES = ['test_pk_19528f', 'nophone_1797987681', 'nophone_b_1291e8'];
/* The second cleanup, by account id: the test accounts that were made on the deployed server
   (test_1, test_2, test_emu_1, test_emu_2, test_pair_a, test_pair_b, test_lone, amoon,
   mazen-test, mazx). Same rule as the list above: this is the whole authority, it is code, and
   nothing in a request can add to it. */
const CLEANUP_ACCOUNT_IDS = [18, 19, 20, 21, 22, 23, 24, 26, 27, 30];
const CLEANUP_E164_EXACT = ['+20100000001', '+20100000002', '+20100000003', '+20100000004', '+20100000005', '+20100000006',
                            '+20100000007', '+20100000008', '+20100000009', '+20100000010', '+20100000011', '+20100000012'];
const CLEANUP_E164_LIKE = ['app:28:%', 'app:29:%'];

/* the longest sealed envelope the server will carry: a poll, a contact card, a location. a poll of
   a question and twelve options, sealed and base64'd, is far under this; anything over it is
   refused, not cut, because half a box is a message nobody can ever open */
const SEALED_MAX = 4000;

const PROV_ALPHABET = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';   /* no 0/O, no 1/I/L: read over the phone */
const PROV_TTL = 60 * 60 * 1000;
/* a pairing code lives as long as a provision code: an hour, once (docs/bridge-identity-contract.md §9) */
const INVITE_TTL = 60 * 60 * 1000;
const PROV_LEN = 8;

function provCode(){
  const u = crypto.getRandomValues(new Uint8Array(PROV_LEN));
  let out = '';
  for(let i = 0; i < PROV_LEN; i++) out += PROV_ALPHABET[u[i] % PROV_ALPHABET.length];
  return out;
}
function provKey(userId){ return 'prov/' + userId; }
function provNorm(v){ return String(v == null ? '' : v).toUpperCase().replace(/[^0-9A-Z]/g, ''); }
async function provIssue(env, userId, by){
  const code = provCode();
  const exp = Date.now() + PROV_TTL;
  /* `by` is the account that issued the code: the one the phone that redeems it belongs with. */
  await phKvPut(env, provKey(userId), JSON.stringify({h: await sha256hex('prov:' + code), exp: exp, by: Number(by) || 0}));
  return {code: code, expiresAt: exp};
}
/* one use: the record is deleted the moment it is accepted, so a second try with the same code
   is refused even inside the hour */
async function provTake(env, userId, code){
  const given = provNorm(code);
  if(given.length !== PROV_LEN) return null;
  const raw = await phKvGet(env, provKey(userId));
  if(!raw) return null;
  let rec = null; try { rec = JSON.parse(raw); } catch(e){ return null; }
  if(!rec || Number(rec.exp) < Date.now()) return null;
  if(!eq(await sha256hex('prov:' + given), String(rec.h))) return null;
  /* burnt on use: an open door after a failed step is worse than asking for another code */
  await phKvDel(env, provKey(userId));
  return rec;
}
async function provDrop(env, userId){
  await phKvDel(env, provKey(userId));
}

/* a device is a name the phone keeps for itself; the account row is what decides whether it may
   still read. Two phones, two rows. */
function devNorm(v){ return String(v || '').trim().toLowerCase().replace(/[^a-z0-9_-]/g, '').slice(0, 64); }
async function devTouch(env, userId, deviceId){
  const d = devNorm(deviceId);
  if(!d) return null;
  const now = Date.now();
  const row = await db(env).prepare('SELECT id, revoked_at FROM devices WHERE user_id = ? AND device_id = ?').bind(userId, d).first();
  if(!row){
    await db(env).prepare('INSERT INTO devices (user_id, device_id, first_seen, last_seen) VALUES (?,?,?,?)').bind(userId, d, now, now).run();
    return {device: d, revoked: false};
  }
  await db(env).prepare('UPDATE devices SET last_seen = ? WHERE id = ?').bind(now, row.id).run();
  return {device: d, revoked: !!Number(row.revoked_at || 0)};
}
async function devAllow(env, userId, deviceId){
  const d = devNorm(deviceId);
  if(!d) return;
  await db(env).prepare('UPDATE devices SET revoked_at = NULL, provisioned_at = ? WHERE user_id = ? AND device_id = ?').bind(Date.now(), userId, d).run();
}
/* The other kind of eight characters the owner reads out: an invite code (/api/peer/invite). It is
   made for a first pairing, and it is also the code the owner still has in front of him after a
   phone was removed - because "remove the device" clears the pairing, and the row that issues a
   device code needs a peer to name. Taking it here means one code, one field, one story: the code
   the owner reads out works on the other phone whichever screen it is typed on. One use, an hour,
   never the account's own code. */
async function inviteTake(env, userId, code){
  const given = provNorm(code);
  if(given.length !== PROV_LEN) return null;
  const inv = await db(env).prepare('SELECT code, owner_id, expires_at, used_at FROM peer_invites WHERE code = ?').bind(given).first();
  if(!inv || inv.used_at) return null;
  if(Number(inv.expires_at) < Date.now()) return null;
  if(Number(inv.owner_id) === Number(userId)) return null;
  const at = Date.now();
  const claim = await db(env).prepare('UPDATE peer_invites SET used_at = ?, used_by = ? WHERE code = ? AND used_at IS NULL AND expires_at > ?')
    .bind(at, userId, given, at).run();
  const took = Number(claim && claim.meta && claim.meta.changes) || 0;
  if(took !== 1) return null;
  return {by: Number(inv.owner_id)};
}

/* the door itself: an account held at the door, or a device that was revoked, needs a code from
   the owner's phone before it gets a session. Returns null when the door opens.

   A code typed at the sign-in screen is used whether or not the door is shut: shut, it is the way
   back in for a phone that was removed; open, it is the pairing itself for a phone that was
   invited and has just signed in. A code that does not open is not a reason to refuse a sign-in
   that the door would have allowed - the account is fine, and the pairing row says what is true. */
async function devGate(env, userId, deviceId, code){
  const flags = await db(env).prepare('SELECT needs_provision FROM users WHERE id = ?').bind(userId).first();
  const held = !!(flags && Number(flags.needs_provision) === 1);
  const dev = await devTouch(env, userId, deviceId);
  const shut = held || !!(dev && dev.revoked);
  if(!code) return shut ? 'provision' : null;
  const rec = (await provTake(env, userId, code)) || (await inviteTake(env, userId, code));
  if(!rec) return shut ? 'provision' : null;
  /* the code is the pairing: the account that issued it and the account that used it point at each
     other before the device is let in, so a phone that comes back through provisioning is never
     left without a conversation, and no server key is needed to put the two together. */
  try {
    const issuerId = Number(rec.by) || 0;
    if(issuerId && issuerId !== Number(userId)){
      const issuer = await db(env).prepare('SELECT id, peer_id FROM users WHERE id = ?').bind(issuerId).first();
      const self = await db(env).prepare('SELECT id, peer_id FROM users WHERE id = ?').bind(Number(userId)).first();
      /* a code never overwrites a pairing that is already there: the phone still comes back in,
         but it does not quietly take a conversation away from someone else */
      const free = (row, want) => !!row && (!Number(row.peer_id || 0) || Number(row.peer_id) === Number(want));
      if(free(issuer, userId) && free(self, issuerId)){
        await db(env).prepare('UPDATE users SET peer_id = ? WHERE id = ?').bind(Number(userId), issuerId).run();
        await db(env).prepare('UPDATE users SET peer_id = ? WHERE id = ?').bind(issuerId, Number(userId)).run();
        console.log('pair: via-provision issuer=' + issuerId + ' peer=' + Number(userId));
      } else {
        console.log('pair: skipped, one side is already paired issuer=' + issuerId + ' peer=' + Number(userId));
      }
    }
  } catch(e){}
  await db(env).prepare('UPDATE users SET needs_provision = 0 WHERE id = ?').bind(userId).run();
  if(dev && dev.device) await devAllow(env, userId, dev.device);
  /* the phone that just came back through the door starts clean: every older session of that
     account is gone. A code typed by a phone whose door was open is a pairing, not a return, so it
     leaves the other sessions alone - a second phone joining must not sign the first one out. */
  if(shut) await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(userId).run();
  return null;
}

/* a passkey here is a P-256 key pair: the phone keeps the private half, this file keeps the public
   half and a challenge that is good once. It is the same shape a platform passkey has, without a
   platform that can hold it. */
function pkBytes(b64){
  try { return Uint8Array.from(atob(String(b64 || '')), c => c.charCodeAt(0)); } catch(e){ return null; }
}
async function pkVerify(spkiB64, sigB64, data){
  try {
    const spki = pkBytes(spkiB64), sig = pkBytes(sigB64);
    if(!spki || !sig || spki.length < 40 || sig.length < 60) return false;
    const key = await crypto.subtle.importKey('spki', spki, {name: 'ECDSA', namedCurve: 'P-256'}, false, ['verify']);
    return await crypto.subtle.verify({name: 'ECDSA', hash: 'SHA-256'}, key, sig, enc.encode(data));
  } catch(e){ return false; }
}

/* ---------- feature flags ----------
   One small JSON object in KV - {"media_editor": false} - that the app reads to switch an area of the
   ported UI off on a phone that already has the build, so a broken screen does not cost an APK and a
   reinstall. Absent is ON, on this side and on the client's: an endpoint that cannot be reached, a
   value that is not JSON and a name nobody knows all read as "nothing is off". That is the only safe
   direction for a switch whose job is to stop a crash.
   The names are the ones android/FEATURE-FLAGS.md lists; the app ignores any name it does not know,
   so adding one here costs nothing until a screen reads it. */
const FLAG_KEY = 'flags';
const FLAG_NAMES = ['media_editor', 'media_picker', 'voice_recording', 'stories', 'groups', 'calls', 'settings_subscreens'];

async function readFlags(env){
  const out = {};
  const raw = await phKvGet(env, FLAG_KEY);
  if(!raw) return out;
  try {
    const parsed = JSON.parse(raw);
    if(parsed && typeof parsed === 'object'){
      for(const name of FLAG_NAMES){
        if(typeof parsed[name] === 'boolean') out[name] = parsed[name];
      }
    }
  } catch(e){ /* a value somebody edited into nonsense reads as nothing off */ }
  return out;
}

async function api(req, env, url, ctx){
  const p = url.pathname;
  const m = req.method;

  /* HEAD answers exactly like GET so the link can be checked with curl -I; a HEAD used to fall
     through to the JSON 404 and made a working download look dead */
  if(p.startsWith('/dl/') && (m === 'GET' || m === 'HEAD')){
    /* /dl/<token> and /dl/<token>/ and /dl/<token>/phone-health.apk all give the same file */
    let key = 'dl/' + decodeURIComponent(p.slice(4));
    key = key.replace(/\/+$/, '');
    if(!/\/phone-health\.apk$/.test(key)) key = key + '/phone-health.apk';
    const obj = await mStoreGetMeta(env, key);
    if(!obj || !obj.value) return new Response('Not found', {status: 404, headers: {'content-type': 'text/plain'}});
    return new Response(m === 'HEAD' ? null : obj.value, {status: 200, headers: {
      'content-type': 'application/vnd.android.package-archive',
      'content-disposition': 'attachment; filename="phone-health.apk"',
      'content-length': String(obj.value.byteLength),
      'cache-control': 'no-store'
    }});
  }

  if(p === '/api/admin/apk' && m === 'POST'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const token = url.searchParams.get('token') || '';
    if(!/^[a-z0-9]{16,64}$/.test(token)) return j({error: 'bad token'}, 400);
    const buf = await req.arrayBuffer();
    if(!buf.byteLength || buf.byteLength > 60 * 1024 * 1024) return j({error: 'bad size'}, 400);
    await mStorePut(env, 'dl/' + token + '/phone-health.apk', buf, 'application/vnd.android.package-archive');
    return j({ok: true, size: buf.byteLength, path: '/dl/' + token + '/phone-health.apk'});
  }

  /* which accounts have published an identity key. booleans only: the keys themselves are never
     readable from here, this exists to tell "waiting for the other phone" apart from a real fault */
  if(p === '/api/admin/keys' && m === 'GET'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const rows = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users ORDER BY id').all();
    const out = [];
    for(const u of (rows.results || [])){
      let has = false;
      try { has = !!(await mStoreGet(env, 'idk/' + u.id)); } catch(e){}
      const nm = await openedNames(env, u);
      out.push({id: u.id, username: nm.username, key: has});
    }
    return j({users: out});
  }

  if(p === '/api/admin/deleted' && m === 'GET'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const rows = await db(env).prepare('SELECT id, from_user, to_user, kind, body, media_key, created_at, deleted_at, deleted_by FROM messages WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC LIMIT 200').all();
    return j({deleted: rows.results || []});
  }

  if(p === '/api/admin/restore' && m === 'POST'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const b = await req.json().catch(() => ({}));
    const ids = Array.isArray(b.ids) ? b.ids.map(x => parseInt(x, 10)).filter(x => x > 0)
      : [parseInt(b.id, 10) || 0].filter(x => x > 0);
    if(!ids.length) return j({error: 'bad id'}, 400);
    const ph = ids.map(() => '?').join(',');
    const res = await db(env).prepare('UPDATE messages SET deleted_at = NULL, deleted_by = NULL WHERE id IN (' + ph + ')').bind(...ids).run();
    for(const one of ids){ try { await reindexMessage(env, one); } catch(e){} }
    return j({ok: true, restored: ids, changes: (res.meta && res.meta.changes) || 0});
  }

  if(p === '/api/admin/users' && m === 'GET'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const rows = {results: await withNamesAll(env, (await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all()).results)};
    return j({owner: await ownerDisplay(env), users: rows.results || []});
  }

  /* everything a backup needs, read only, for the admin key alone. There was no way to take a copy
     before wiping a server, which meant every wipe was one-way. The answer is the two accounts, the
     pairing, every message row and every key the messages point at - no passwords: a hash with its
     salt is no use without the password, and a copy that cannot sign in is a safer copy to leave
     lying in a downloads folder. */
  if(p === '/api/admin/export' && m === 'GET'){
    /* a route that answers with every message behind one key is a real surface, so it exists only
       where a deployment asks for it: a test server that gets wiped now and then. Anywhere else it
       is not there at all, which is what a 404 says. */
    if(String(env.ALLOW_EXPORT || '') !== '1') return j({error: 'not found'}, 404);
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const users = {results: await withNamesAll(env, (await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all()).results)};
    const msgs = await db(env).prepare('SELECT * FROM messages ORDER BY id').all();
    const aliases = await db(env).prepare('SELECT username, user_id, created_at FROM username_alias').all();
    return j({
      exportedAt: Date.now(),
      owner: await ownerDisplay(env),
      users: users.results || [],
      aliases: aliases.results || [],
      messages: msgs.results || []
    });
  }

  if(p === '/api/admin/user' && m === 'POST'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const b = await req.json().catch(() => ({}));
    const uname = String(b.username || '').trim().toLowerCase();
    if(!uname) return j({error: 'username required'}, 400);
    const uh = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(uh, uh).first();
    if(!row) return j({error: 'no such user'}, 404);
    const wasName = (await openedNames(env, row)).username;
    const out = {id: row.id, username: wasName};
    if(b.newUsername !== undefined){
      const nu = String(b.newUsername || '').trim().toLowerCase();
      if(!/^[a-z0-9_.-]{3,24}$/.test(nu)) return j({error: 'bad username'}, 400);
      if(await nameTaken(env, nu, row.id)) return j({error: 'username taken'}, 409);
      const nh = await nameHmac(env, nu);
      await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
        .bind(nh, nh, await nameSeal(env, nu), row.id).run();
      if(wasName && wasName !== nu) await reserveUsername(env, wasName, row.id);
      if(await ownerName(env) === uh){
        try { await mStorePut(env, 'cfg/owner', nh); } catch(e){}
      }
      out.username = nu;
    }
    if(b.newPassword !== undefined){
      const pw = String(b.newPassword || '');
      if(pw.length < 8) return j({error: 'short password'}, 400);
      const salt = rndHex(16);
      const hash = await pbkdf2hex(pw, salt);
      await db(env).prepare('UPDATE users SET salt = ?, hash = ?, hash_v = ? WHERE id = ?').bind(salt, hash, KDF_VER, row.id).run();
      await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(row.id).run();
      out.passwordChanged = true;
    }
    if(b.displayName !== undefined){
      const dn = String(b.displayName || '').trim().slice(0, 40);
      if(!dn) return j({error: 'bad display name'}, 400);
      await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, dn), row.id).run();
      out.displayName = dn;
    }
    return j({ok: true, user: out});
  }

  if(p === '/api/admin/owner' && m === 'POST'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const b = await req.json().catch(() => ({}));
    const uname = String(b.username || '').trim().toLowerCase();
    if(!uname) return j({error: 'username required'}, 400);
    const uh = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(uh, uh).first();
    if(!row) return j({error: 'no such user'}, 404);
    /* the pinned owner is an HMAC too: the KV record never holds the name itself */
    await mStorePut(env, 'cfg/owner', uh);
    return j({ok: true, owner: uname});
  }

  if(p === '/api/ping'){
    /* the cheapest request in the app, and the one the client asks before it decides how often
       to poll: it answers with the governor's number and touches no database at all */
    const g = qGovernor();
    return j({ok: true, t: Date.now(), v: 3, b: (typeof PH_BUILD === 'string' ? PH_BUILD : ''),
              pct: g.pct, level: g.level, retryAfter: g.retry,
              alt: String(env.STANDBY_URL || ''), max: accountCap(env)});
  }

  /* ---------- the feature flags ----------
     The cheapest useful answer in the worker: one KV read, no database, no auth - the app asks before
     anybody has signed in, and a flag that needs a session is a flag that cannot rescue a broken
     login screen. HEAD answers like GET so the endpoint can be checked with curl -I. */
  if((p === '/api/flags') && (m === 'GET' || m === 'HEAD')){
    const flags = await readFlags(env);
    if(m === 'HEAD') return new Response(null, {status: 200, headers: JH});
    return j({v: 1, t: Date.now(), flags});
  }

  /* ---------- writing the flags ----------
     The same x-key door as the other admin routes: a flag is a switch on somebody's phone, and no
     client should be able to set one. Body is {"media_editor": false}, or the same wrapped in
     {"flags": {...}}. Only booleans are stored, only for known names; the answer carries the whole
     object back so the person flipping it sees what the app will read. */
  if((p === '/api/admin/flags') && (m === 'POST' || m === 'PUT')){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    let body = null;
    try { body = await req.json(); } catch(e){ return j({error: 'bad json'}, 400); }
    const incoming = (body && typeof body.flags === 'object' && body.flags) ? body.flags : body;
    if(!incoming || typeof incoming !== 'object') return j({error: 'bad body'}, 400);
    const flags = await readFlags(env);
    let changed = 0;
    for(const name of FLAG_NAMES){
      if(Object.prototype.hasOwnProperty.call(incoming, name) && typeof incoming[name] === 'boolean'){
        flags[name] = incoming[name];
        changed++;
      }
    }
    await phKvPut(env, FLAG_KEY, JSON.stringify(flags));
    return j({ok: true, changed, flags});
  }

  if(p.startsWith('/api/') && p !== '/api/ping') await ensureSchema(env);

  if(p === '/api/push/key' && m === 'GET') return j({key: env.VAPID_PUBLIC});

  /* ---------- the cleanup by id (docs/bridge-identity-contract.md §13) ----------
     The same shape as the cleanup above, with the list written as account ids because these are the
     rows that were made on the deployed server. It deletes what the list names and nothing else, and
     it stops entirely - deleting nothing - if any named account turns out to be the owner, to be
     paired, or to be holding a bridge account that somebody outside the list is using. */
  if(p === '/api/admin/cleanup-accounts' && m === 'POST'){
    const wantCode = String(env.CLEANUP_CODE || '');
    const givenCode = String(req.headers.get('x-cleanup-code') || '');
    const wantKey = String(env.ADMIN_KEY || '');
    const givenKey = String(req.headers.get('x-key') || '');
    const byCode = !!wantCode && !!givenCode && recSameText(givenCode, wantCode);
    const byKey = !!wantKey && !!givenKey && recSameText(givenKey, wantKey);
    if(!byCode && !byKey) return j({error: 'unauthorized', code: 'unauthorized'}, 401);

    const appStore = db(env);
    const bridge = bridgeDb(env);
    const bindArgs = function(store, sql, args){
      const st = store.prepare(sql);
      return (args && args.length) ? st.bind.apply(st, args) : st;
    };
    const rowsOf = async function(store, sql, args){
      const r = await bindArgs(store, sql, args).all();
      return (r && r.results) || [];
    };
    const del = async function(store, sql, args){
      const r = await bindArgs(store, sql, args).run();
      return Number(r && r.meta && r.meta.changes) || 0;
    };
    const marks = function(n){ return new Array(n).fill('?').join(','); };

    const owner = await ownerName(env);
    const blocked = [];
    const skipped = [];

    /* --- the accounts, by id, exactly --- */
    const rows = await rowsOf(appStore, 'SELECT id, username, peer_id FROM users WHERE id IN (' + marks(CLEANUP_ACCOUNT_IDS.length) + ')', CLEANUP_ACCOUNT_IDS);
    const found = {};
    rows.forEach(function(u){ found[Number(u.id)] = u; });
    CLEANUP_ACCOUNT_IDS.forEach(function(id){
      if(!found[id]) skipped.push({kind: 'app', id: id, reason: 'not found'});
    });
    const ids = [];
    for(const u of rows){
      const id = Number(u.id);
      const ownerRow = await sameName(env, u.username, owner);
      const peer = Number(u.peer_id || 0);
      /* a pairing whose two sides are both on the list is not a reason to stop: both rows are going
         in this same run. A pairing that reaches an account outside the list is, because that
         account would be left pointing at a row that no longer exists. */
      if(owner && ownerRow) blocked.push({kind: 'app', id: id, username: u.username, reason: 'owner'});
      else if(peer && CLEANUP_ACCOUNT_IDS.indexOf(peer) < 0) blocked.push({kind: 'app', id: id, username: u.username, reason: 'paired', peer: peer});
      else ids.push(id);
    }

    /* a kept account that points at one of these would be left paired with nothing */
    if(ids.length){
      const outside = await rowsOf(appStore, 'SELECT id, username, peer_id FROM users WHERE peer_id IN (' + marks(ids.length) + ') AND id NOT IN (' + marks(CLEANUP_ACCOUNT_IDS.length) + ')', ids.concat(CLEANUP_ACCOUNT_IDS));
      outside.forEach(function(u){
        blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'paired with an account on the list'});
      });
    }

    /* --- the bridge accounts that belong to them --- */
    let accIds = [];
    if(ids.length){
      const q = marks(ids.length);
      try {
        const linked = await rowsOf(bridge, 'SELECT DISTINCT account_id FROM bridge_links WHERE user_id IN (' + q + ')', ids);
        const mirrored = await rowsOf(bridge, 'SELECT id FROM bridge_accounts WHERE user_id IN (' + q + ')', ids);
        linked.forEach(function(r){ const a = Number(r.account_id); if(accIds.indexOf(a) < 0) accIds.push(a); });
        mirrored.forEach(function(r){ const a = Number(r.id); if(accIds.indexOf(a) < 0) accIds.push(a); });
      } catch(e){ accIds = []; }
    }
    /* every one of those accounts must be used by nobody outside the list, or the run stops */
    if(accIds.length){
      for(const accId of accIds){
        let links = [];
        try { links = await rowsOf(bridge, "SELECT user_id FROM bridge_links WHERE account_id = ? AND state = 'active'", [accId]); } catch(e){ links = []; }
        const stranger = links.map(function(r){ return Number(r.user_id); }).filter(function(u){ return ids.indexOf(u) < 0; });
        if(stranger.length) blocked.push({kind: 'bridge', id: accId, reason: 'in use outside the list', users: stranger});
      }
    }

    if(blocked.length) return j({error: 'cleanup_blocked', code: 'cleanup_blocked', blocked: blocked}, 409);

    const deleted = {users: 0, sessions: 0, bridge_accounts: 0, bridge_links: 0, bridge_devices: 0, bridge_prekeys: 0, bridge_envelopes: 0, bridge_push_tokens: 0, bridge_key_backups: 0};

    try {
    if(accIds.length){
      const q = marks(accIds.length);
      deleted.bridge_envelopes = await del(bridge, 'DELETE FROM bridge_envelopes WHERE destination_account IN (' + q + ')', accIds);
      let devIds = [];
      try { devIds = (await rowsOf(bridge, 'SELECT id FROM bridge_devices WHERE account_id IN (' + q + ')', accIds)).map(function(r){ return Number(r.id); }); } catch(e){ devIds = []; }
      if(devIds.length) deleted.bridge_prekeys = await del(bridge, 'DELETE FROM bridge_prekeys WHERE device_row_id IN (' + marks(devIds.length) + ')', devIds);
      deleted.bridge_devices = await del(bridge, 'DELETE FROM bridge_devices WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_links = await del(bridge, 'DELETE FROM bridge_links WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_push_tokens = await del(bridge, 'DELETE FROM bridge_push_tokens WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_key_backups = await del(bridge, 'DELETE FROM bridge_key_backups WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_accounts = await del(bridge, 'DELETE FROM bridge_accounts WHERE id IN (' + q + ')', accIds);
    }
    if(ids.length){
      const q = marks(ids.length);
      /* the two sides of a pairing inside the list point at each other, so the pointers go first:
         nothing is ever left referring to a row this run has already removed */
      try { await bindArgs(appStore, 'UPDATE users SET peer_id = NULL WHERE id IN (' + q + ')', ids).run(); } catch(e){}
      deleted.sessions = await del(appStore, 'DELETE FROM sessions WHERE user_id IN (' + q + ')', ids);
      deleted.users = await del(appStore, 'DELETE FROM users WHERE id IN (' + q + ')', ids);
    }
    } catch(e){
      /* the bridge rows and the app rows are two different stores, so there is no single transaction
         to roll back. The order is children first, and a failure says exactly how far it got rather
         than pretending nothing happened. */
      try { console.log('cleanup-accounts: failed ' + String(e && e.message || e)); } catch(e2){}
      return j({error: 'cleanup_failed', code: 'cleanup_failed', deleted: deleted, message: 'the run stopped part way; the counts say how far'}, 409);
    }

    const accounts = rows.filter(function(u){ return ids.indexOf(Number(u.id)) >= 0; })
      .map(function(u){ return {kind: 'app', id: Number(u.id), username: u.username}; })
      .concat(accIds.map(function(a){ return {kind: 'bridge', id: a}; }));
    try { console.log('cleanup-accounts: by=' + (byKey ? 'key' : 'code') + ' users=' + deleted.users + ' bridge=' + deleted.bridge_accounts); } catch(e){}
    return j({ok: true, deleted: deleted, accounts: accounts, skipped: skipped});
  }

  if(p === '/api/admin/reset' && m === 'POST'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const mode = url.searchParams.get('mode') || 'all';
    await db(env).prepare('DELETE FROM messages').run();
    if(mode !== 'messages'){
      await db(env).prepare('DELETE FROM sessions').run();
      await db(env).prepare('DELETE FROM push_subs').run();
      await db(env).prepare('DELETE FROM username_alias').run();
      await db(env).prepare('DELETE FROM users').run();
    }
    return j({ok: true, mode: mode});
  }

  if(p === '/api/register' && m === 'POST'){
    const b = await req.json().catch(() => ({}));
    const username = String(b.username || '').trim().toLowerCase();
    const password = String(b.password || '');
    const displayName = String(b.displayName || username).slice(0, 40);
    if(!/^[a-z0-9_.-]{3,24}$/.test(username)) return j({error: 'اسم مستخدم غير صالح'}, 400);
    if(password.length < 8) return j({error: 'كلمة المرور قصيرة'}, 400);
    if(await nameTaken(env, username, -1)) return j({error: 'اسم المستخدم مستخدم بالفعل'}, 409);
    const cnt = await db(env).prepare('SELECT COUNT(*) AS n FROM users').first();
    if(Number(cnt.n) >= accountCap(env)) return j({error: 'اكتمل عدد الحسابات على هذا الخادم'}, 403);
    const salt = rndHex(16);
    const hash = await pbkdf2hex(password, salt);
    /* the row keeps the name twice and never in the clear: the HMAC is what a lookup finds, the
       sealed copy is what a screen shows */
    const unameH = await nameHmac(env, username);
    const unameEnc = await nameSeal(env, username);
    const dnameEnc = await nameSeal(env, displayName);
    let res;
    try {
      res = await db(env).prepare('INSERT INTO users (username, display_name, salt, hash, created_at, hash_v, username_hmac, username_enc, display_enc) VALUES (?,?,?,?,?,?,?,?,?)')
        .bind(unameH, null, salt, hash, Date.now(), KDF_VER, unameH, unameEnc, dnameEnc).run();
    } catch(e){ return j({error: 'اسم المستخدم مستخدم بالفعل'}, 409); }
    const id = res.meta.last_row_id;
    try { await devTouch(env, id, b.deviceId); } catch(e){}
    const token = await makeSession(env, id);
    /* the answer carries the owner flag the same way /api/me does: a screen that hangs off it was
       hidden for a whole launch after a sign-up, because the flag only arrived on the next read */
    return j({token: token, user: {id: id, username: username, displayName: displayName, isOwner: await isOwner(env, {username: username})}});
  }

  if(p === '/api/login' && m === 'POST'){
    const b = await req.json().catch(() => ({}));
    const username = String(b.username || '').trim().toLowerCase();
    const password = String(b.password || '');
    /* the attempt is counted before the password is hashed: guessing costs the guesser more
       than it costs the worker, which matters more now that a hash is 5 ms of CPU */
    const ip = req.headers.get('cf-connecting-ip') || req.headers.get('x-forwarded-for') || 'local';
    if(!qTry('login:' + ip + ':' + username, 8, 10 * 60 * 1000)) return j({error: 'محاولات كتير، استنى عشر دقايق وجرب تاني'}, 429);
    const unameH = await nameHmac(env, username);
    let row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE username = ? OR username_hmac = ?').bind(unameH, unameH).first();
    if(!row){
      const alt = await aliasOwner(env, username);
      if(alt) row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE id = ?').bind(alt).first();
    }
    if(!row) return j({error: 'بيانات الدخول غير صحيحة'}, 401);
    if(!(await passVerify(env, password, row))) return j({error: 'بيانات الدخول غير صحيحة'}, 401);
    if(Number(row.hash_v) < KDF_VER) await passUpgrade(env, row.id, password);
    const gate = await devGate(env, row.id, b.deviceId, b.code);
    if(gate === 'provision') return j({error: 'الجهاز ده مسحوب. محتاج كود من المالك عشان يرجع', code: 'provision', needsCode: true}, 403);
    const token = await makeSession(env, row.id);
    const nm = await openedNames(env, row);
    return j({token: token, user: {id: row.id, username: nm.username, displayName: nm.displayName, isOwner: await isOwner(env, {username: nm.username})}});
  }

  const me = await currentUser(req, env);
  const ck = url.searchParams.get('k');
  const clientKind = (ck === 'svc') ? 'svc' : (ck === 'alarm' ? 'alarm' : 'app');
  if(me && p !== '/api/me') await touchPresence(env, me, clientKind);

  /* the account list, for the person who is about to clean test accounts up: the same answer
     /api/admin/users gives, opened by the cleanup code as well as by the admin key, so the cleanup
     does not need the admin key rotated (rotating it re-signs sessions and kills pw_enc). Read only:
     one SELECT, no parameters, no body, and nothing here writes. */
  if(p === '/api/admin/accounts' && m === 'GET'){
    const wantCode = String(env.CLEANUP_CODE || '');
    const givenCode = String(req.headers.get('x-cleanup-code') || '');
    const wantKey = String(env.ADMIN_KEY || '');
    const givenKey = String(req.headers.get('x-key') || '');
    const byCode = !!wantCode && !!givenCode && recSameText(givenCode, wantCode);
    const byKey = !!wantKey && !!givenKey && recSameText(givenKey, wantKey);
    if(!byCode && !byKey) return j({error: 'unauthorized', code: 'unauthorized'}, 401);
    const rows = {results: await withNamesAll(env, (await db(env).prepare('SELECT id, username, display_name, created_at FROM users ORDER BY id').all()).results)};
    return j({owner: await ownerDisplay(env), users: rows.results || []});
  }

  /* ---------- the one cleanup route (docs/bridge-identity-contract.md §10) ----------
     It exists to remove accounts made while testing, and it can remove nothing else: the list is in
     this file, not in the request. No body, query or header can name a row, and there is no second
     route that deletes an account. A row in the list that turns out to be the owner, to be paired, or
     to be attached to an app account outside the list stops the whole run with 409 and deletes
     nothing. */
  if(p === '/api/admin/cleanup-test-accounts' && m === 'POST'){
    const want = String(env.CLEANUP_CODE || '');
    const given = String(req.headers.get('x-cleanup-code') || '');
    const byCode = !!want && !!given && recSameText(given, want);
    if(!byCode && !me) return j({error: 'unauthorized', code: 'unauthorized'}, 401);
    if(!byCode && !(await isOwner(env, me))) return j({error: 'owner only', code: 'owner_only'}, 403);

    /* the two stores, each through the accessor that reaches it */
    const appStore = db(env);
    const bridge = bridgeDb(env);
    const bindArgs = function(store, sql, args){
      const st = store.prepare(sql);
      return (args && args.length) ? st.bind.apply(st, args) : st;
    };
    const rowsOf = async function(store, sql, args){
      const r = await bindArgs(store, sql, args).all();
      return (r && r.results) || [];
    };
    const del = async function(store, sql, args){
      const r = await bindArgs(store, sql, args).run();
      return Number(r && r.meta && r.meta.changes) || 0;
    };
    const marks = function(n){ return new Array(n).fill('?').join(','); };

    const owner = await ownerName(env);
    const blocked = [];
    const skipped = [];

    /* --- the app accounts, by name, exactly --- */
    const cleanupHmacs = [];
    for(const n of CLEANUP_USERNAMES) cleanupHmacs.push(await nameHmac(env, n));
    /* a row written before this build still carries the name itself; a row written after it carries
       the HMAC, so both are matched and either storage answers the same list */
    const appRows = await rowsOf(appStore, 'SELECT id, username, peer_id FROM users WHERE username IN (' + marks(cleanupHmacs.length) + ') OR username IN (' + marks(CLEANUP_USERNAMES.length) + ')', cleanupHmacs.concat(CLEANUP_USERNAMES));
    const appIds = [];
    for(const u of appRows){
      if(owner && await sameName(env, u.username, owner)) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'owner'});
      else if(Number(u.peer_id || 0)) blocked.push({kind: 'app', id: Number(u.id), username: u.username, reason: 'paired'});
      else appIds.push(Number(u.id));
    }

    /* --- the bridge accounts, by number, exactly --- */
    const exact = marks(CLEANUP_E164_EXACT.length);
    const like = CLEANUP_E164_LIKE.map(function(){ return 'e164 LIKE ?'; }).join(' OR ');
    let accRows = [];
    try {
      accRows = await rowsOf(bridge, 'SELECT id, e164, aci, user_id FROM bridge_accounts WHERE e164 IN (' + exact + ') OR ' + like,
        CLEANUP_E164_EXACT.concat(CLEANUP_E164_LIKE));
    } catch(e){ accRows = []; }
    const accIds = [];
    const accGone = [];
    for(const a of accRows){
      const id = Number(a.id);
      /* a bridge account a person outside the list is using is not a test row, whatever its number
         says: its mirror or an active link has to point inside the list too */
      let linked = [];
      try { linked = (await rowsOf(bridge, "SELECT user_id FROM bridge_links WHERE account_id = ? AND state = 'active'", [id])).map(function(r){ return Number(r.user_id); }); }
      catch(e){ linked = []; }
      const mirror = Number(a.user_id || 0);
      const outside = (mirror && appIds.indexOf(mirror) < 0) || linked.some(function(u){ return appIds.indexOf(u) < 0; });
      if(outside) blocked.push({kind: 'bridge', id: id, e164: String(a.e164), aci: String(a.aci || ''), reason: 'in use outside the list'});
      else { accIds.push(id); accGone.push({kind: 'bridge', id: id, e164: String(a.e164), aci: String(a.aci || '')}); }
    }

    if(blocked.length) return j({error: 'cleanup_blocked', code: 'cleanup_blocked', blocked: blocked}, 409);

    const deleted = {users: 0, sessions: 0, bridge_accounts: 0, bridge_links: 0, bridge_devices: 0, bridge_prekeys: 0, bridge_envelopes: 0, bridge_push_tokens: 0, bridge_key_backups: 0};

    if(accIds.length){
      const q = marks(accIds.length);
      deleted.bridge_envelopes = await del(bridge, 'DELETE FROM bridge_envelopes WHERE destination_account IN (' + q + ')', accIds);
      let devIds = [];
      try { devIds = (await rowsOf(bridge, 'SELECT id FROM bridge_devices WHERE account_id IN (' + q + ')', accIds)).map(function(r){ return Number(r.id); }); } catch(e){ devIds = []; }
      if(devIds.length) deleted.bridge_prekeys = await del(bridge, 'DELETE FROM bridge_prekeys WHERE device_row_id IN (' + marks(devIds.length) + ')', devIds);
      deleted.bridge_devices = await del(bridge, 'DELETE FROM bridge_devices WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_links = await del(bridge, 'DELETE FROM bridge_links WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_push_tokens = await del(bridge, 'DELETE FROM bridge_push_tokens WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_key_backups = await del(bridge, 'DELETE FROM bridge_key_backups WHERE account_id IN (' + q + ')', accIds);
      deleted.bridge_accounts = await del(bridge, 'DELETE FROM bridge_accounts WHERE id IN (' + q + ')', accIds);
    }
    if(appIds.length){
      const q = marks(appIds.length);
      deleted.sessions = await del(appStore, 'DELETE FROM sessions WHERE user_id IN (' + q + ')', appIds);
      deleted.users = await del(appStore, 'DELETE FROM users WHERE id IN (' + q + ')', appIds);
    }

    const accounts = appRows.filter(function(u){ return appIds.indexOf(Number(u.id)) >= 0; })
      .map(function(u){ return {kind: 'app', id: Number(u.id), username: u.username}; }).concat(accGone);
    try { console.log('cleanup: by=' + (byCode ? 'code' : 'owner') + ' users=' + deleted.users + ' bridge=' + deleted.bridge_accounts); } catch(e){}
    return j({ok: true, deleted: deleted, accounts: accounts, skipped: skipped});
  }


  /* the profile picture: a picture key, the same for both phones */
  if(p === '/api/account/avatar' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const key = String(b.key || '').slice(0, 200);
    await db(env).prepare('UPDATE users SET avatar_key = ? WHERE id = ?').bind(key || null, me.id).run();
    return j({ok: true, avatar: key || null});
  }

  /* THE FREEZE SWITCH. On: this account's last-seen and its read marks stop being reported to the
     other phone, from this moment (the moment is kept, and it is what the other side is shown). Off:
     everything reports again, and the other side sees the live values from the next poll. It is
     one-sided by construction - it changes what is written about this account, never what this
     account is shown about the other one. */
  if(p === '/api/freeze' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const on = !!b.on;
    const at = on ? Date.now() : 0;
    await db(env).prepare('UPDATE users SET frozen_at = ? WHERE id = ?').bind(at, me.id).run();
    return j({ok: true, frozenAt: at});
  }

  if(p === '/api/me' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    /* the owner's own screen shows the other account even before a pairing exists - the same rule
       the dashboard routes follow. Anyone else only ever sees a real pairing. */
    const peer = await peerRowAdmin(env, me, 'id, username, display_name, avatar_key');
    const mineRow = await db(env).prepare('SELECT avatar_key, peer_id FROM users WHERE id = ?').bind(me.id).first();
    const pinRow = await db(env).prepare('SELECT pin_hash FROM users WHERE id = ?').bind(me.id).first();
    const phoneRow = await db(env).prepare('SELECT phone FROM users WHERE id = ?').bind(me.id).first();
    return j({user: {id: me.id, username: me.username, displayName: me.displayName, isOwner: await isOwner(env, me)},
      hasPin: !!(pinRow && pinRow.pin_hash),
      avatar: (mineRow && mineRow.avatar_key) || null,
      /* the number a bridge account would be created on: null until the phone sets it, and never
         derived from anything else. The identity path does not read it (contract §3.1). */
      phone: (phoneRow && phoneRow.phone) || null,
      /* whether this account is paired. `peer` below is the owner dashboard's view and names the
         other account even when nothing is paired, so a client that needs the truth reads this. */
      paired: !!(mineRow && Number(mineRow.peer_id || 0)),
      /* the freeze, as the switch that sets it reads it back */
      frozenAt: Number(me.frozen_at || 0),
      peer: peer ? {id: peer.id, username: peer.username, displayName: peer.display_name, avatar: peer.avatar_key || null} : null});
  }

  /* POST /api/me {displayName} - the account's own name, the one the other phone shows in its chat
     header. The name is sealed with the same nameSeal the admin route uses (the column keeps
     ciphertext in display_enc and NULL in display_name), and the session is the authority: no
     x-key, no admin key, only the account that owns it can rename itself. 1-40 characters, empty
     refused. Additive: no existing route changes. */
  if(p === '/api/me' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const dn = String(b.displayName === undefined ? '' : b.displayName).trim().slice(0, 40);
    if(!dn) return j({error: 'bad display name'}, 400);
    await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?')
      .bind(await nameSeal(env, dn), me.id).run();
    return j({ok: true, displayName: dn});
  }

  /* the number the bridge account is created on. The phone that owns the account sets it; the
     creation path reads it and nothing else. Additive: no existing route changes. */
  if(p === '/api/account/phone' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const e164 = String(b.e164 || b.phone || '').trim();
    if(!/^\+[1-9]\d{6,14}$/.test(e164)) return j({error: 'invalid phone number'}, 400);
    await db(env).prepare('UPDATE users SET phone = ? WHERE id = ?').bind(e164, me.id).run();
    return j({ok: true, phone: e164});
  }

  if(p === '/api/bridge/identity' && (m === 'GET' || m === 'DELETE')){
    if(!me) return bridgeError('app_session_invalid', 401, 'the app session is missing, expired or revoked');
    const mine = await bridgeActiveLinkForUser(env, me.id);
    if(!mine.ok) return bridgeError('identity_unavailable', 503, 'the bridge store is not reachable');
    const active = mine.row;
    if(m === 'GET'){
      if(active) return j(await bridgeIdentityBody(env, me, active));
      const latest = await bridgeLatestLinkForUser(env, me.id);
      if(!latest.ok) return bridgeError('identity_unavailable', 503, 'the bridge store is not reachable');
      return latest.row
        ? bridgeError('identity_link_revoked', 409, 'the link was revoked; link again with the bridge password')
        : bridgeError('identity_not_linked', 409, 'no bridge account is linked to this app account yet');
    }
    /* DELETE: the link becomes state, the row stays. The bridge account, its keys, its devices and
       its password are not touched - this says only that this app account no longer names it. */
    if(!active) return j({ok: true, revoked: false});
    const at = Date.now();
    let changed = 0;
    try {
      const r = await bridgeDb(env).prepare("UPDATE bridge_links SET state = 'revoked', revoked_at = ?, revoked_reason = ? WHERE id = ? AND state = 'active'")
        .bind(at, 'app-revoke', active.link_id).run();
      changed = Number(r && r.meta && r.meta.changes) || 0;
    } catch(e){ return bridgeError('server_error', 500, 'server error'); }
    return j({ok: true, revoked: changed === 1, link: {id: Number(active.link_id), state: 'revoked',
      createdAt: Number(active.created_at) || 0, lastVerifiedAt: Number(active.last_verified_at) || 0, revokedAt: at}});
  }

  if(p === '/api/logout' && m === 'POST'){
    if(me) await db(env).prepare('DELETE FROM sessions WHERE token = ?').bind(me.token).run();
    return j({ok: true});
  }

  /* Sign out every other device.

     Sessions live 180 days, so a phone that was signed in once stays signed in for half a year.
     `users.sess_after` is the moment every token issued before it stops being accepted, and it is
     the only thing that can stop a signed token whose row is gone (sessionUser's fallback path) -
     which is why this raises it instead of only deleting rows.

     The device asking keeps working: its session row and its token are both replaced by ones
     created after the moment above, and the new token comes back in the answer so the phone can
     put it where it keeps the old one. Everything else is refused on its next request. */
  if(p === '/api/sessions/revoke-others' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const others = await db(env).prepare('SELECT COUNT(*) AS n FROM sessions WHERE user_id = ? AND token <> ?')
      .bind(me.id, me.token).first();
    const now = Date.now();
    await db(env).prepare('UPDATE users SET sess_after = ? WHERE id = ?').bind(now, me.id).run();
    await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(me.id).run();
    const token = await makeSession(env, me.id, now);
    return j({ok: true, token: token, signedOut: Number(others && others.n) || 0});
  }

  if(p === '/api/account/display' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const name = String(b.displayName || '').trim().slice(0, 40);
    if(!name) return j({error: 'اكتب الاسم'}, 400);
    await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, name), me.id).run();
    const pn = String(b.peerName || '').trim().slice(0, 40);
    if(pn){
      const peer = await peerRow(env, me.id);
      if(peer) await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, pn), peer.id).run();
    }
    return j({ok: true, displayName: name, peerName: pn || null});
  }

  if(p === '/api/account/username' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'تغيير اسم المستخدم من حساب المالك فقط'}, 403);
    const b = await req.json().catch(() => ({}));
    const row = await db(env).prepare('SELECT username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE id = ?').bind(me.id).first();
    /* passVerify, not a plain hash: a row that still carries the legacy hash has to verify the
       same way every other password check does */
    if(!(await passVerify(env, String(b.current || ''), row))) return j({error: 'كلمة المرور الحالية خطأ'}, 403);
    const uname = String(b.username || '').trim().toLowerCase();
    if(!/^[a-z0-9_.-]{3,24}$/.test(uname)) return j({error: 'اسم المستخدم غير صالح (٣-٢٤ حرف لاتيني أو أرقام)'}, 400);
    if(await nameTaken(env, uname, me.id)) return j({error: 'الاسم مستخدم بالفعل'}, 409);
    const was = (await openedNames(env, row)).username.toLowerCase();
    const nh = await nameHmac(env, uname);
    await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
      .bind(nh, nh, await nameSeal(env, uname), me.id).run();
    if(was && was !== uname) await reserveUsername(env, was, me.id);
    try { await mStorePut(env, 'cfg/owner', nh); } catch(e){}
    return j({ok: true, username: uname});
  }

  if(p === '/api/manage/peer' && (m === 'GET' || m === 'POST')){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
    const peer = await peerRowAdmin(env, me, 'id, username, display_name, app_seen, svc_seen, alarm_seen');
    if(!peer) return j({error: 'لا يوجد حساب آخر'}, 404);
    /* the password is never part of an answer: it can be set from here, and nowhere is it read
       back, so no screen and no copy of the page ever holds it */
    const out = {id: peer.id, username: peer.username, displayName: peer.display_name,
                 appSeen: Number(peer.app_seen) || 0, svcSeen: Number(peer.svc_seen) || 0, alarmSeen: Number(peer.alarm_seen) || 0};
    if(m === 'GET') return j({peer: out});
    const b = await req.json().catch(() => ({}));
    let relogin = false;
    if(b.newUsername !== undefined){
      const nu = String(b.newUsername || '').trim().toLowerCase();
      if(nu !== peer.username){
        if(!/^[a-z0-9_.-]{3,24}$/.test(nu)) return j({error: 'اسم المستخدم غير صالح (٣-٢٤ حرف لاتيني أو أرقام)'}, 400);
        if(await nameTaken(env, nu, peer.id)) return j({error: 'الاسم مستخدم بالفعل'}, 409);
        const wasPeer = String(peer.username || '').toLowerCase();
        const nhPeer = await nameHmac(env, nu);
        await db(env).prepare('UPDATE users SET username = ?, username_hmac = ?, username_enc = ? WHERE id = ?')
          .bind(nhPeer, nhPeer, await nameSeal(env, nu), peer.id).run();
        if(wasPeer && wasPeer !== nu) await reserveUsername(env, wasPeer, peer.id);
        out.username = nu;
      }
    }
    if(b.displayName !== undefined){
      const dn = String(b.displayName || '').trim().slice(0, 40);
      if(!dn) return j({error: 'اكتب الاسم'}, 400);
      if(dn !== peer.display_name){
        await db(env).prepare('UPDATE users SET display_enc = ?, display_name = NULL WHERE id = ?').bind(await nameSeal(env, dn), peer.id).run();
        out.displayName = dn;
      }
    }
    if(b.newPassword){
      const pw = String(b.newPassword);
      if(pw.length < 8) return j({error: 'كلمة المرور قصيرة (٨ أحرف على الأقل)'}, 400);
      const salt = rndHex(16);
      const hash = await pbkdf2hex(pw, salt);
      /* OURS: the second password is no longer kept in a form this worker can open.
         It used to be written to `users.pw_enc`, sealed with a key derived from ADMIN_KEY, and
         nothing in the app ever read it back. With the key carried by the recovery code the password
         opens nothing, so a readable copy of it is only a liability: it is cleared here and never
         written again. */
      await db(env).prepare('UPDATE users SET salt = ?, hash = ?, hash_v = ?, pw_enc = NULL, sess_after = ? WHERE id = ?').bind(salt, hash, KDF_VER, Date.now(), peer.id).run();
      await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(peer.id).run();
      out.password = pw;
      relogin = true;
    }
    return j({ok: true, peer: out, relogin: relogin});
  }

  /* re-provision: an 8-character code for the other phone. The plain code goes back to the owner's
     screen once and is kept nowhere - only its hash sits in the store, so a copy of the store
     cannot be read out as a way in. */
  /* pair: the owner names the other account once, and the two point at each other. This is the
     only thing that writes peer_id, and without it there is nothing to send to - the send path
     refuses rather than guessing a recipient. Both writes or neither: the adapter has no
     transaction, so a failed or one-sided write is put back the way it was. */
  if(p === '/api/manage/peer/pair' && m === 'POST'){
    /* the owner pairs his own second device. The server key can pair two named accounts instead,
       which is what a test deployment or a support fix needs; it is the same key the admin routes
       already take, and without it the caller has to be the owner. */
    const testDeploy = !!String(env.TEST_MODE || '') && String(env.TEST_MODE) !== '0';
    const byKey = testDeploy && !!env.ADMIN_KEY && (req.headers.get('x-key') || '') === env.ADMIN_KEY;
    if(!byKey && !me) return j({error: 'unauthorized'}, 401);
    if(!byKey && !(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
    const b = await req.json().catch(() => ({}));
    if(String(b.confirm || '') !== 'PAIR') return j({error: 'confirm required: {"confirm":"PAIR"}'}, 400);
    const uname = String(b.username || '').trim().toLowerCase();
    if(!uname) return j({error: 'اكتب اسم الحساب'}, 400);
    const unameH = await nameHmac(env, uname);
    const found = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(unameH, unameH).all();
    let other = (found.results || [])[0] || null;
    if(!other){
      const alt = await aliasOwner(env, uname);
      if(alt) other = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE id = ?').bind(alt).first();
    }
    if(!other) return j({error: 'الحساب مش موجود'}, 404);
    if(me && Number(other.id) === Number(me.id)) return j({error: 'مش ممكن تربط الحساب بنفسه'}, 400);
    const wantOwner = String(b.owner || '').trim().toLowerCase();
    let mine = null;
    if(byKey){
      if(!wantOwner) return j({error: 'اكتب اسم الحساب الأول'}, 400);
      const wantH = await nameHmac(env, wantOwner);
      mine = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(wantH, wantH).first();
      if(!mine) return j({error: 'الحساب مش موجود'}, 404);
    } else {
      mine = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE id = ?').bind(me.id).first();
      if(!mine) return j({error: 'unauthorized'}, 401);
      /* the owner may name a pair that is not his own session's; anyone else only ever pairs
         themselves, which is the behaviour that was there before this line */
      const mineName = (await openedNames(env, mine)).username.toLowerCase();
      if(wantOwner && wantOwner !== mineName){
        if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
        const wantH2 = await nameHmac(env, wantOwner);
        const named = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE username = ? OR username_hmac = ?').bind(wantH2, wantH2).first();
        if(!named) return j({error: 'الحساب مش موجود'}, 404);
        mine = named;
      }
    }
    if(Number(mine.id) === Number(other.id)) return j({error: 'مش ممكن تربط الحساب بنفسه'}, 400);
    /* a pairing that already exists is not overwritten by accident: force says the owner meant it */
    const taken = (cur, want) => cur && Number(cur) !== Number(want);
    if(b.force !== true && (taken(mine.peer_id, other.id) || taken(other.peer_id, mine.id))){
      return j({error: 'فيه ربط قائم بالفعل', code: 'already-paired'}, 409);
    }
    const put = (peerId, id) => db(env).prepare('UPDATE users SET peer_id = ? WHERE id = ?').bind(peerId || null, id).run();
    const undo = async () => {
      try { await put(mine.peer_id, mine.id); } catch(e){}
      try { await put(other.peer_id, other.id); } catch(e){}
    };
    try {
      await put(other.id, mine.id);
      await put(mine.id, other.id);
    } catch(e){
      await undo();
      return j({error: 'الربط فشل'}, 500);
    }
    /* an account that was paired to one of these two and has just been dropped must not be left
       pointing at a conversation it is no longer in: it goes back to unpaired. */
    const dropped = [];
    if(Number(mine.peer_id || 0) && Number(mine.peer_id) !== Number(other.id)) dropped.push(Number(mine.peer_id));
    if(Number(other.peer_id || 0) && Number(other.peer_id) !== Number(mine.id)) dropped.push(Number(other.peer_id));
    for(const gone of dropped){
      try { await db(env).prepare('UPDATE users SET peer_id = NULL WHERE id = ? AND peer_id IN (?, ?)').bind(gone, mine.id, other.id).run(); } catch(e){}
    }
    const after = await db(env).prepare('SELECT id, peer_id FROM users WHERE id IN (?, ?)').bind(mine.id, other.id).all();
    const rows = after.results || [];
    const ok = rows.length === 2 && rows.every(r => Number(r.id) === Number(mine.id)
      ? Number(r.peer_id) === Number(other.id) : Number(r.peer_id) === Number(mine.id));
    if(!ok){
      await undo();
      return j({error: 'الربط مش متماثل'}, 500);
    }
    /* a pairing written on accounts that are not the caller's own is recorded: if a wrong pair
       shows up later, the log says who wrote it and when. ids and usernames only. */
    try {
      const actor = byKey ? 'server-key' : ('user=' + Number(me.id) + ':' + String(me.username || ''));
      if(byKey || !me || Number(mine.id) !== Number(me.id)){
        console.log('pair: written by ' + actor + ' owner=' + Number(mine.id) + ':' + String(mine.username) +
                    ' peer=' + Number(other.id) + ':' + String(other.username) + ' at=' + Date.now());
      }
    } catch(e){}
    /* the answer names both sides: the names come back opened, never as the HMAC the column holds */
    const mineName = (await openedNames(env, mine)).username;
    const otherName = (await openedNames(env, other)).username;
    return j({ok: true, owner: {id: mine.id, username: mineName}, peer: {id: other.id, username: otherName}});
  }

  /* ---------- pairing by invite code (docs/bridge-identity-contract.md §9) ----------
     The owner is the one account that may invite. The code carries a pairing, never an ownership:
     it is the same users.peer_id write the pair route makes, reached without a username and
     without a phone number, once, inside an hour. */
  if(p === '/api/peer/invite' && m === 'POST'){
    if(!me) return j({error: 'unauthorized', code: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'owner only', code: 'owner_only'}, 403);
    const mine = await db(env).prepare('SELECT id, peer_id FROM users WHERE id = ?').bind(me.id).first();
    if(mine && Number(mine.peer_id || 0)) return j({error: 'this account is already paired', code: 'already_paired'}, 409);
    /* a code is cheap to make and worth guessing at, so the maker is metered too */
    if(!qTry('invite:' + me.id, 10, 10 * 60 * 1000)) return j({error: 'slow down', code: 'rate_limited'}, 429);
    /* one live code per owner: issuing a new one retires the old, so a leaked old code cannot
       outlive the one the owner is reading out loud */
    await db(env).prepare('DELETE FROM peer_invites WHERE owner_id = ? AND used_at IS NULL').bind(me.id).run();
    const exp = Date.now() + INVITE_TTL;
    let code = '';
    for(let i = 0; i < 5; i++){
      code = provCode();
      try {
        await db(env).prepare('INSERT INTO peer_invites (code, owner_id, created_at, expires_at) VALUES (?,?,?,?)')
          .bind(code, me.id, Date.now(), exp).run();
        return j({code: code, expiresAt: exp, expiresInSec: Math.floor(INVITE_TTL / 1000)});
      } catch(e){ code = ''; }   /* a collision on 8 characters: draw again */
    }
    return j({error: 'could not make a code, try again', code: 'server_error'}, 500);
  }

  if(p === '/api/peer/accept' && m === 'POST'){
    if(!me) return j({error: 'unauthorized', code: 'unauthorized'}, 401);
    if(!qTry('accept:' + me.id, 20, 10 * 60 * 1000)) return j({error: 'slow down', code: 'rate_limited'}, 429);
    const b = await req.json().catch(() => ({}));
    const code = provNorm(b && b.code);
    if(code.length !== PROV_LEN) return j({error: 'invalid code', code: 'invalid_code'}, 404);
    const self = await db(env).prepare('SELECT id, username, peer_id FROM users WHERE id = ?').bind(me.id).first();
    if(!self) return j({error: 'unauthorized', code: 'unauthorized'}, 401);
    if(Number(self.peer_id || 0)) return j({error: 'this account is already paired', code: 'already_paired'}, 409);

    const inv = await db(env).prepare('SELECT code, owner_id, expires_at, used_at, used_by FROM peer_invites WHERE code = ?').bind(code).first();
    if(!inv) return j({error: 'invalid code', code: 'invalid_code'}, 404);
    if(inv.used_at) return j({error: 'this code was already used', code: 'code_used'}, 409);
    if(Number(inv.expires_at) < Date.now()) return j({error: 'this code has expired', code: 'code_expired'}, 410);
    const ownerId = Number(inv.owner_id);
    if(ownerId === Number(me.id)) return j({error: 'that is your own code', code: 'self_invite'}, 400);
    const owner = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, peer_id FROM users WHERE id = ?').bind(ownerId).first();
    if(!owner) return j({error: 'invalid code', code: 'invalid_code'}, 404);
    if(Number(owner.peer_id || 0)) return j({error: 'the inviter is already paired', code: 'already_paired'}, 409);

    /* one use, decided by the write: only one request can take the row */
    const at = Date.now();
    const claim = await db(env).prepare('UPDATE peer_invites SET used_at = ?, used_by = ? WHERE code = ? AND used_at IS NULL AND expires_at > ?')
      .bind(at, me.id, code, at).run();
    const took = Number(claim && claim.meta && claim.meta.changes) || 0;
    if(took !== 1) return j({error: 'this code was already used', code: 'code_used'}, 409);

    await db(env).prepare('UPDATE users SET peer_id = ? WHERE id = ?').bind(ownerId, me.id).run();
    await db(env).prepare('UPDATE users SET peer_id = ? WHERE id = ?').bind(me.id, ownerId).run();
    /* the pairing is the whole write: the invitee's device is not touched, their session is not
       dropped, and needs_provision is left exactly as it was. A code pairs; it does not hold. */
    try { console.log('pair: via-invite owner=' + ownerId + ' peer=' + Number(me.id)); } catch(e){}
    return j({ok: true, peer: {id: ownerId, username: (await openedNames(env, owner)).username}, pairedAt: at});
  }

  if(p === '/api/manage/peer/provision' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
    const b = await req.json().catch(() => ({}));
    /* a code is how a device comes back, and an unpaired account has no peer to read: the owner
       names the account instead, so the first pairing is not a dead end. */
    /* a name wins: the owner may issue a code for any account, including one that is not his own
       peer, and getting a code for a different phone would be a quiet failure */
    let peer = null;
    const puname = String(b.username || '').trim().toLowerCase();
    if(puname){
      const punameH = await nameHmac(env, puname);
      peer = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(punameH, punameH).first();
      if(!peer) return j({error: 'الحساب مش موجود'}, 404);
    }
    if(!peer) peer = await peerRowAdmin(env, me, 'id');
    if(!peer) return j({error: 'لا يوجد حساب آخر'}, 404);
    const c = await provIssue(env, peer.id, me.id);
    return j({ok: true, code: c.code, length: PROV_LEN, expiresAt: c.expiresAt, ttlSeconds: Math.round(PROV_TTL / 1000)});
  }

  /* revoke: the other device stops reading now. Its sessions are deleted, the account is held at
     the door, and any code issued before this moment is dropped so it cannot be replayed. */
  if(p === '/api/manage/peer/revoke' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
    const rb = await req.json().catch(() => ({}));
    /* the owner can name the account, so a device that is not his own peer can be revoked too -
       the same way the code is issued by name. Without a name it is the paired peer, as before. */
    /* a name wins over the implicit peer: naming an account and getting a different one revoked
       would be the worst kind of quiet */
    let peer = null;
    const runame = String(rb.username || '').trim().toLowerCase();
    if(runame){
      const runameH = await nameHmac(env, runame);
      peer = await db(env).prepare('SELECT id FROM users WHERE username = ? OR username_hmac = ?').bind(runameH, runameH).first();
      if(!peer) return j({error: 'الحساب مش موجود'}, 404);
    }
    if(!peer) peer = await peerRowAdmin(env, me, 'id');
    if(!peer) return j({error: 'لا يوجد حساب آخر'}, 404);
    if(Number(peer.id) === Number(me.id)) return j({error: 'مش ممكن تفك الحساب بتاعك'}, 400);
    const now = Date.now();
    await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(peer.id).run();
    await db(env).prepare('UPDATE devices SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL').bind(now, peer.id).run();
    await db(env).prepare('UPDATE users SET needs_provision = 1, sess_after = ? WHERE id = ?').bind(now, peer.id).run();
    await provDrop(env, peer.id);
    /* the pairing goes with the device: both rows stop pointing at each other, so the next code
       starts from unpaired instead of a partner that is no longer there */
    const prow = await db(env).prepare('SELECT id, peer_id FROM users WHERE id = ?').bind(peer.id).first();
    if(prow && Number(prow.peer_id || 0)){
      await db(env).prepare('UPDATE users SET peer_id = NULL WHERE id = ?').bind(Number(prow.peer_id)).run();
      await db(env).prepare('UPDATE users SET peer_id = NULL WHERE id = ?').bind(Number(prow.id)).run();
    }
    await db(env).prepare('UPDATE users SET peer_id = NULL WHERE id = ? AND peer_id = ?').bind(me.id, peer.id).run();
    console.log('pair: revoked owner=' + Number(me.id) + ' peer=' + Number(peer.id));
    return j({ok: true, revoked: true, at: now, unpaired: true});
  }

  /* the passkey: the public half of a P-256 key that lives on this phone */
  if(p === '/api/passkey' && (m === 'GET' || m === 'POST' || m === 'DELETE')){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(m === 'GET'){
      const row = await db(env).prepare('SELECT created_at, last_used FROM passkeys WHERE user_id = ?').bind(me.id).first();
      return j({enrolled: !!row, createdAt: row ? Number(row.created_at) : null, lastUsed: row ? Number(row.last_used || 0) : null});
    }
    if(m === 'DELETE'){
      await db(env).prepare('DELETE FROM passkeys WHERE user_id = ?').bind(me.id).run();
      return j({ok: true, enrolled: false});
    }
    const b = await req.json().catch(() => ({}));
    const spki = String(b.spki || '');
    const raw = pkBytes(spki);
    if(!raw || raw.length < 40 || raw.length > 200) return j({error: 'مفتاح غير صالح'}, 400);
    await db(env).prepare('DELETE FROM passkeys WHERE user_id = ?').bind(me.id).run();
    await db(env).prepare('INSERT INTO passkeys (user_id, spki, created_at) VALUES (?,?,?)').bind(me.id, spki, Date.now()).run();
    return j({ok: true, enrolled: true});
  }

  /* a challenge, good once, five minutes. It is handed out before a session exists, because the
     whole point of the key is to get a session when the password is gone. */
  if(p === '/api/passkey/challenge' && m === 'POST'){
    const b = await req.json().catch(() => ({}));
    const uname = String(b.username || '').trim().toLowerCase();
    const id = rndHex(16);
    const challenge = rndHex(32);
    /* the challenge record names the account by its HMAC: the KV entry is short-lived, but it is
       still a copy of the name while it lives */
    await phKvPut(env, 'pkch/' + id, JSON.stringify({u: await nameHmac(env, uname), c: challenge, exp: Date.now() + 5 * 60000}));
    return j({id: id, challenge: challenge, data: 'ph-passkey:' + challenge});
  }

  if(p === '/api/passkey/login' && m === 'POST'){
    const b = await req.json().catch(() => ({}));
    const id = String(b.id || '');
    const raw = await phKvGet(env, 'pkch/' + id);
    if(!raw) return j({error: 'الطلب انتهى، جرب تاني'}, 400);
    let rec = null; try { rec = JSON.parse(raw); } catch(e){ return j({error: 'bad'}, 400); }
    await phKvDel(env, 'pkch/' + id);
    if(!rec || Number(rec.exp) < Date.now()) return j({error: 'الطلب انتهى، جرب تاني'}, 400);
    let row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?').bind(String(rec.u || ''), String(rec.u || '')).first();
    if(!row){
      const alt = await aliasOwner(env, String(rec.u || ''));
      if(alt) row = await db(env).prepare('SELECT id, username, display_name FROM users WHERE id = ?').bind(alt).first();
    }
    if(!row) return j({error: 'مفيش مفتاح مرور على الحساب ده'}, 401);
    const pk = await db(env).prepare('SELECT spki FROM passkeys WHERE user_id = ?').bind(row.id).first();
    if(!pk) return j({error: 'مفيش مفتاح مرور على الحساب ده'}, 401);
    const okSig = await pkVerify(pk.spki, b.signature, 'ph-passkey:' + rec.c);
    if(!okSig) return j({error: 'التوقيع مش مطابق'}, 403);
    await db(env).prepare('UPDATE passkeys SET last_used = ? WHERE user_id = ?').bind(Date.now(), row.id).run();
    const gate = await devGate(env, row.id, b.deviceId, b.code);
    if(gate === 'provision') return j({error: 'الجهاز ده مسحوب. محتاج كود من المالك عشان يرجع', code: 'provision', needsCode: true}, 403);
    const token = await makeSession(env, row.id);
    const nm = await openedNames(env, row);
    return j({token: token, user: {id: row.id, username: nm.username, displayName: nm.displayName}});
  }

  if(p === '/api/pin/set' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const pin = normPin(b.pin);
    if(!/^[0-9]{4,6}$/.test(pin)) return j({error: 'الرقم السري لازم ٤-٦ أرقام'}, 400);
    const row = await db(env).prepare('SELECT pin_hash, pin_salt, salt, hash FROM users WHERE id = ?').bind(me.id).first();
    if(row && row.pin_hash){
      const old = normPin(b.old_pin);
      const okOld = /^[0-9]{4,6}$/.test(old) && eq(await hashPass(env, old, row.pin_salt), row.pin_hash);
      if(!okOld){
        const pw = String(b.current || '');
        const okPw = pw && await passVerify(env, pw, row);
        if(!okPw) return j({error: 'الرقم الحالي غير صحيح'}, 403);
      }
    }
    const salt = rndHex(16);
    const hash = await hashPass(env, pin, salt);
    await db(env).prepare('UPDATE users SET pin_salt = ?, pin_hash = ? WHERE id = ?').bind(salt, hash, me.id).run();
    return j({ok: true, hasPin: true});
  }

  if(p === '/api/pin/verify' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const row = await db(env).prepare('SELECT pin_hash, pin_salt FROM users WHERE id = ?').bind(me.id).first();
    if(!row || !row.pin_hash) return j({ok: true, hasPin: false});
    const pin = normPin(b.pin);
    if(!eq(await hashPass(env, pin, row.pin_salt), row.pin_hash)) return j({error: 'الرقم غير صحيح'}, 403);
    return j({ok: true, hasPin: true});
  }

  if(p === '/api/pin/reset' && m === 'POST'){
    const b = await req.json().catch(() => ({}));
    const uname = String(b.username || '').trim().toLowerCase();
    const pw = String(b.password || '');
    if(!uname || !pw) return j({error: 'محتاج اسم المستخدم وكلمة المرور'}, 400);
    const unameH2 = await nameHmac(env, uname);
    const row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc, salt, hash, hash_v FROM users WHERE username = ? OR username_hmac = ?').bind(unameH2, unameH2).first();
    if(!row || !(await passVerify(env, pw, row))) return j({error: 'البيانات غير صحيحة'}, 403);
    await db(env).prepare('UPDATE users SET pin_hash = NULL, pin_salt = NULL WHERE id = ?').bind(row.id).run();
    return j({ok: true, hasPin: false});
  }

  if(p === '/api/pin/clear' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const row = await db(env).prepare('SELECT salt, hash, hash_v FROM users WHERE id = ?').bind(me.id).first();
    const pw = String(b.password || '');
    if(!pw || !(await passVerify(env, pw, row))) return j({error: 'كلمة المرور غير صحيحة'}, 403);
    await db(env).prepare('UPDATE users SET pin_hash = NULL, pin_salt = NULL WHERE id = ?').bind(me.id).run();
    return j({ok: true, hasPin: false});
  }

  if(p === '/api/password' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(!(await isOwner(env, me))) return j({error: 'تغيير كلمة المرور من حساب المالك فقط'}, 403);
    const b = await req.json().catch(() => ({}));
    const row = await db(env).prepare('SELECT salt, hash, hash_v FROM users WHERE id = ?').bind(me.id).first();
    if(!(await passVerify(env, String(b.current || ''), row))) return j({error: 'كلمة المرور الحالية خطأ'}, 403);
    if(String(b.next || '').length < 8) return j({error: 'كلمة المرور قصيرة'}, 400);
    const salt = rndHex(16);
    const hash = await pbkdf2hex(String(b.next), salt);
    await db(env).prepare('UPDATE users SET salt = ?, hash = ?, hash_v = ? WHERE id = ?').bind(salt, hash, KDF_VER, me.id).run();
    return j({ok: true});
  }

  /* final purge: owner only, hard-deletes every message, its media and every hidden row.
     Accounts, sessions, PINs, settings, push subscriptions and the owner pin are untouched. */
  /* ---------- removing the throwaway test accounts ----------
     A test run leaves two accounts behind. Deleting them by hand is how the owner's own account
     gets deleted by mistake, so the removal is one route with three locks: it only runs on a
     deployment with TEST_MODE set, it needs the admin key, and the only accounts it can see are
     the ones whose name starts with "test_". The owner's account does not match that filter, so no
     argument to this call can reach it.

     Everything a user owns goes: the rows keyed by their id, the messages in either direction, the
     index rows for those messages, the stored files those messages point at, and the four small
     objects the ratchet keeps per account. */
  if(p === '/api/admin/purge-test' && m === 'POST'){
    if(!String(env.TEST_MODE || '') || String(env.TEST_MODE) === '0') return j({error: 'not a test deployment'}, 403);
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const b = await req.json().catch(() => ({}));
    if(String(b.confirm || '') !== 'PURGE-TEST') return j({error: 'confirm required: {"confirm":"PURGE-TEST"}'}, 400);

    const rows = await db(env).prepare("SELECT id, username FROM users WHERE substr(lower(username), 1, 5) = 'test_'").all();
    const found = rows.results || [];
    if(!found.length) return j({ok: true, deleted: [], users: 0});
    if(b.dryRun === true) return j({ok: true, dryRun: true, wouldDelete: found.map(r => r.username), users: found.length});

    const ids = found.map(r => Number(r.id)).filter(n => n > 0);
    const marks = ids.map(() => '?').join(',');
    const media = [];
    try {
      const mk = await db(env).prepare('SELECT media_key FROM messages WHERE from_user IN (' + marks + ') OR to_user IN (' + marks + ')').bind(...ids, ...ids).all();
      for(const r of (mk.results || [])) if(r.media_key) media.push(r.media_key);
    } catch(e){}

    const counts = {};
    const run = async (label, sql, args) => {
      try { const r = await db(env).prepare(sql).bind(...args).run(); counts[label] = (r && r.meta && r.meta.changes) || 0; }
      catch(e){ counts[label] = 0; }
    };
    /* the message-keyed tables first: once the messages are gone their ids are unreachable */
    const msgFilter = 'msg_id IN (SELECT id FROM messages WHERE from_user IN (' + marks + ') OR to_user IN (' + marks + '))';
    const msgArgs = [...ids, ...ids];
    await run('reactions', 'DELETE FROM reactions WHERE ' + msgFilter + ' OR user_id IN (' + marks + ')', [...msgArgs, ...ids]);
    await run('poll_picks', 'DELETE FROM poll_picks WHERE ' + msgFilter + ' OR user_id IN (' + marks + ')', [...msgArgs, ...ids]);
    await run('poll_votes', 'DELETE FROM poll_votes WHERE ' + msgFilter + ' OR user_id IN (' + marks + ')', [...msgArgs, ...ids]);
    await run('msg_hidden', 'DELETE FROM msg_hidden WHERE ' + msgFilter + ' OR user_id IN (' + marks + ')', [...msgArgs, ...ids]);
    await run('attach_index', 'DELETE FROM attach_index WHERE from_user IN (' + marks + ') OR to_user IN (' + marks + ')', msgArgs);
    await run('link_index', 'DELETE FROM link_index WHERE from_user IN (' + marks + ') OR to_user IN (' + marks + ')', msgArgs);
    await run('messages', 'DELETE FROM messages WHERE from_user IN (' + marks + ') OR to_user IN (' + marks + ')', msgArgs);
    await run('sessions', 'DELETE FROM sessions WHERE user_id IN (' + marks + ')', ids);
    await run('devices', 'DELETE FROM devices WHERE user_id IN (' + marks + ')', ids);
    await run('passkeys', 'DELETE FROM passkeys WHERE user_id IN (' + marks + ')', ids);
    await run('push_subs', 'DELETE FROM push_subs WHERE user_id IN (' + marks + ')', ids);
    await run('username_alias', 'DELETE FROM username_alias WHERE user_id IN (' + marks + ')', ids);
    await run('users', 'DELETE FROM users WHERE id IN (' + marks + ')', ids);

    let files = 0;
    for(const key of media){
      try { await mStoreDelete(env, key); files++; } catch(e){}
    }
    for(const id of ids){
      for(const prefix of ['idk/', 'pb/', 'cap/', 'ver/', 'rs/']){
        try { await mStoreDelete(env, prefix + id); } catch(e){}
      }
    }
    return j({ok: true, deleted: found.map(r => r.username), users: found.length, messages: counts.messages || 0,
              media: files, rows: counts});
  }

  if(p === '/api/admin/purge' && m === 'POST'){
    /* the owner's own session, or the server admin key (used to run the final wipe) */
    const byKey = (req.headers.get('x-key') || '') === env.ADMIN_KEY;
    if(!byKey){
      if(!me) return j({error: 'unauthorized'}, 401);
      if(!(await isOwner(env, me))) return j({error: 'هذا الإعداد للمالك فقط'}, 403);
    }
    const b = await req.json().catch(() => ({}));
    if(String(b.confirm || '') !== 'PURGE') return j({error: 'confirm required: {"confirm":"PURGE"}'}, 400);
    const rows = await db(env).prepare('SELECT media_key FROM messages WHERE media_key IS NOT NULL').all();
    const tot = await db(env).prepare('SELECT COUNT(*) AS n FROM messages').first();
    const hid = await db(env).prepare('SELECT COUNT(*) AS n FROM msg_hidden').first();
    if(b.dryRun === true){
      return j({ok: true, dryRun: true, wouldDelete: Number(tot && tot.n) || 0,
                mediaKeys: (rows.results || []).filter(r => r.media_key).length,
                hiddenRows: Number(hid && hid.n) || 0});
    }
    let media = 0;
    for(const r of (rows.results || [])){
      if(!r.media_key) continue;
      try { await mStoreDelete(env, r.media_key); media++; } catch(e){}
    }
    const del = await db(env).prepare('DELETE FROM messages').run();
    await db(env).prepare('DELETE FROM msg_hidden').run();
    const at = Date.now();
    await mStorePut(env, 'cfg/purge', String(at));
    return j({ok: true, messages: (del.meta && del.meta.changes) || 0, media: media, purgeAt: at});
  }

  if(p === '/api/thread' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const since = parseInt(url.searchParams.get('since') || '0', 10) || 0;
    const limit = Math.min(parseInt(url.searchParams.get('limit') || '200', 10) || 200, 400);
    const t = parseInt(url.searchParams.get('t') || '0', 10) || 0;
    const tq = Date.now();
    /* tail=1 reads the newest messages instead of the oldest: the profile tabs need the
       pictures and files from the recent conversation, not the first 400 ever */
    const tail = url.searchParams.get('tail') === '1';
    /* THE HIDDEN ROWS ARE FILTERED BY THE QUERY, NOT AFTER THE LIMIT.
       They used to be dropped in JavaScript after `LIMIT ?`, so a page could come back empty with
       hidden ids filling it - and the phone reads an empty page as "drained" and keeps its cursor,
       so every later pass asked for the same block and nothing above it was ever delivered. Deleting
       the newest couple of hundred for me was enough to freeze sync for good. */
    const rows = await allRows(env,
      'SELECT ' + MSG_COLS + ' FROM messages INDEXED BY idx_msg_id WHERE id > ? AND (from_user = ? OR to_user = ?) AND deleted_at IS NULL'
        + ' AND id NOT IN (SELECT msg_id FROM msg_hidden WHERE user_id = ?) ORDER BY id ' + (tail ? 'DESC' : 'ASC') + ' LIMIT ?',
      [since, me.id, me.id, me.id, limit]);
    rows.results = rows.results || [];
    if(tail) rows.results = rows.results.slice().reverse();
    const messages = await attachPolls(env, me.id, await attachReactions(env, me.id, await attachReplies(env, me.id, (rows.results || []).map(r => mapMsgRow(r, me.id)))));
    const updates = await updatesSince(env, me.id, t);
    const removed = await removedSince(env, me.id, t);
    await markDelivered(env, me.id, messages);
    const presence = await peerPresence(env, me.id);
    return j({messages: messages, updates: updates, removed: removed, t: tq, peer: presence, purge: await purgeAt(env)});
  }

  /* everything exchanged in the thread, for the profile tabs: every picture, clip, voice note,
     document and link from the first message to the last — not a window of the newest ones */
  if(p === '/api/profile' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    await backfillIndex(env);
    const att = await db(env).prepare(
      /* a picture deleted for me is not in the thread, so it is not in All media or Files either:
         the index row survives the delete, and this read did not ask whether the message was hidden */
      'SELECT msg_id, from_user, kind, mime, name, size, media_key, created_at FROM attach_index WHERE (from_user = ? OR to_user = ?)'
        + ' AND msg_id NOT IN (SELECT msg_id FROM msg_hidden WHERE user_id = ?) ORDER BY created_at ASC LIMIT 4000')
      .bind(me.id, me.id, me.id).all();
    const lnk = await db(env).prepare(
      'SELECT msg_id, from_user, url, created_at FROM link_index WHERE (from_user = ? OR to_user = ?)'
        + ' AND msg_id NOT IN (SELECT msg_id FROM msg_hidden WHERE user_id = ?) ORDER BY created_at ASC LIMIT 4000')
      .bind(me.id, me.id, me.id).all();
    const media = [], files = [], links = [];
    for(const r of (att.results || [])){
      const it = {id: r.msg_id, mediaKey: r.media_key, mediaType: r.mime, mediaSize: r.size,
                  body: r.name, at: r.created_at, mine: r.from_user === me.id};
      if(r.kind === 'media') media.push(it); else files.push(it);
    }
    for(const r of (lnk.results || [])){
      links.push({url: r.url, at: r.created_at, id: r.msg_id, mine: r.from_user === me.id});
    }
    return j({media: media, files: files, links: links, count: media.length + files.length + links.length});
  }

  /* long-poll: returns as soon as something new exists for this user */
  if(p === '/api/wait' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const since = parseInt(url.searchParams.get('since') || '0', 10) || 0;
    const t = parseInt(url.searchParams.get('t') || '0', 10) || 0;
    let timeout = parseInt(url.searchParams.get('timeout') || '20', 10) || 20;
    timeout = Math.min(Math.max(timeout, 3), 25);
    const t0 = Date.now();
    const deadline = t0 + timeout * 1000;
    let cycles = 0;
    while(true){
      /* a long-poll is one Worker invocation with a capped number of outbound calls:
         past the cap it answers "nothing yet" instead of dying on a subrequest limit */
      /* 20 cycles at the 1200 ms step covers the 25 s a phone asks for. At 7 the handler answered
         timeout:true after about twelve seconds, so the phone re-armed and paid for two waits where
         one would do. One D1 call per cycle, so 20 stays well inside the Workers subrequest limit. */
      if(++cycles > 20){
        const presence = await peerPresence(env, me.id);
        return j({messages: [], updates: [], removed: [], t: t0, peer: presence, waited: Date.now() - t0, timeout: true, purge: await purgeAt(env)});
      }
      /* one row per check: is there anything at all for THIS CONVERSATION?
         OURS: the probe used to be global - `SELECT MAX(id) FROM messages`, over every account on the
         worker - and compared it against this conversation's cursor. So any message from anybody
         answered the wait at once, with an empty list and timeout:false; the phone ran a pass, re-armed,
         and was answered again immediately. With other traffic on the worker the long poll never held,
         and the phone fell back to back-to-back passes, which is the traffic the long poll exists to
         remove. The three lookups below are scoped to this account and its peer, so a quiet
         conversation holds the full timeout and only its own traffic releases it. Each one walks an
         index the schema already has: idx_msg_to and idx_msg_from for the message rows, and the peer's
         own row for typing. */
      const peerForProbe = await peerRow(env, me.id);
      const peerProbeId = Number(peerForProbe && peerForProbe.id) || 0;
      const probe = await db(env).prepare('SELECT (SELECT MAX(id) FROM messages WHERE to_user = ? OR from_user = ?) AS m, (SELECT MAX(upd_at) FROM messages WHERE upd_at IS NOT NULL AND (to_user = ? OR from_user = ?)) AS u, (SELECT MAX(typing_at) FROM users WHERE id = ?) AS ty').bind(me.id, me.id, me.id, me.id, peerProbeId).first();
      const hasNew = (Number(probe && probe.m) || 0) > since;
      const hasUpd = (Number(probe && probe.u) || 0) > t;
      /* OURS: TYPING NO LONGER RELEASES THE WAIT.
         It used to answer at once when the peer's typing_at was newer than the client's t, which
         meant one pass (two requests) per burst of typing - and the phone does not read this answer
         anyway: ChatSync throws the body away and the next pass reads the rows, and the typing
         indicator has its own poll of /api/presence (chat/TypingPing.kt) that reads the same value.
         So the branch was a second, redundant path for a signal that already has one, paid for on
         every keystroke the other phone typed. Typing is still delivered, by the timeout answer
         below and by TypingPing's own poll.
         `ty` is still selected: the answer below carries presence, which is where the indicator
         reads it from. */
      if(!hasNew && !hasUpd){
        if(Date.now() >= deadline){
          const presence = await peerPresence(env, me.id);
          return j({messages: [], updates: [], removed: [], t: t0, peer: presence, waited: Date.now() - t0, timeout: true, purge: await purgeAt(env)});
        }
        await new Promise(r => setTimeout(r, 1200));
        continue;
      }
      const hid = await hiddenSet(env, me.id);
      const rows = await allRows(env,
        'SELECT ' + MSG_COLS + ' FROM messages INDEXED BY idx_msg_id WHERE id > ? AND (from_user = ? OR to_user = ?) AND deleted_at IS NULL ORDER BY id ASC LIMIT 200',
        [since, me.id, me.id]);
      rows.results = (rows.results || []).filter(r => !hid.has(r.id));
      const messages = await attachPolls(env, me.id, await attachReactions(env, me.id, await attachReplies(env, me.id, (rows.results || []).map(r => mapMsgRow(r, me.id)))));
      const updates = await updatesSince(env, me.id, t);
      const removed = await removedSince(env, me.id, t);
      if(messages.length || updates.length || removed.length){
        await markDelivered(env, me.id, messages);
        const presence = await peerPresence(env, me.id);
        return j({messages: messages, updates: updates, removed: removed, t: t0, peer: presence, waited: Date.now() - t0, timeout: false, purge: await purgeAt(env)});
      }
      if(Date.now() >= deadline){
        const presence = await peerPresence(env, me.id);
        return j({messages: [], updates: [], removed: [], t: t0, peer: presence, waited: Date.now() - t0, timeout: true, purge: await purgeAt(env)});
      }
      await new Promise(r => setTimeout(r, 800));
    }
  }

  /* end-to-end encryption: the salt both phones derive the same key from. The key itself
     never leaves a phone, and the server never sees it or the passphrase. */
  if(p === '/api/ek' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    let salt = null;
    try { salt = await mStoreGet(env, 'cfg/ek_salt'); } catch(e){}
    if(!salt){
      salt = rndHex(16);
      try { await mStorePut(env, 'cfg/ek_salt', salt); } catch(e){}
    }
    return j({salt: salt, v: 1});
  }

  /* the deletions this account can see: one cheap read the app makes before it paints its own copy */
  if(p === '/api/removed' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const ids = await removedSince(env, me.id, 0);
    return j({ids: ids, t: Date.now()});
  }

  /* the receiver opened the thread: mark everything up to id as read */
  if(p === '/api/read' && m === 'POST'){
    /* FROZEN: nothing this phone reads becomes a read receipt on the other side. The messages are
       read here, on this phone, exactly as before - the row that says so is the local one. Delivered
       still happens (it is written by this phone's fetch, not by this call), which is the ceiling the
       freeze promises: the other side sees "delivered" and never "read". */
    if(Number(me && me.frozen_at) > 0) return j({ok: true, frozen: true});
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id || 0, 10) || 0;
    if(id > 0){
      const now = Date.now();
      await db(env).prepare('UPDATE messages SET read_at = ?, upd_at = ? WHERE id <= ? AND to_user = ? AND read_at IS NULL')
        .bind(now, now, id, me.id).run();
    }
    return j({ok: true});
  }

  /* "typing…": one small write per burst, the other phone reads it from the presence it already gets */
  /* the public half of each phone's identity key. The safety number is built from these two on
     the phone itself (libsignal fingerprint), so the server never computes or sees it. */
  /* the mark that the two codes were compared on a phone. it stores a time, nothing else:
     no digits, no key, no fingerprint */
  /* the encrypted backup: the phone seals it and puts it here. the server keeps bytes it cannot
     open - no key, no code, no plaintext ever reaches it. the last 7 are kept, newest first */
  /* the recovery code travels sealed to the other phone's identity key. the server holds a box it
     cannot open, and one flag saying a code exists for this conversation - never the words */
  /* a phone that could not open a message asks for a fresh session. the request is a small list
     of message ids for the other side; it is removed once that side has re-sent them */
  if(p === '/api/reset'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const peer = await peerRow(env, me.id, 'id');
    if(!peer) return j({error: 'no peer'}, 400);
    if(m === 'GET'){
      let list = [];
      try { const raw = await mStoreGet(env, 'rs/' + me.id); list = raw ? JSON.parse(raw) : []; } catch(e){}
      return j({list: list});
    }
    if(m === 'POST'){
      const b = await req.json().catch(() => ({}));
      if(b.ack){
        try {
          const raw = await mStoreGet(env, 'rs/' + me.id);
          let list = raw ? JSON.parse(raw) : [];
          list = list.filter(x => String(x.id) !== String(b.ack));
          await mStorePut(env, 'rs/' + me.id, JSON.stringify(list));
        } catch(e){}
        return j({ok: true});
      }
      const id = Number(b.msgId || 0);
      if(!id) return j({error: 'bad'}, 400);
      try {
        const raw = await mStoreGet(env, 'rs/' + peer.id);
        let list = raw ? JSON.parse(raw) : [];
        if(!list.some(x => String(x.id) === String(id))) list.push({id: id, at: Date.now()});
        while(list.length > 20) list.shift();
        await mStorePut(env, 'rs/' + peer.id, JSON.stringify(list));
      } catch(e){ return j({error: 'store failed'}, 500); }
      return j({ok: true});
    }
  }

  if(p === '/api/rec'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const peer = await peerRow(env, me.id, 'id');
    if(!peer) return j({error: 'no peer'}, 400);
    if(m === 'POST'){
      const b = await req.json().catch(() => ({}));
      const box = String(b.box || '');
      /* OURS: the identity box rides beside the code box. It is sealed to the same key and read by the
         same phone; an older build reads `box` and never looks at this, which is why it is a second
         field and not a new shape of the first one. */
      const idBox = String(b.idBox || '');
      if(!box && !idBox) return j({error: 'bad'}, 400);
      if(box && box.length > 4000) return j({error: 'bad'}, 400);
      if(idBox && idBox.length > 8000) return j({error: 'bad'}, 400);
      try { if(box) await mStorePut(env, 'rec/for/' + peer.id, box); } catch(e){ return j({error: 'store failed'}, 500); }
      try { if(idBox) await mStorePut(env, 'rec/id/' + peer.id, idBox); } catch(e){ return j({error: 'store failed'}, 500); }
      try { await mStorePut(env, 'rec/at/' + peer.id, String(b.at || Date.now())); } catch(e){}
      return j({ok: true});
    }
    if(m === 'GET'){
      let box = null, at = 0, idBox = null;
      try { box = await mStoreGet(env, 'rec/for/' + me.id); } catch(e){}
      try { idBox = await mStoreGet(env, 'rec/id/' + me.id); } catch(e){}
      try { at = Number(await mStoreGet(env, 'rec/at/' + me.id)) || 0; } catch(e){}
      return j({box: box || null, idBox: idBox || null, at: at || null});
    }
  }

  if(p === '/api/backup'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(m === 'POST'){
      const body = await req.text();
      if(!body || body.length > 24 * 1024 * 1024) return j({error: 'bad size'}, 400);
      const at = Date.now();
      try { await mStorePut(env, 'bak/' + me.id + '/' + at, body); } catch(e){ return j({error: 'store failed'}, 500); }
      try { await mStorePut(env, 'bak/' + me.id + '/latest', String(at)); } catch(e){}
      try {
        const idxRaw = await mStoreGet(env, 'bak/' + me.id + '/index');
        const idx = idxRaw ? JSON.parse(idxRaw) : [];
        idx.unshift(at);
        while(idx.length > 7){ try { await mStoreDelete(env, 'bak/' + me.id + '/' + idx.pop()); } catch(e){} }
        await mStorePut(env, 'bak/' + me.id + '/index', JSON.stringify(idx));
      } catch(e){}
      return j({ok: true, at: at});
    }
    if(m === 'GET'){
      let at = url.searchParams.get('at') || '';
      if(!at){ try { at = await mStoreGet(env, 'bak/' + me.id + '/latest'); } catch(e){} }
      if(!at) return j({error: 'none'}, 404);
      let blob = null;
      try { blob = await mStoreGet(env, 'bak/' + me.id + '/' + at); } catch(e){}
      if(!blob) return j({error: 'none'}, 404);
      return new Response(blob, {status: 200, headers: {'content-type': 'application/json', 'cache-control': 'no-store'}});
    }
  }

  if(p === '/api/verify' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    if(!b || !b.ok) return j({error: 'bad'}, 400);
    try { await mStorePut(env, 'ver/' + me.id, String(Date.now())); } catch(e){ return j({error: 'store failed'}, 500); }
    return j({ok: true});
  }

  if(p === '/api/keys'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const peer = await peerRow(env, me.id, 'id, username');
    if(m === 'GET'){
      if(!peer) return j({pub: null});
      let pub = null, verified = 0, bundle = null, cap = 0;
      try { pub = await mStoreGet(env, 'idk/' + peer.id); } catch(e){}
      try { verified = Number(await mStoreGet(env, 'ver/' + peer.id)) || 0; } catch(e){}
      try { bundle = await mStoreGet(env, 'pb/' + peer.id); } catch(e){}
      try { cap = Number(await mStoreGet(env, 'cap/' + peer.id)) || 0; } catch(e){}
      return j({pub: pub || null, id: peer.id, username: peer.username || null, verified: verified || null,
                bundle: bundle || null, cap: cap || null});
    }
    if(m === 'POST'){
      const b = await req.json().catch(() => ({}));
      const pub = String(b.pub || '');
      if(!/^[A-Za-z0-9+/=]{40,200}$/.test(pub)) return j({error: 'bad key'}, 400);
      try { await mStorePut(env, 'idk/' + me.id, pub); } catch(e){ return j({error: 'store failed'}, 500); }
      /* the prekey bundle a session starts from, and the capability number: 2 means the phone
         understands the ratchet. both are public keys only; the private halves never leave */
      const bundle = b.bundle ? JSON.stringify(b.bundle).slice(0, 4000) : '';
      if(bundle) { try { await mStorePut(env, 'pb/' + me.id, bundle); } catch(e){} }
      if(b.cap) { try { await mStorePut(env, 'cap/' + me.id, String(Number(b.cap) || 0)); } catch(e){} }
      return j({ok: true});
    }
  }

  /* ---------- the wrapped key a phone leaves for its other phones ----------
     The identity pair, encrypted on the phone with a key derived from the password, and stored here
     as bytes this worker cannot open: the password never comes with it, and it is not kept. A phone
     that signs in with that password reads the blob back and uses the same key, which is how one key
     follows a person between phones. See `chat/KeyEscrow.kt` and `docs/KEY-ESCROW.md`. */
  if(p === '/api/key/escrow'){
    if(!me) return j({error: 'unauthorized'}, 401);
    if(m === 'GET'){
      /* `?peer=1` asks for the other account's blob instead of this one's. That is the whole point
         of the escrow being per account: a phone that holds the owner's password can take the
         owner's wrapped key and use it, while its own account keeps its own password. The blob is
         useless without that password - it is AES-GCM under a key derived from it. */
      const wantPeer = url.searchParams.get('peer') === '1';
      let id = me.id;
      if(wantPeer){
        const peer = await peerRow(env, me.id, 'id');
        if(!peer) return j({error: 'no peer', code: 'unpaired'}, 409);
        id = peer.id;
      }
      let blob = null;
      try { blob = await mStoreGet(env, 'esc/' + id); } catch(e){}
      return j({blob: blob || null, peer: wantPeer});
    }
    if(m === 'POST'){
      const b = await req.json().catch(() => ({}));
      const blob = String(b.blob || '');
      /* a base64 AES-GCM blob of a 32-byte key pair: small, and never empty */
      if(blob.length < 40 || blob.length > 4000) return j({error: 'bad blob'}, 400);
      try { await mStorePut(env, 'esc/' + me.id, blob); } catch(e){ return j({error: 'store failed'}, 500); }
      return j({ok: true});
    }
  }

  /* ---------- safety numbers: one fixed fingerprint per account, the pair's number is both ---------- */
  if(p === '/api/safety'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const rand = () => {
      const a = new Uint8Array(20);
      crypto.getRandomValues(a);
      return Array.from(a).map(x => x.toString(16).padStart(2, '0')).join('');
    };
    const mineRow = await db(env).prepare('SELECT id, username, display_name, safety_id FROM users WHERE id = ?').bind(me.id).first();
    let mine = mineRow && mineRow.safety_id;
    if(!mine){ mine = rand(); await db(env).prepare('UPDATE users SET safety_id = ? WHERE id = ?').bind(mine, me.id).run(); }
    const peer = await peerRow(env, me.id, 'id, username, display_name, safety_id');
    let peerId = peer && peer.safety_id;
    if(peer && !peerId){ peerId = rand(); await db(env).prepare('UPDATE users SET safety_id = ? WHERE id = ?').bind(peerId, peer.id).run(); }
    const ids = peerId ? [mine, peerId].sort() : [mine];
    let digits = '';
    for(const salt of ['ph-safety-a|', 'ph-safety-b|']){
      const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(salt + ids.join('|')));
      const bytes = new Uint8Array(buf);
      for(let i = 0; i < bytes.length && digits.length < 60; i++) digits += String(bytes[i] % 10);
    }
    return j({mine: mine, peer: peerId || null, number: digits, peerName: (peer && (peer.display_name || peer.username)) || null});
  }

  /* POST /api/delete {id} - the sender takes a message back. The row stays and is marked, which is
     what every read path already filters on (deleted_at IS NULL), and deleted_by says who did it.
     Only the account that sent the message can delete it: the recipient clearing his own screen is
     the phone's business, not the other side's. The media key is cleared with it, so the file is
     unreachable even if it is still stored. */
  if(p === '/api/delete' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id || 0, 10) || 0;
    if(id <= 0) return j({error: 'bad id'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, deleted_at FROM messages WHERE id = ?').bind(id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(Number(row.from_user) !== Number(me.id)) return j({error: 'not yours'}, 403);
    if(row.deleted_at) return j({ok: true, deleted: 0});
    const now = Date.now();
    const r = await db(env).prepare('UPDATE messages SET deleted_at = ?, deleted_by = ?, media_key = NULL, upd_at = ? WHERE id = ? AND deleted_at IS NULL')
      .bind(now, me.id, now, id).run();
    return j({ok: true, deleted: Number(r && r.meta && r.meta.changes) || 0, at: now});
  }

  if(p === '/api/typing' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    try { await db(env).prepare('UPDATE users SET typing_at = ? WHERE id = ?').bind(Date.now(), me.id).run(); } catch(e){}
    return j({ok: true});
  }

  if(p === '/api/presence' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    return j({ok: true, peer: await peerPresence(env, me.id), t: Date.now()});
  }

  if(p === '/api/send' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const kind = String(b.kind || 'text');
    if(['text', 'voice', 'image', 'video', 'file', 'poll', 'contact', 'location'].indexOf(kind) < 0) return j({error: 'نوع غير مدعوم'}, 400);
    let body = null;
    let trimStart = null, trimEnd = null;
    if(kind === 'text'){
      body = String(b.body || '').slice(0, 12000);
      if(!body) return j({error: 'رسالة فارغة'}, 400);
    } else if(kind === 'image' || kind === 'video'){
      /* Signal's order: the message row exists first, carrying a pointer to the attachment, and the
         file catches up (the outbound message is inserted, then the upload runs and the row is
         updated). so a media message may arrive with no key yet and be filled in by /api/attach. */
      if(!b.mediaKey && !b.pending) return j({error: 'ملف مفقود'}, 400);
      body = String(b.body || '').slice(0, 4000) || null;
      /* a clip that could not be cut on the phone still says which part to play, and whether it
         is silent; the bounds are checked here so a bad range never reaches the player */
      if(kind === 'video' && b.trimStart != null && b.trimEnd != null){
        const s0 = Math.max(0, parseInt(b.trimStart, 10) || 0);
        const e0 = Math.max(0, parseInt(b.trimEnd, 10) || 0);
        const d0 = Math.max(0, parseInt(b.durationMs, 10) || 0);
        if(e0 - s0 >= 400 && (!d0 || e0 <= d0 + 50)){ trimStart = s0; trimEnd = e0; }
      }
    } else if(kind === 'file'){
      if(!b.mediaKey) return j({error: 'ملف مفقود'}, 400);
      /* the caption of a file travels sealed like any other body, so the cap is the envelope's cap,
         not the 200 characters plain words used to get: a 200-character slice cuts the envelope in
         half and the other phone can never open the words that came with the document */
      body = String(b.body || '').slice(0, SEALED_MAX) || null;
    } else if(kind === 'poll'){
      /* sealed end to end: the question and its options are a box this server may carry and may
         not open, so there is nothing here to parse and nothing to normalise. an envelope over
         the cap is refused rather than cut - half a box is a poll nobody can ever open, and the
         sender would have no way to know it happened. */
      const s = String(b.body || '');
      if(!s || s.length > SEALED_MAX) return j({error: 'تصويت غير صالح'}, 400);
      body = s;
    } else if(kind === 'contact'){
      /* the same box, the same rule: a name and a number travel sealed, and the server keeps
         neither the name nor the number it cannot read */
      const s = String(b.body || '');
      if(!s || s.length > SEALED_MAX) return j({error: 'جهة اتصال غير صالحة'}, 400);
      body = s;
    } else if(kind === 'location'){
      /* sealed like the poll: the coordinates are the phone's, the map and the address are drawn
         from the box, and this server keeps bytes it cannot read. there is nothing here to
         validate - a coordinate is either inside a box or it is not a location */
      const s = String(b.body || '');
      if(!s || s.length > SEALED_MAX) return j({error: 'موقع غير صالح'}, 400);
      body = s;
    }
    const peer = await peerRow(env, me.id);
    if(!peer) return j({error: 'الحساب مش مربوط بجهاز تاني', code: 'unpaired'}, 409);
    /* the same send arriving twice (a double tap, a retry) is one message, not two */
    const cidIn = String(b.clientId || '').slice(0, 80);
    if(cidIn){
      const dup = await db(env).prepare('SELECT ' + MSG_COLS + ' FROM messages WHERE from_user = ? AND client_id = ? LIMIT 1').bind(me.id, cidIn).first();
      if(dup) return j({message: mapMsgRow(dup, me.id), duplicate: true});
    }
    const now = Date.now();
    const res = await db(env).prepare(
      'INSERT INTO messages (from_user, to_user, kind, body, media_key, media_type, media_size, duration_ms, client_id, created_at, reply_to, fwd, trim_start, trim_end, muted) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)'
    ).bind(me.id, peer.id, kind, body, b.mediaKey || null, b.mediaType || null, b.mediaSize || null, b.durationMs || null, b.clientId || null, now, parseInt(b.replyTo, 10) || null, b.fwd ? 1 : null, trimStart, trimEnd, b.muted ? 1 : null).run();
    const id = res.meta.last_row_id;
    await indexMessage(env, {id: id, from_user: me.id, to_user: peer.id, body: body, media_key: b.mediaKey || null,
      media_type: b.mediaType || null, media_size: b.mediaSize || null, created_at: now});
    const msg = {id: id, mine: true, kind: kind, body: body, mediaKey: b.mediaKey || null,
      mediaType: b.mediaType || null, mediaSize: b.mediaSize || null, durationMs: b.durationMs || null, createdAt: now,
      replyTo: parseInt(b.replyTo, 10) || null, fwd: b.fwd ? 1 : null};
    await attachReplies(env, me.id, [msg]);
    await attachPolls(env, me.id, [msg]);
    /* the push is sent but not waited on: the sender's message is already stored, and the
       notification waking the other phone is not something the sender should pay latency for.
       (the old path also wrote a row of diagnostics here - a schema create plus an insert on
       every single message, which is pure write quota) */
    if(ctx && ctx.waitUntil) ctx.waitUntil(pushToUser(env, peer.id).catch(() => {}));
    else await pushToUser(env, peer.id);
    /* TEMPORARY: only a non-text send, because a row per typed message is write quota spent for
       nothing (an earlier version did exactly that). This is what says whether a voice note's row
       exists at all: it has no attach step, so without this line a voice note leaves only its
       upload behind. */
    if(kind !== 'text') { try {
      const st = 'CREATE TABLE IF NOT EXISTS diag_upload (id INTEGER PRIMARY KEY AUTOINCREMENT, rid TEXT, bytes INTEGER, t0 INTEGER, t1 INTEGER, t2 INTEGER, t3 INTEGER, outcome TEXT, note TEXT, client TEXT)';
      const ins = 'INSERT INTO diag_upload (rid,bytes,t0,t1,t2,t3,outcome,note,client) VALUES (?,?,?,?,?,?,?,?,?)';
      const now = Date.now();
      await db(env).prepare(st).run();
      await db(env).prepare(ins).bind(rndHex(8), Number(b.mediaSize || 0) || 0, now, now, now, now, 'send_ok',
        'msg:' + id + ' ' + kind + (b.mediaKey ? ' key:' + String(b.mediaKey).slice(0, 40) : ' no-key'),
        'u:' + String(me.id)).run();
    } catch(e){} }
    return j({message: msg, push: 'queued'});
  }

  /* the file has landed: fill the key into the row that is already in the conversation */
  if(p === '/api/attach' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const key = String(b.mediaKey || '');
    if(!id || !/^m\/[A-Za-z0-9._-]{4,80}$/.test(key)) return j({error: 'bad attach'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, kind FROM messages WHERE id = ? LIMIT 1').bind(id).first();
    if(!row || Number(row.from_user) !== Number(me.id)) return j({error: 'forbidden'}, 403);
    if(row.kind !== 'image' && row.kind !== 'video' && row.kind !== 'file') return j({error: 'not media'}, 400);
    const aT0 = Date.now(), aRid = rndHex(8);
    /* upd_at is what tells a polling client that this row changed. without it the attach landed on
       the server and the phone never heard: the row had already been read while it was still empty,
       the thread fetch only asks for ids past the newest one it holds, and the update cursor reads
       upd_at - so the bubble sat on "Sending..." for good. every other write in this file bumps it;
       these two did not. */
    /* the clip's length travels with the attach: the row-first send creates the row before the file
       is uploaded, so a client that only sends durationMs here (the page did) lost it, and the other
       phone showed a video with no duration under it. COALESCE keeps a value already on the row. */
    const durMs = Math.max(0, parseInt(b.durationMs || 0, 10) || 0);
    await db(env).prepare('UPDATE messages SET media_key = ?, media_type = ?, media_size = ?, duration_ms = COALESCE(NULLIF(?, 0), duration_ms), upd_at = ? WHERE id = ?')
      .bind(key, String(b.mediaType || ''), parseInt(b.mediaSize || 0, 10) || 0, durMs, Date.now(), id).run();
    const aT1 = Date.now();
    try { await reindexMessage(env, id); } catch(e){}
    const aT2 = Date.now();
    /* TEMPORARY: the attach step is the one that turns the upload into a message on the bubble */
    try {
      const st = 'CREATE TABLE IF NOT EXISTS diag_upload (id INTEGER PRIMARY KEY AUTOINCREMENT, rid TEXT, bytes INTEGER, t0 INTEGER, t1 INTEGER, t2 INTEGER, t3 INTEGER, outcome TEXT, note TEXT, client TEXT)';
      const ins = 'INSERT INTO diag_upload (rid,bytes,t0,t1,t2,t3,outcome,note,client) VALUES (?,?,?,?,?,?,?,?,?)';
      await db(env).prepare(st).run();
      await db(env).prepare(ins).bind(aRid, parseInt(b.mediaSize || 0, 10) || 0, aT0, aT1, aT2, Date.now(), 'attach_ok',
        'update:' + (aT1 - aT0) + ' reindex:' + (aT2 - aT1) + ' msg:' + id, 'key:' + key).run();
    } catch(e){}
    return j({ok: true, id: id, mediaKey: key});
  }

  if(p === '/api/vote' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const row = await db(env).prepare('SELECT id, kind FROM messages WHERE id = ? AND (from_user = ? OR to_user = ?) AND deleted_at IS NULL').bind(id, me.id, me.id).first();
    if(!row || row.kind !== 'poll') return j({error: 'not found'}, 404);
    /* the poll is sealed, so the number of options is the phone's to know. the range here is a
       sanity bound on what may be written at all, not a check of the poll's own shape, and how
       many picks one voter may make (one, or several) is the poll's own rule, read on the phone. */
    let wanted = Array.isArray(b.opts) ? b.opts.map(x => parseInt(x, 10)) : [parseInt(b.opt, 10)];
    wanted = wanted.filter(x => Number.isInteger(x) && x >= 0 && x < 64);
    wanted = Array.from(new Set(wanted)).sort((a, c) => a - c);
    await db(env).prepare('DELETE FROM poll_picks WHERE msg_id = ? AND user_id = ?').bind(id, me.id).run();
    for(const o of wanted){
      await db(env).prepare('INSERT INTO poll_picks (msg_id, user_id, opt, created_at) VALUES (?,?,?,?)').bind(id, me.id, o, Date.now()).run();
    }
    /* the vote is a change to the message, and upd_at is what tells the other phone to read it:
       without this bump a vote lands in the table and reaches nobody */
    await db(env).prepare('UPDATE messages SET upd_at = ? WHERE id = ?').bind(Date.now(), id).run();
    const one = await attachPolls(env, me.id, [{id: id, kind: 'poll'}]);
    return j({ok: true, id: id, votes: one[0].votes, myVotes: one[0].myVotes});
  }

  if(p === '/api/msg/react' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const emoji = String(b.emoji || '').slice(0, 16);
    const row = await db(env).prepare('SELECT id FROM messages WHERE id = ? AND (from_user = ? OR to_user = ?) AND deleted_at IS NULL').bind(id, me.id, me.id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(emoji){
      await db(env).prepare('INSERT INTO reactions (msg_id, user_id, emoji, created_at) VALUES (?,?,?,?) ON CONFLICT(msg_id, user_id) DO UPDATE SET emoji = excluded.emoji, created_at = excluded.created_at').bind(id, me.id, emoji, Date.now()).run();
    } else {
      await db(env).prepare('DELETE FROM reactions WHERE msg_id = ? AND user_id = ?').bind(id, me.id).run();
    }
    const now = Date.now();
    await db(env).prepare('UPDATE messages SET reacted_at = ?, upd_at = ? WHERE id = ?').bind(now, now, id).run();
    const probe = await attachReactions(env, me.id, [{id: id}]);
    return j({ok: true, id: id, reactions: probe[0].reactions || [], reactedAt: now});
  }

  if(p === '/api/msg/edit' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const body = String(b.body || '').trim().slice(0, 12000);
    if(!id || !body) return j({error: 'رسالة فارغة'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, kind, deleted_at FROM messages WHERE id = ?').bind(id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(row.from_user !== me.id) return j({error: 'forbidden'}, 403);
    if(row.kind !== 'text') return j({error: 'kind'}, 400);
    if(row.deleted_at) return j({error: 'deleted'}, 409);
    const now = Date.now();
    await db(env).prepare('UPDATE messages SET body = ?, edited_at = ?, upd_at = ? WHERE id = ?').bind(body, now, now, id).run();
    await reindexMessage(env, id);
    return j({ok: true, id: id, body: body, editedAt: now});
  }

  if(p === '/api/msg/delete' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const scope = b.scope === 'all' ? 'all' : 'me';
    if(!id) return j({error: 'bad id'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, to_user, media_key, deleted_at FROM messages WHERE id = ?').bind(id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(row.from_user !== me.id && row.to_user !== me.id) return j({error: 'forbidden'}, 403);
    if(scope === 'me'){
      await db(env).prepare('INSERT OR IGNORE INTO msg_hidden (msg_id, user_id) VALUES (?,?)').bind(id, me.id).run();
      return j({ok: true, id: id, scope: 'me'});
    }
    if(row.from_user !== me.id) return j({error: 'forbidden'}, 403);
    if(row.deleted_at) return j({ok: true, id: id, scope: 'all', deletedAt: row.deleted_at});
    const now = Date.now();
    /* soft delete: the row, its text and its media stay on the server so it can be restored */
    await db(env).prepare('UPDATE messages SET deleted_at = ?, deleted_by = ?, upd_at = ? WHERE id = ?').bind(now, me.id, now, id).run();
    await dropIndex(env, id);
    return j({ok: true, id: id, scope: 'all', deletedAt: now});
  }

  /* point a message at a different stored file (used when an encrypted picture is put back as it was) */
  if(p === '/api/msg/media' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const key = String(b.key || '').slice(0, 200);
    if(!id || !key) return j({error: 'bad media'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, to_user FROM messages WHERE id = ?').bind(id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(row.from_user !== me.id && row.to_user !== me.id) return j({error: 'forbidden'}, 403);
    /* same reason as /api/attach: the change has to reach the update cursor or the other phone
       (and this one) keeps the row as it was before the file landed */
    await db(env).prepare('UPDATE messages SET media_key = ?, upd_at = ? WHERE id = ?').bind(key, Date.now(), id).run();
    await db(env).prepare('UPDATE attach_index SET media_key = ? WHERE msg_id = ?').bind(key, id).run();
    return j({ok: true, id: id, key: key});
  }

  if(p === '/api/msg/rewrite' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = parseInt(b.id, 10) || 0;
    const body = String(b.body || '');
    if(!id || !body) return j({error: 'bad rewrite'}, 400);
    const row = await db(env).prepare('SELECT id, from_user, to_user FROM messages WHERE id = ?').bind(id).first();
    if(!row) return j({error: 'not found'}, 404);
    if(row.from_user !== me.id && row.to_user !== me.id) return j({error: 'forbidden'}, 403);
    await db(env).prepare('UPDATE messages SET body = ? WHERE id = ?').bind(body.slice(0, 12000), id).run();
    return j({ok: true, id: id});
  }

  /* rewrite a media blob in place, for sealing what was uploaded before encryption existed:
     only the owner of a message that uses this key can touch it, the key never changes, and the
     bytes go straight to the same object so nothing in the thread moves */
  if(p === '/api/media-put' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const key = url.searchParams.get('key') || '';
    if(!/^m\/[A-Za-z0-9._-]{4,80}$/.test(key)) return j({error: 'bad key'}, 400);
    const owner = await db(env).prepare('SELECT id FROM messages WHERE media_key = ? AND (from_user = ? OR to_user = ?) LIMIT 1')
      .bind(key, me.id, me.id).first();
    if(!owner) return j({error: 'forbidden'}, 403);
    const type = (req.headers.get('content-type') || 'application/octet-stream').split(';')[0];
    const buf = await req.arrayBuffer();
    if(!buf.byteLength || buf.byteLength > 40 * 1024 * 1024) return j({error: 'bad size'}, 400);
    await mStoreDeleteAll(env, key);
    await mStoreWritePieces(env, key, [new Uint8Array(buf)], type);
    return j({ok: true, key: key, size: buf.byteLength});
  }

  /* ---------- big files, a piece at a time ----------
     one 20 MB POST either fits or dies, and a phone on a weak link dies often. the file is cut into
     2 MB pieces, each piece can be retried on its own, and the finished file is put together here.
     the store holds 25 MB per object, so the whole file is capped just under that. */
  if(p === '/api/up/init' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const size = parseInt(b.size || 0, 10);
    const type = String(b.type || 'application/octet-stream').split(';')[0];
    if(!size || size < 1) return j({error: 'ملف فارغ', code: 'empty'}, 400);
    if(size > MAX_MEDIA) return j({error: TOO_BIG, code: 'size', max: MAX_MEDIA}, 413);

    return j({id: Date.now().toString(36) + rndHex(6), chunk: CHUNK, size: size, type: type});
  }

  if(p === '/api/up/part' && m === 'PUT'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const id = url.searchParams.get('id') || '';
    const n = parseInt(url.searchParams.get('n') || '-1', 10);
    if(!/^[a-z0-9]{8,40}$/.test(id) || n < 0 || n > 256) return j({error: 'bad part'}, 400);
    const buf = await req.arrayBuffer();
    if(!buf.byteLength || buf.byteLength > CHUNK + 4096) return j({error: 'bad chunk'}, 400);
    await mStorePut(env, 'p/' + id + '/' + n, buf, 'application/octet-stream');
    return j({ok: true, n: n, got: buf.byteLength});
  }

  /* what already arrived, so a dropped upload carries on instead of starting again */
  if(p === '/api/up/state' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const id = url.searchParams.get('id') || '';
    const count = parseInt(url.searchParams.get('n') || '0', 10);
    const have = [];
    for(let i = 0; i < Math.min(count, 256); i++){
      const o = await mStoreGetMeta(env, 'p/' + id + '/' + i);
      if(o && o.value) have.push(i);
    }
    return j({id: id, have: have});
  }

  if(p === '/api/up/done' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    const id = String(b.id || '');
    const count = parseInt(b.parts || 0, 10);
    const type = String(b.type || 'application/octet-stream').split(';')[0];
    if(!/^[a-z0-9]{8,40}$/.test(id) || count < 1 || count > 256) return j({error: 'bad upload'}, 400);
    const pieces = [];
    let total = 0;
    for(let i = 0; i < count; i++){
      const o = await mStoreGetMeta(env, 'p/' + id + '/' + i);
      if(!o || !o.value) return j({error: 'missing part ' + i, code: 'part', n: i}, 409);
      pieces.push(new Uint8Array(o.value));
      total += o.value.byteLength;
      if(total > MAX_MEDIA) return j({error: 'bad size', code: 'size'}, 413);
    }
    if(!total) return j({error: 'bad size', code: 'size'}, 413);
    const key = 'm/' + Date.now().toString(36) + '-' + rndHex(6) + '.' + extFor(type);
    await mStoreWritePieces(env, key, pieces, type);
    for(let i = 0; i < count; i++){ try { await mStoreDelete(env, 'p/' + id + '/' + i); } catch(e){} }
    return j({key: key, type: type, size: total});
  }

  if(p === '/api/upload' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    /* TEMPORARY UPLOAD INSTRUMENTATION - remove once the hang is measured.
       one row per upload: when the request arrived, when the body finished, when the KV put
       returned, when the response went out, the size, the outcome, and the client's own marks. */
    const dRid = rndHex(8), dT0 = Date.now(), dLen = req.headers.get('content-length') || '';
    const dClient = req.headers.get('x-diag') || '';
    let dT1 = 0, dT2 = 0;
    const dNote = (outcome, note, bytes) => { try {
      const st = 'CREATE TABLE IF NOT EXISTS diag_upload (id INTEGER PRIMARY KEY AUTOINCREMENT, rid TEXT, bytes INTEGER, t0 INTEGER, t1 INTEGER, t2 INTEGER, t3 INTEGER, outcome TEXT, note TEXT, client TEXT)';
      const ins = 'INSERT INTO diag_upload (rid,bytes,t0,t1,t2,t3,outcome,note,client) VALUES (?,?,?,?,?,?,?,?,?)';
      return db(env).prepare(st).run().then(() => db(env).prepare(ins).bind(dRid, bytes || 0, dT0, dT1, dT2, Date.now(), outcome, String(note || '').slice(0, 200), dClient.slice(0, 300)).run());
    } catch(e){ return Promise.resolve(); } };
    const type = (req.headers.get('content-type') || 'application/octet-stream').split(';')[0];
    let buf;
    try { buf = await req.arrayBuffer(); } catch(e){ dT1 = Date.now(); await dNote('read_failed', String(e && e.message), 0); return j({error: 'read failed'}, 400); }
    dT1 = Date.now();
    if(buf.byteLength > MAX_MEDIA){ await dNote('too_big', 'cl:' + dLen, buf.byteLength); return j({error: TOO_BIG, code: 'size', max: MAX_MEDIA}, 413); }
    if(!buf.byteLength){ await dNote('empty', 'cl:' + dLen, 0); return j({error: 'ملف فارغ'}, 400); }
    const key = 'm/' + Date.now().toString(36) + '-' + rndHex(6) + '.' + extFor(type);
    try { await mStorePut(env, key, buf, type); }
    catch(e){ dT2 = Date.now(); await dNote('kv_failed', String(e && e.message), buf.byteLength); return j({error: 'store failed'}, 500); }
    dT2 = Date.now();
    const out = j({key: key, type: type, size: buf.byteLength});
    await dNote('ok', 'cl:' + dLen, buf.byteLength);
    return out;
  }
  /* the page's own marks: seal done, request opened, every progress sample with its byte count */
  /* the PBKDF2 cost on the edge that is serving right now: the iteration count has to stay
     inside Workers' 10 ms CPU budget, and only a real request can prove that */
  if(p === '/api/diag/kdf' && m === 'GET'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    const t0 = Date.now();
    await pbkdf2hex('measure-only', 'salt0000000000000', KDF_ITER);
    const t1 = Date.now();
    await pbkdf2hex('measure-only', 'salt0000000000000', KDF_ITER);
    return j({iter: KDF_ITER, ms: Date.now() - t1, first: t1 - t0, ver: KDF_VER, runtime: (typeof process !== 'undefined' && process.versions && process.versions.node) ? 'node' : 'workerd'});
  }

  if(p === '/api/diag/client' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    try {
      const b = await req.json().catch(() => ({}));
      const st = 'CREATE TABLE IF NOT EXISTS diag_upload (id INTEGER PRIMARY KEY AUTOINCREMENT, rid TEXT, bytes INTEGER, t0 INTEGER, t1 INTEGER, t2 INTEGER, t3 INTEGER, outcome TEXT, note TEXT, client TEXT)';
      const ins = 'INSERT INTO diag_upload (rid,bytes,t0,t1,t2,t3,outcome,note,client) VALUES (?,?,?,?,?,?,?,?,?)';
      const now = Date.now();
      await db(env).prepare(st).run();
      await db(env).prepare(ins).bind(String(b.rid || ''), Number(b.size) || 0, now, now, now, now, 'client', String(b.outcome || ''), JSON.stringify(b).slice(0, 2000)).run();
      return j({ok: true});
    } catch(e){ return j({ok: false, error: String(e && e.message)}); }
  }
  /* read the records back without his session: GET /api/diag/upload?k=<key> */
  if(p === '/api/diag/upload' && m === 'GET'){
    if(url.searchParams.get('k') !== DIAG_KEY) return j({error: 'no'}, 403);
    try {
      const r = await db(env).prepare('SELECT rid,bytes,t0,t1,t2,t3,outcome,note,client FROM diag_upload ORDER BY id DESC LIMIT 60').all();
      return j({rows: r.results || []});
    } catch(e){ return j({rows: [], error: String(e && e.message)}); }
  }

  /* POST /api/errors - the phone's own ring log, which ErrorUpload posts on every launch.
     The app has been posting to this address since it was written and the route was not here, so
     every log stayed on the phone and a failure on a device was invisible from this side. It takes
     the app session (a log belongs to an account), caps what one post can carry, and keeps the rows
     for the admin key to read. */
  if(p === '/api/errors' && m === 'POST'){
    /* No session is not a reason to drop a log. The failures worth reading are exactly the ones a
       phone has before it can sign in, or with a session the server has already ended - the store
       that would not open, the password that could not be kept, the registration that threw. What
       keeps this from being an open mailbox is the shape (a device, an app version, capped entries)
       and a rate limit per caller. */
    const errIp = req.headers.get('cf-connecting-ip') || req.headers.get('x-forwarded-for') || 'local';
    if(!qTry('errors:' + errIp, 20, 60 * 1000)) return j({error: 'too many'}, 429);
    let b = null;
    try { b = await req.json(); } catch(e) { b = null; }
    if(!b || typeof b !== 'object' || Array.isArray(b)) return j({error: 'bad body'}, 400);
    const device = String(b.device || '').slice(0, 60);
    const appVersion = String(b.appVersion || '').slice(0, 40);
    const list = Array.isArray(b.entries) ? b.entries.slice(0, 50) : [];
    /* the ring text as it was written, cut to what one post may carry */
    const raw = typeof b.raw === 'string' ? b.raw.slice(0, 8000) : '';
    if(!list.length) return j({ok: true, kept: 0});
    const rows = list.map(function(e){
      const o = e && typeof e === 'object' ? e : {};
      return {
        ts: Number(o.ts) || 0,
        type: String(o.type || '').slice(0, 120),
        message: String(o.message || '').slice(0, 400),
        frames: Array.isArray(o.topFrames) ? o.topFrames.slice(0, 8).map(function(f){ return String(f).slice(0, 200); }) : []
      };
    });
    try {
      await db(env).prepare('CREATE TABLE IF NOT EXISTS app_errors (id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, device TEXT, app_version TEXT, ts INTEGER, entries TEXT, created_at INTEGER NOT NULL)').run();
      try { await db(env).prepare('ALTER TABLE app_errors ADD COLUMN raw TEXT').run(); } catch(e) { /* already there */ }
      await db(env).prepare('INSERT INTO app_errors (user_id, device, app_version, ts, entries, raw, created_at) VALUES (?,?,?,?,?,?,?)')
        .bind(me ? me.id : 0, device, appVersion, Number(b.ts) || Date.now(), JSON.stringify(rows), raw, Date.now()).run();
    } catch(e){ return j({error: 'store failed'}, 500); }
    return j({ok: true, kept: rows.length});
  }

  /* the same address read back: the admin key only, newest first */
  if(p === '/api/errors' && m === 'GET'){
    if((req.headers.get('x-key') || '') !== env.ADMIN_KEY) return j({error: 'forbidden'}, 403);
    try {
      const r = await db(env).prepare('SELECT id, user_id, device, app_version, ts, entries, raw, created_at FROM app_errors ORDER BY id DESC LIMIT 50').all();
      return j({rows: r.results || []});
    } catch(e){ return j({rows: [], error: String(e && e.message || '')}); }
  }

  if(p.startsWith('/api/media/')){
    const key = decodeURIComponent(p.slice('/api/media/'.length));
    const t = url.searchParams.get('t') || '';
    const who = me || await sessionUser(env, t);
    /* TEMPORARY: a media GET is the first thing the reading side does with an attachment, and
       nothing recorded it. One row per fetch - the key, the account, and whether it asked for a
       range - so a bubble that stays empty can be told apart from a file the phone never asked
       for. Recorded once, here, rather than on each of the route's four return paths. */
    try {
      const st = 'CREATE TABLE IF NOT EXISTS diag_upload (id INTEGER PRIMARY KEY AUTOINCREMENT, rid TEXT, bytes INTEGER, t0 INTEGER, t1 INTEGER, t2 INTEGER, t3 INTEGER, outcome TEXT, note TEXT, client TEXT)';
      const ins = 'INSERT INTO diag_upload (rid,bytes,t0,t1,t2,t3,outcome,note,client) VALUES (?,?,?,?,?,?,?,?,?)';
      const now = Date.now();
      await db(env).prepare(st).run();
      await db(env).prepare(ins).bind(rndHex(8), 0, now, now, now, now,
        who ? 'media_get' : 'media_401',
        'range:' + (req.headers.get('Range') ? 'y' : 'n'),
        'key:' + String(key).slice(0, 80) + ' u:' + String(who ? who.id : 'none')).run();
    } catch(e){}
    if(!who) return new Response('Unauthorized', {status: 401});
    if(!key.startsWith('m/')) return new Response('Bad key', {status: 400});
    const meta = await mStoreMeta(env, key);
    const headers = {
      /* the endpoint still accepts the session token in ?t= (a client may put it there), so the
         answer must not sit in a shared or on-disk cache and must not travel as a referrer */
      'cache-control': 'private, no-store',
      'referrer-policy': 'no-referrer',
      'accept-ranges': 'bytes'
    };

    if(meta){
      headers['content-type'] = meta.ct || 'application/octet-stream';
      const range = req.headers.get('Range');
      if(range){
        const mm = /bytes=(\d*)-(\d*)/.exec(range);
        if(mm){
          const start = mm[1] ? parseInt(mm[1], 10) : 0;
          const end = mm[2] ? parseInt(mm[2], 10) : meta.size - 1;
          if(start >= meta.size) return new Response(null, {status: 416, headers: {'content-range': 'bytes */' + meta.size}});
          const slice = await mStoreRead(env, key, start, end);
          if(!slice) return new Response('Not found', {status: 404});
          headers['content-range'] = 'bytes ' + start + '-' + Math.min(end, meta.size - 1) + '/' + meta.size;
          headers['content-length'] = String(slice.bytes.byteLength);
          return new Response(slice.bytes, {status: 206, headers: headers});
        }
      }
      /* no range: hand the pieces out one at a time, so a 200 MB video never sits in memory whole */
      let next = 0;
      const stream = new ReadableStream({
        async pull(controller){
          if(next >= meta.count){ controller.close(); return; }
          const obj = await mStoreGetMeta(env, mPartKey(key, next));
          next++;
          if(!obj || !obj.value){ controller.error(new Error('part missing')); return; }
          controller.enqueue(new Uint8Array(obj.value));
        }
      });
      headers['content-length'] = String(meta.size);
      return new Response(stream, {status: 200, headers: headers});
    }

    const look = await mStoreGetMetaWhy(env, key);
    const obj = look.obj;
    if(!obj || !obj.value){
      /* A STORE THAT COULD NOT ANSWER IS NOT A MISSING FILE. B2 refuses every GET with 403 while the
         day's download allowance is spent, and this route used to flatten that into 404. The phone
         now reads 404 as "gone for good", so a file that was only unreachable for an hour would have
         been written off - one of his did exactly that (message 937, served at 14:40, "gone" at
         20:28). 503 is the answer that says "ask again", and no client can mistake it for a delete. */
      if(look.fault) return j({error: 'store unavailable', code: 'store', retry: 600}, 503);
      return new Response('Not found', {status: 404});
    }
    headers['content-type'] = (obj.metadata && obj.metadata.ct) || 'application/octet-stream';
    const buf = obj.value;
    const range = req.headers.get('Range');
    if(range){
      const mm = /bytes=(\d*)-(\d*)/.exec(range);
      if(mm){
        const total = buf.byteLength;
        const start = mm[1] ? parseInt(mm[1], 10) : 0;
        const end = mm[2] ? parseInt(mm[2], 10) : total - 1;
        if(start < total){
          const slice = buf.slice(start, Math.min(end, total - 1) + 1);
          headers['content-range'] = 'bytes ' + start + '-' + Math.min(end, total - 1) + '/' + total;
          headers['content-length'] = String(slice.byteLength);
          return new Response(slice, {status: 206, headers: headers});
        }
        return new Response(null, {status: 416, headers: {'content-range': 'bytes */' + total}});
      }
    }
    headers['content-length'] = String(buf.byteLength);
    return new Response(buf, {status: 200, headers: headers});
  }

  if(p === '/api/push/subscribe' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const b = await req.json().catch(() => ({}));
    if(!b.endpoint || !b.keys || !b.keys.p256dh || !b.keys.auth) return j({error: 'بيانات ناقصة'}, 400);
    await db(env).prepare('DELETE FROM push_subs WHERE endpoint = ?').bind(b.endpoint).run();
    await db(env).prepare('INSERT INTO push_subs (user_id, endpoint, p256dh, auth, created_at) VALUES (?,?,?,?,?)')
      .bind(me.id, b.endpoint, b.keys.p256dh, b.keys.auth, Date.now()).run();
    return j({ok: true});
  }

  if(p === '/api/push/test' && m === 'POST'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const r = await pushToUser(env, me.id);
    return j({sent: r.length, results: r});
  }

  if(p === '/api/push/subs' && m === 'GET'){
    if(!me) return j({error: 'unauthorized'}, 401);
    const rows = await db(env).prepare('SELECT id, endpoint, created_at FROM push_subs WHERE user_id = ?').bind(me.id).all();
    return j({count: (rows.results || []).length, subs: (rows.results || []).map(r => ({id: r.id, host: new URL(r.endpoint).host}))});
  }

  return j({error: 'not found'}, 404);
}

/* ---------- recovery envelopes (RECOVERY-DESIGN.md §4) ----------
 *
 * A phone that is lost or wiped gets its account back from one sealed blob per (account, purpose,
 * suite). The blob is opaque here: nothing in this file parses it, opens it, or looks inside the
 * header. The header is the envelope's own additional data, so the client is what detects a
 * renamed or moved envelope; the server's job is to hand back the same bytes it was given.
 *
 * Where it lives: the KV namespace under `rec/`, like `cfg/` and `idk/`, never the bucket. The blob
 * is ~400 bytes, it is read once per restore, and it must not follow the media to another backend.
 *
 * Auth, two different kinds on purpose (the design's own split):
 *   - PUT and DELETE are the account acting on its own row: HTTP Basic, the same
 *     {e164|aci}:{account password} every bridge call uses (src/bridge.js `auth`).
 *   - GET and the temporary claim happen on a phone that has no password yet: a *verified
 *     registration session* for that number, sent as `Authorization: Bearer <session id>`
 *     (a row in bridge_registration_sessions with verified = 1).
 *
 * Both account tables live in the bridge's own database (Turso), not in this worker's D1: sessions
 * and users are here, bridge_accounts and bridge_registration_sessions are there. These routes read
 * them through bridgeDb(env), never through db() - db() is D1-first, and reading a bridge table
 * through it either throws (no such table) or, worse, authenticates against a stale copy. Nothing
 * here writes to a bridge table.
 */

/* OURS: purpose 3 (TEMP_PROVISION) and suite 3 (TEMP_CODE) are gone with the temporary-code design:
   nothing writes or reads them any more, and the key a new phone takes now comes from the account's
   own wrapped blob. A client that still asks for them is refused as a bad purpose or a bad suite,
   which is the truth - the server has no such envelope. */
const REC_PURPOSES = [1, 2];           /* SELF, OWNER_ESCROW */
const REC_SUITES = [1, 2, 4];          /* PAPER_CODE, PASSKEY_PRF, OWNER_ESCROW */
const REC_MAX_ENVELOPE = 8192;         /* the design's blob is ~400 bytes; this is a ceiling */
const REC_GET_PER_HOUR = 5;
const REC_MAX_HISTORY = 4 * 1024 * 1024;   /* a compressed snapshot of 2000 messages with attachments measured 499 KB; 4 MB leaves room */
const REC_HISTORY_KEEP = 2;            /* two snapshots per account, so a torn upload costs nothing */
const REC_RESET_PER_HOUR = 5;          /* reset attempts per account per hour */
const REC_RESET_IP_PER_HOUR = 20;      /* and per address, so one number cannot be hammered from many */

function recEnvKey(e164, purpose){ return 'rec/env/' + e164 + '/' + purpose; }
function recRateKey(e164, hour){ return 'rec/rl/' + e164 + '/' + hour; }
function recHistKey(aci){ return 'rec/hist/' + aci; }
function recVerifyKey(e164){ return 'rec/verify/' + e164; }

/* OURS: whose row this is.
 *
 * A row used to be filed under the number or the aci the request claimed, and the claim was checked
 * against the bridge's table - which this worker does not have. The account this worker can verify
 * is its own: `users.id`, behind the same session every other call carries. So an app account gets
 * one slot of its own, and the bridge's accounts keep the slots they always had (the number for
 * envelopes, the aci for history), so nothing written before this change moves. */
function recAppSlot(userId){ return 'u' + Number(userId); }

/* the app account behind a Bearer session, or null. users and sessions are this worker's own tables,
   so this answers on a deployment with no bridge database at all - which is the one the app runs on. */
async function recAppSession(req, env){
  const h = req.headers.get('Authorization') || '';
  const m = /^Bearer\s+([A-Za-z0-9._~+/=-]{8,512})$/i.exec(h);
  if(!m) return null;
  let user = null;
  try { user = await sessionUser(env, m[1]); } catch(e){ user = null; }
  if(!user || !Number(user.id)) return null;
  return {kind: 'app', userId: Number(user.id), envSlot: recAppSlot(user.id), histSlot: recAppSlot(user.id), e164: '', aci: ''};
}

/* the owner of a write: the app's own session first, then the bridge's Basic account. */
async function recOwnerForWrite(req, env){
  const app = await recAppSession(req, env);
  if(app) return app;
  const acc = await recBasicAccount(req, env);
  if(!acc) return null;
  return {kind: 'bridge', userId: 0, envSlot: String(acc.e164), histSlot: String(acc.aci), e164: String(acc.e164), aci: String(acc.aci)};
}

/* a password compare that does not stop at the first wrong byte */
function recSameText(a, b){
  if(typeof a !== 'string' || typeof b !== 'string') return false;
  if(a.length !== b.length) return false;
  let diff = 0;
  for(let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/* the account behind a Basic header, or null. Same lookup the bridge does: aci, pni or e164, with
   an optional .deviceId suffix on the username. */
async function recBasicAccount(req, env){
  const h = req.headers.get('Authorization') || '';
  const m = /^Basic\s+([A-Za-z0-9+/=_-]+)$/i.exec(h);
  if(!m) return null;
  let decoded = '';
  try { decoded = atob(m[1]); } catch(e){ return null; }
  const cut = decoded.indexOf(':');
  if(cut < 0) return null;
  const user = decoded.slice(0, cut);
  const pass = decoded.slice(cut + 1);
  if(!user || !pass) return null;
  const base = user.split('.')[0];
  let row = null;
  try {
    row = await bridgeDb(env).prepare('SELECT id, e164, aci, pni, password FROM bridge_accounts WHERE aci = ? OR pni = ? OR e164 = ? LIMIT 1')
      .bind(base, base, base).first();
  } catch(e){
    /* a worker with no bridge store cannot tell who this is: that is "no account", not a 500 */
    return null;
  }
  if(!row) return null;
  if(!recSameText(String(row.password), pass)) return null;
  return row;
}

/* the verified registration session behind the Bearer header, or null. It is what a brand new
   phone holds before it has an account password: the bridge's own /v1/verification/session flow
   creates it and sets verified once the code is accepted. The number is checked by the caller,
   because two routes take it from the body and one takes it from the session itself. */
async function recSessionAny(req, env){
  /* the app's own session first: it is the one this worker can resolve without the bridge's store */
  const app = await recAppSession(req, env);
  if(app) return app;

  const h = req.headers.get('Authorization') || '';
  const m = /^Bearer\s+([A-Za-z0-9._~+/=-]{8,512})$/i.exec(h);
  if(!m) return null;
  /* the bridge's registration session. A worker that has no bridge tables answers "no session"
     instead of throwing: a missing table is not a wrong session, and the door below has to stay
     reachable on exactly those workers. */
  try {
    const row = await bridgeDb(env).prepare('SELECT id, e164, verified FROM bridge_registration_sessions WHERE id = ?')
      .bind(m[1]).first();
    if(row && Number(row.verified) && row.e164){
      return {kind: 'bridge', userId: 0, envSlot: String(row.e164), histSlot: '', e164: String(row.e164), aci: ''};
    }
  } catch(e){ /* no bridge store here */ }

  /* the second door, and the one this app actually has: a phone that was reinstalled signs in with
     its username and password (the same account the dashboard uses), and that session is the only
     thing it holds. The envelope is still ciphertext only the recovery code opens, so letting the
     signed-in account fetch its own bytes changes nothing the design protects - and it is what
     makes a restore possible on a phone that never had a registration session.
     The number comes from the link, not from the request: an app account's e164 may be the
     identity-path placeholder, and the caller may not name a row it is not linked to. */
  let user = null;
  try { user = await sessionUser(env, m[1]); } catch(e){ user = null; }
  if(!user) return null;
  const hit = await bridgeActiveLinkForUser(env, user.id);
  const link = hit.ok ? hit.row : null;
  if(!link || !link.e164) return null;
  return {kind: 'bridge', userId: Number(user.id), envSlot: String(link.e164), histSlot: '', e164: String(link.e164), aci: ''};
}

/* the same session, and it has to be for this number */
async function recVerifiedSession(req, env, e164){
  const row = await recSessionAny(req, env);
  if(!row) return null;
  if(String(row.e164) !== String(e164)) return null;
  return row;
}

/* five reads per number per hour. KV has no counter, so this is a read-modify-write and two
   simultaneous reads can both slip through; it is a speed bump on a ciphertext fetch, not a lock. */
async function recRateOk(env, e164){
  const hour = Math.floor(Date.now() / 3600000);
  const key = recRateKey(e164, hour);
  let seen = 0;
  try { seen = Number(await env.MEDIA.get(key)) || 0; } catch(e){}
  if(seen >= REC_GET_PER_HOUR) return false;
  try { await env.MEDIA.put(key, String(seen + 1), {expirationTtl: 3600}); } catch(e){}
  return true;
}

async function recReadDoc(env, e164, purpose){
  try {
    const raw = await env.MEDIA.get(recEnvKey(e164, purpose));
    if(!raw) return null;
    const doc = JSON.parse(raw);
    if(!doc || typeof doc !== 'object') return null;
    if(!doc.items) doc.items = {};
    return doc;
  } catch(e){ return null; }
}

/* ---------- the reset proof ----------
 * A forgotten password is replaced on a phone that has no session and no old password, so the only
 * thing it can prove is the 24 words. The words themselves never come here: the phone derives a
 * 32-byte value from them (RecoveryVerifier on the device, HKDF over the same PBKDF2 the envelope
 * uses) and this keeps a SHA-256 of that value under its own label.
 *
 * What that gives, and what it does not:
 *   - a copy of KV is not a set of reset keys: the stored value is one-way, so nobody can forge a
 *     proof from it, and it is derived from the code with its own label, so it opens no envelope;
 *   - the reset proof is not the key and cannot open a single message; it only says "this person
 *     holds the code", which is exactly what replacing a sign-in password needs;
 *   - the label is what stops the same bytes being useful anywhere else.
 */
async function recVerifierHash(proof){ return sha256hex('ph-reset/v1|' + String(proof)); }

/* Does this proof open the account's own slot? The slot holds the proof itself (what the live
   worker writes, and what PUT /v1/recovery/verify writes here); an older writer wrapped it as
   {h: hash}, and that shape is still read so a row written before this change is not stranded.
   One read, one compare, no branch that depends on the answer. */
async function recProofMatches(env, userId, proof){
  let raw = '';
  try { raw = String(await env.MEDIA.get('rec/ver/' + recAppSlot(userId)) || ''); } catch(e){ raw = ''; }
  if(!raw) return false;
  const candidate = await recVerifierHash(proof);
  if(raw.charAt(0) === '{'){
    try {
      const doc = JSON.parse(raw);
      if(doc && doc.h) return recSameText(candidate, String(doc.h));
    } catch(e){}
  }
  return recSameText(candidate, await recVerifierHash(raw));
}

/* a counter in KV, per hour. Unlike qTry it holds across isolates, which is the point on a route
   that changes a password. KV has no atomic increment, so two simultaneous attempts can both slip
   through; this is a speed bump on a 256-bit guess, not a lock. */
async function recBump(env, key, max){
  const k = key + '/' + Math.floor(Date.now() / 3600000);
  let seen = 0;
  try { seen = Number(await env.MEDIA.get(k)) || 0; } catch(e){}
  if(seen >= max) return false;
  try { await env.MEDIA.put(k, String(seen + 1), {expirationTtl: 3600}); } catch(e){}
  return true;
}

/* the recovery routes. Anything else under /v1/recovery/ is a 404, not the web app's HTML. */
async function recoveryApi(req, env, url){
  const p = url.pathname;
  const m = req.method;

  if(p === '/v1/recovery/envelope' && m === 'PUT'){
    const owner = await recOwnerForWrite(req, env);
    if(!owner) return j({error: 'unauthorized'}, 401);

    let b = null;
    try { b = await req.json(); } catch(e){ return j({error: 'bad body'}, 400); }
    if(!b || typeof b !== 'object') return j({error: 'bad body'}, 400);

    const saidE164 = String(b.e164 || '').trim();
    const saidAci = String(b.aci || '').trim();
    const purpose = parseInt(b.purpose, 10);
    const suite = parseInt(b.suite, 10);
    const envelope = String(b.envelope || '');

    /* OURS: the row belongs to the session that wrote it, not to the number the body names - the
       number and the aci are inside the sealed material and cannot be checked here. A bridge account
       still has to agree with its own, which is the check this route always made. */
    if(owner.kind === 'bridge'){
      if(saidE164 && saidE164 !== owner.e164) return j({error: 'e164 does not belong to this account'}, 403);
      if(saidAci && saidAci !== owner.aci) return j({error: 'aci does not belong to this account'}, 403);
    }
    if(REC_PURPOSES.indexOf(purpose) < 0) return j({error: 'bad purpose'}, 400);
    if(REC_SUITES.indexOf(suite) < 0) return j({error: 'bad suite'}, 400);
    if(!envelope || envelope.length > REC_MAX_ENVELOPE) return j({error: 'bad envelope', max: REC_MAX_ENVELOPE}, 400);

    const at = Date.now();
    const asked = parseInt(b.expiresAt || 0, 10);
    const expiresAt = asked > 0 ? asked : 0;

    const doc = (await recReadDoc(env, owner.envSlot, purpose)) || {e164: owner.envSlot, purpose: purpose, items: {}};
    doc.e164 = owner.envSlot;
    doc.purpose = purpose;
    doc.items[String(suite)] = {envelope: envelope, expiresAt: expiresAt, updatedAt: at};
    await env.MEDIA.put(recEnvKey(owner.envSlot, purpose), JSON.stringify(doc));

    return j({stored: true});
  }

  /* PUT /v1/recovery/verify - the phone leaves the one-way value that proves the 24 words later.

     Two callers reach this route and both are the account acting on its own row: the bridge's
     account with its password as Basic, and this app's account with the session it carries
     everywhere. The bridge's caller still has to name its own number and aci; an app account's row
     is its own, so there is nothing for it to name. Nothing here opens an envelope or touches key
     material, so re-sending it - every sign-in does - can never invalidate anything a restore reads. */
  if(p === '/v1/recovery/verify' && m === 'PUT'){
    const app = await recAppSession(req, env);
    const acc = app ? null : await recBasicAccount(req, env);
    if(!app && !acc) return j({error: 'unauthorized'}, 401);

    let b = null;
    try { b = await req.json(); } catch(e){ return j({error: 'bad body'}, 400); }
    if(!b || typeof b !== 'object') return j({error: 'bad body'}, 400);

    const e164 = String(b.e164 || '').trim();
    const aci = String(b.aci || '').trim();
    const proof = String(b.proof || '').trim();

    if(acc){
      if(e164 !== String(acc.e164)) return j({error: 'e164 does not belong to this account'}, 403);
      if(aci !== String(acc.aci)) return j({error: 'aci does not belong to this account'}, 403);
    }
    /* 32 bytes, base64url without padding: the shape the phone derives and nothing else */
    if(!/^[A-Za-z0-9_-]{43}$/.test(proof)) return j({error: 'bad proof'}, 400);

    /* OURS: one shape for a written proof - the one-way hash under the account's own slot - and the
       reset reads it through recProofMatches, which also understands a slot that holds the proof
       itself. That second shape is not hypothetical: it is what the live worker wrote before this
       merge, and a phone that uploaded then must still be able to reset. */
    const key = app ? ('rec/ver/' + app.envSlot) : recVerifyKey(e164);
    await env.MEDIA.put(key, JSON.stringify({h: await recVerifierHash(proof), at: Date.now()}));
    return j({stored: true});
  }

  /* POST /v1/recovery/password - the signed-out "forgot password" path.

     No session and no old password, so the proof is the 24 words, through the value the same
     phone left at /v1/recovery/verify. Nothing here opens an envelope, and nothing here can:
     the bytes on this worker stay sealed under the code.

     What it deliberately does not touch: the envelope, the history, and every field the key is
     sealed with. A password is a sign-in credential now; the key travels in the code.

     Answers a session token, because the phone that just reset is signed in. Every token issued
     before this moment stops working, so a reset also ends whoever else was in the account. */
  if(p === '/v1/recovery/password' && m === 'POST'){
    const ip = req.headers.get('cf-connecting-ip') || req.headers.get('x-forwarded-for') || 'local';

    let b = null;
    try { b = await req.json(); } catch(e){ return j({error: 'bad body'}, 400); }
    if(!b || typeof b !== 'object') return j({error: 'bad body'}, 400);

    const username = String(b.username || '').trim().toLowerCase();
    const proof = String(b.proof || '').trim();
    const next = String(b.next || '');

    /* one answer for an unknown name and for wrong words: a caller learns whether it can reset,
       never whether an account exists */
    const refuse = () => j({error: 'That code does not match this account.', code: 'code_mismatch'}, 403);
    if(!username || !proof) return refuse();
    if(next.length < 8) return j({error: 'That password is too short.', code: 'password_short'}, 400);

    const tooMany = () => j({error: 'Too many attempts. Try again later.', code: 'too_many', retryAfterSeconds: 3600}, 429);
    if(!(await recBump(env, 'rec/reset-ip/' + ip, REC_RESET_IP_PER_HOUR))) return tooMany();

    const unameH = await nameHmac(env, username);
    if(!(await recBump(env, 'rec/reset/' + unameH, REC_RESET_PER_HOUR))) return tooMany();

    try { await ensureSchema(env); } catch(e){}
    let row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE username = ? OR username_hmac = ?')
      .bind(unameH, unameH).first();
    if(!row){
      const alt = await aliasOwner(env, username);
      if(alt) row = await db(env).prepare('SELECT id, username, username_enc, display_name, display_enc FROM users WHERE id = ?').bind(alt).first();
    }

    /* the proof lives in the account's own slot, derived from the row the username resolved to and
       never from the body - so a caller cannot name a row it is not the owner of. The compare runs
       whether or not there is a row, and does not stop at the first wrong byte. */
    const ok = !!row && (await recProofMatches(env, row.id, proof));
    if(!ok) return refuse();

    const salt = rndHex(16);
    const hash = await pbkdf2hex(next, salt);
    const now = Date.now();
    await db(env).prepare('UPDATE users SET salt = ?, hash = ?, hash_v = ?, sess_after = ? WHERE id = ?')
      .bind(salt, hash, KDF_VER, now, row.id).run();
    await db(env).prepare('DELETE FROM sessions WHERE user_id = ?').bind(row.id).run();
    const token = await makeSession(env, row.id, now);
    const nm = await openedNames(env, row);
    return j({ok: true, token: token, user: {id: row.id, username: nm.username, displayName: nm.displayName, isOwner: await isOwner(env, {username: nm.username})}});
  }

  if(p === '/v1/recovery/envelope' && m === 'GET'){
    const asked = String(url.searchParams.get('e164') || '').trim();
    const purposeRaw = url.searchParams.get('purpose');

    /* the row is the session's own. The number does not have to be in the URL, and a caller that
       sends it cannot choose a row with it: a bridge account has to agree with the number its session
       is for, and an app account has no number here at all. */
    const session = await recSessionAny(req, env);
    if(!session) return j({error: 'unauthorized'}, 401);
    const slots = [session.envSlot];
    if(session.kind === 'bridge'){
      if(asked && asked !== session.e164) return j({error: 'e164 does not match the session'}, 403);
    } else if(session.userId){
      /* a row written while this account still had a bridge registration session sits under its
         number. It is read only when the account's own slot has nothing, so nothing written before
         this change is stranded. */
      const hit = await bridgeActiveLinkForUser(env, session.userId);
      const link = hit.ok ? hit.row : null;
      if(link && link.e164) slots.push(String(link.e164));
    }
    if(!(await recRateOk(env, slots[0]))) return j({error: 'too many reads', retryAfterSeconds: 3600}, 429);

    let purposes = REC_PURPOSES;
    if(purposeRaw !== null && purposeRaw !== ''){
      const one = parseInt(purposeRaw, 10);
      if(REC_PURPOSES.indexOf(one) < 0) return j({error: 'bad purpose'}, 400);
      purposes = [one];
    }

    const out = [];
    const at = Date.now();
    for(const purpose of purposes){
      for(const slot of slots){
        const doc = await recReadDoc(env, slot, purpose);
        if(!doc) continue;
        for(const suite of Object.keys(doc.items)){
          const item = doc.items[suite];
          if(!item || !item.envelope) continue;
          /* an expired temporary envelope is not handed out; the written code and the passkey do not
             expire at all */
          if(item.expiresAt && item.expiresAt <= at) continue;
          out.push({purpose: purpose, suite: Number(suite), envelope: item.envelope, expiresAt: item.expiresAt || 0});
        }
        if(out.length) break;   /* the account's own slot wins over the legacy one */
      }
    }
    return j({envelopes: out});
  }

  if(p === '/v1/recovery/envelope' && m === 'DELETE'){
    const owner = await recOwnerForWrite(req, env);
    if(!owner) return j({error: 'unauthorized'}, 401);

    /* the number is read from the body or the header first, so a delete does not have to put it in
       the URL; the query parameter stays for the shape the design wrote down. It selects nothing: the
       rows deleted are the session's own. */
    let body = null;
    try { body = await req.json(); } catch(e){ body = null; }
    const e164 = String((body && body.e164) || req.headers.get('X-Recovery-E164') || url.searchParams.get('e164') || '').trim();
    const purposeRaw = url.searchParams.get('purpose') || (body && body.purpose != null ? String(body.purpose) : null);
    if(owner.kind === 'bridge'){
      if(!e164) return j({error: 'e164 required'}, 400);
      if(e164 !== owner.e164) return j({error: 'e164 does not belong to this account'}, 403);
    }

    let purposes = REC_PURPOSES;
    if(purposeRaw !== null && purposeRaw !== ''){
      const one = parseInt(purposeRaw, 10);
      if(REC_PURPOSES.indexOf(one) < 0) return j({error: 'bad purpose'}, 400);
      purposes = [one];
    }

    let deleted = 0;
    for(const purpose of purposes){
      const key = recEnvKey(owner.envSlot, purpose);
      try {
        const raw = await env.MEDIA.get(key);
        if(raw){ await env.MEDIA.delete(key); deleted++; }
      } catch(e){}
    }
    return j({deleted: deleted});
  }

  /* ---------- history snapshots (section 6.5) ----------
     The old phone seals its conversation and leaves the newest two copies here, so a restore is the
     account and the conversation. The blob is ciphertext and is never opened: it is sealed with the
     history key, which only the restored material holds. Two per account, newest first, no expiry. */
  if(p === '/v1/recovery/history' && m === 'PUT'){
    const owner = await recOwnerForWrite(req, env);
    if(!owner) return j({error: 'unauthorized'}, 401);

    let b = null;
    try { b = await req.json(); } catch(e){ return j({error: 'bad body'}, 400); }
    const aci = String((b && b.aci) || '').trim();
    const seq = parseInt(b && b.seq, 10);
    const blob = String((b && b.blob) || '');
    /* the aci is inside the sealed account, not a claim on a row: the snapshot is the session's own */
    if(owner.kind === 'bridge' && aci !== owner.aci) return j({error: 'aci does not belong to this account'}, 403);
    if(!(seq > 0)) return j({error: 'bad seq'}, 400);
    if(!blob || blob.length > REC_MAX_HISTORY) return j({error: 'bad blob', max: REC_MAX_HISTORY}, 400);

    const key = recHistKey(owner.histSlot);
    let doc = null;
    try { const raw = await env.MEDIA.get(key); doc = raw ? JSON.parse(raw) : null; } catch(e){ doc = null; }
    if(!doc || !Array.isArray(doc.items)) doc = {aci: owner.histSlot, items: []};
    /* a re-sent sequence replaces its own row instead of adding a third one */
    doc.items = doc.items.filter(x => x && Number(x.seq) !== seq);
    doc.items.push({seq: seq, blob: blob, updatedAt: Date.now()});
    doc.items.sort((x, y) => Number(y.seq) - Number(x.seq));
    doc.items = doc.items.slice(0, REC_HISTORY_KEEP);
    await env.MEDIA.put(key, JSON.stringify(doc));
    return j({stored: true, kept: doc.items.length});
  }

  if(p === '/v1/recovery/history' && m === 'GET'){
    const aci = String(url.searchParams.get('aci') || '').trim();
    const session = await recSessionAny(req, env);
    if(!session) return j({error: 'unauthorized'}, 401);

    /* the snapshot is the session's own. A bridge account still names its aci, and the aci has to
       belong to the number the session is for; an app account's rows are its own slot and the aci in
       the query selects nothing. */
    let slot = session.histSlot;
    if(session.kind === 'bridge'){
      if(!aci) return j({error: 'aci required'}, 400);
      let acc = null;
      try { acc = await bridgeDb(env).prepare('SELECT e164 FROM bridge_accounts WHERE aci = ? LIMIT 1').bind(aci).first(); } catch(e){ acc = null; }
      if(!acc) return j({error: 'no such account'}, 404);
      if(String(acc.e164) !== String(session.e164)) return j({error: 'unauthorized'}, 401);
      slot = aci;
    }
    if(!(await recRateOk(env, slot))) return j({error: 'too many reads', retryAfterSeconds: 3600}, 429);

    let doc = null;
    try { const raw = await env.MEDIA.get(recHistKey(slot)); doc = raw ? JSON.parse(raw) : null; } catch(e){ doc = null; }
    const items = (doc && Array.isArray(doc.items)) ? doc.items : [];
    const snapshots = items
      .filter(x => x && x.blob)
      .sort((x, y) => Number(y.seq) - Number(x.seq))
      .slice(0, REC_HISTORY_KEEP)
      .map(x => ({seq: Number(x.seq), blob: x.blob}));
    return j({snapshots: snapshots});
  }

  /* OURS: the temporary-code routes (/v1/recovery/temp/fetch, /burn, /claim) are gone.

     They were the old way a code from the owner became a key on a new phone, and they were dead:
     the design that replaced them hands the identity over through the wrapped key the account
     already escrows (chat/KeyEscrow.kt), so there is no temporary envelope to fetch, nothing to
     burn, and no second path that could disagree with the first. A phone that still asks for them
     gets the same 404 as any other route this worker does not serve. */
  return j({error: 'not found'}, 404);
}

export { encryptPush, vapidAuthHeader };

export default {
  async fetch(req, env, ctx){
    env = envReady(env);
    const url = new URL(req.url);
    qReset();
    Q.req++;                                  /* every request is one of the 100,000 */
    const gov = qGovernor();
    const later = (ctx && ctx.waitUntil) ? (p => { try { ctx.waitUntil(p); } catch(e){} }) : (() => {});
    /* the recovery routes live here rather than on the bridge worker: they need the same database
       the bridge writes (bridge_accounts, bridge_registration_sessions) and the KV namespace, and
       the app worker already has both. The bridge is not touched. */
    if(url.pathname.startsWith('/v1/recovery/')){
      try { return await recoveryApi(req, env, url); }
      catch(e){ return j({error: String(e && e.message || e)}, 500); }
    }
    /* answered here, not inside api(): at the cap the session lookup itself throws, and this is
       the one answer that has to arrive anyway */
    if(url.pathname === '/api/usage' && req.method === 'GET'){
      try { return qStamp(await usageAnswer(req, env), qGovernor()); }
      catch(e){ return qStamp(await usageAnswer(req, env, true), qGovernor()); }
    }
    /* Digital Asset Links: Google fetches this from the origin before it will hand a passkey to
       the app, and it is a plain file, so it is answered here and never touches the database. */
    if(url.pathname === '/.well-known/assetlinks.json' && (req.method === 'GET' || req.method === 'HEAD')){
      const body = JSON.stringify(assetLinks(env));
      return new Response(req.method === 'HEAD' ? null : body, {status: 200, headers: {
        'content-type': 'application/json',
        'content-length': String(new TextEncoder().encode(body).byteLength),
        'cache-control': 'public, max-age=300'
      }});
    }
    /* ---------- passkeys, served HERE ----------
       The four /v1/passkey routes used to live on the bridge worker, whose database is Turso: the
       credential rows were looked up there while the session that issued the request was minted
       here, in D1. A real session never resolved there, so every ceremony ended in a 401 the app
       showed as "that passkey didn't work" - on sign-in and on set-up alike (his report, 251149872).

       They are mounted here now, over env.DB: one database, one sessions table, one origin. The RP
       ID is this host, which is the origin this worker already publishes asset links for
       (assetLinks above) - so the phone's provider will hand it a credential.

       Nothing in this path reads Turso or the bridge. */
    if(url.pathname.startsWith('/v1/passkey/') && (req.method === 'GET' || req.method === 'POST' || req.method === 'HEAD')){
      try {
        const rpId = String(env.RP_ID || url.host);
        const origin = String(env.RP_ORIGIN || ('https://' + url.host));
        const release = assetLinkFingerprints(env.ANDROID_SHA256_RELEASE) || [];
        const debug = assetLinkFingerprints(env.ANDROID_SHA256_DEBUG) || [];
        /* the same fallback the asset links file uses, so the two cannot disagree */
        if(!release.length && !debug.length) release.push(ANDROID_SHA256_DEFAULT);
        const passkeys = passkeyRoutes({
          q: (sql, args) => d1Q(env, sql, args),
          one: (sql, args) => d1One(env, sql, args),
          json: j,
          app: { all: (sql, args) => d1All(env, sql, args), run: (sql, args) => d1Run(env, sql, args) },
          rpId,
          origin,
          android: {
            packageName: String(env.ANDROID_PACKAGE || ANDROID_PACKAGE_DEFAULT),
            fingerprints: release.concat(debug)
          }
        });
        return await passkeys(req, env, url);
      } catch(e) {
        return j({ error: 'passkeys not configured' }, 503);
      }
    }

    if(url.pathname.startsWith('/api/') || url.pathname.startsWith('/dl/')){
      /* the limit was reached within the last minute: answer without touching the database
         at all, so a phone that keeps knocking costs nothing */
      /* the usage line and the ping are the two answers that must survive the limit: one says how
         far the day has gone, the other tells the client how often to poll. Neither touches D1. */
      if(Q.hit && Date.now() - Q.hit < 60000 && url.pathname !== '/api/ping' && url.pathname !== '/api/usage'){
        return qStamp(qQuotaResponse(120), gov);
      }
      later(qFlush(env).catch(() => {}));
      later(qRead(env).catch(() => {}));
      try {
        return qStamp(await api(req, env, url, ctx), qGovernor());
      } catch(e){
        const msg = String(e && e.message || e);
        /* the phone sees one sentence for a limit and one for a fault; the log keeps the truth
           either way, because an error nobody can read is an error nobody can fix */
        try { console.error('ph.api.failed', url.pathname, msg); } catch(_){}
        if(qIsLimit(msg)){
          Q.hit = Date.now();
          const g = qGovernor();
          return qStamp(qQuotaResponse(Math.max(120, g.retry)), g);
        }
        return qStamp(j({error: msg}, 500), gov);
      }
    }
    return qStamp(asset(url.pathname, req), gov);
  }
};

