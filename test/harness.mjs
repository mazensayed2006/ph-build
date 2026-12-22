/* test/harness.mjs — the worker, running against a real SQLite database in memory.

   The point is the counters: every statement the worker prepares is counted, so "how much
   does one request cost the database" is a measurement instead of a guess. Nothing here
   talks to Cloudflare; the D1 binding, the KV namespace and the waitUntil context are
   small shims with the same shape. */
import { DatabaseSync } from 'node:sqlite';

export function makeEnv(){
  const sql = new DatabaseSync(':memory:');
  const kv = new Map();
  const stats = {prepare: 0, run: 0, all: 0, first: 0};
  const fail = {on: false, msg: 'D1_ERROR: Exceeded maximum allowed rows read per day'};

  function stmt(sqlText, params){
    const self = {
      bind: function(){ return stmt(sqlText, Array.prototype.slice.call(arguments)); },
      all: function(){
        stats.prepare++; stats.all++;
        if(fail.on) throw new Error(fail.msg);
        const rows = sql.prepare(sqlText).all(...params);
        return Promise.resolve({results: rows, meta: {}});
      },
      first: function(){
        stats.prepare++; stats.first++;
        if(fail.on) throw new Error(fail.msg);
        const rows = sql.prepare(sqlText).all(...params);
        return Promise.resolve(rows.length ? rows[0] : null);
      },
      run: function(){
        stats.prepare++; stats.run++;
        if(fail.on) throw new Error(fail.msg);
        const r = sql.prepare(sqlText).run(...params);
        return Promise.resolve({results: [], meta: {changes: Number(r.changes), last_row_id: Number(r.lastInsertRowid)}});
      }
    };
    return self;
  }

  const env = {
    DB: {prepare: function(text){ return stmt(text, []); }},
    MEDIA: {
      get: function(k){ return Promise.resolve(kv.has(k) ? kv.get(k) : null); },
      put: function(k, v){ kv.set(k, v); return Promise.resolve(); },
      delete: function(k){ kv.delete(k); return Promise.resolve(); },
      getWithMetadata: function(k){ return Promise.resolve({value: kv.has(k) ? kv.get(k) : null, metadata: null}); }
    },
    ADMIN_KEY: 'test-admin-key',
    VAPID_PUBLIC: 'x',
    VAPID_PRIVATE: JSON.stringify({kty: 'EC', crv: 'P-256', x: 'x', y: 'y', d: 'd'})
  };

  const pending = [];
  const ctx = {waitUntil: function(p){ try { pending.push(p); } catch(e){} }};

  return {
    env: env,
    ctx: ctx,
    stats: stats,
    fail: fail,
    sql: sql,
    settle: async function(){
      while(pending.length){ const p = pending.shift(); try { await p; } catch(e){} }
    },
    reset: function(){ stats.prepare = stats.run = stats.all = stats.first = 0; }
  };
}

/* one call through the worker exactly as the edge would make it */
export async function call(worker, h, path, opts){
  opts = opts || {};
  const headers = Object.assign({}, opts.headers || {});
  if(opts.token) headers.authorization = 'Bearer ' + opts.token;
  if(opts.body) headers['content-type'] = 'application/json';
  const req = new Request('https://phone.example' + path, {
    method: opts.method || (opts.body ? 'POST' : 'GET'),
    headers: headers,
    body: opts.body ? JSON.stringify(opts.body) : undefined
  });
  const t0 = Date.now();
  const res = await worker.fetch(req, h.env, h.ctx);
  const text = await res.text();
  await h.settle();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch(e){ data = null; }
  return {status: res.status, headers: res.headers, text: text, bytes: Buffer.byteLength(text), ms: Date.now() - t0, data: data};
}

export function loadWorker(path){
  return import(path || '../src/api.js').then(m => m.default);
}
