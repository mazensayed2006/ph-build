/* api/[...path].mjs — the standby: the same worker file, on Vercel, reading the same database.

   Why this exists: the Workers free plan allows 100,000 requests a day for the whole account.
   When that allowance is gone the primary stops answering, and the phone falls back to this
   address. Both read and write the same D1 database - the primary through the binding, this
   one through the D1 REST API - so there is no second copy of anything, nothing to reconcile,
   and a message can never exist on one side only.

   Nothing in src/api.js is different here: it is the same file the worker is built from. The
   only work this file does is turn Vercel's Node request into a web Request, and the web
   Response back into what Vercel expects.

   Environment (set in the Vercel project, all of them are "Production" scope):
     D1_ACCOUNT_ID     the Cloudflare account id that owns the database
     D1_DATABASE_ID    the D1 database id
     D1_TOKEN          a Cloudflare API token with D1 Read + D1 Edit and Workers KV Storage Read + Edit
     KV_NAMESPACE_ID   the id of the KV namespace the worker calls MEDIA
     ADMIN_KEY         exactly the same value the worker has
     SESSION_KEY       exactly the same value the worker has (signs the session tokens)
     VAPID_PRIVATE, VAPID_PUBLIC, VAPID_SUB   the same push keys the worker has
     STANDBY_URL       this deployment's own URL, so /api/ping can hand it to the phone
     TG_TOKEN, TG_CHAT optional: the 70% / 90% usage alert on Telegram
*/
import worker from '../src/api.js';

export const config = {runtime: 'nodejs'};

export default async function handler(req, res){
  const proto = req.headers['x-forwarded-proto'] || 'https';
  const host = req.headers['x-forwarded-host'] || req.headers.host || 'localhost';
  const url = proto + '://' + host + (req.url || '/');

  const headers = new Headers();
  for(const k of Object.keys(req.headers)){
    const v = req.headers[k];
    if(v == null) continue;
    if(Array.isArray(v)) v.forEach(x => headers.append(k, x));
    else headers.append(k, v);
  }

  const method = String(req.method || 'GET').toUpperCase();
  let body;
  if(method !== 'GET' && method !== 'HEAD'){
    const chunks = [];
    for await (const c of req) chunks.push(c);
    if(chunks.length) body = Buffer.concat(chunks);
  }

  /* the long poll holds a request open for up to twenty seconds; Vercel's own limit is what
     vercel.json raises, not this file */
  const request = new Request(url, {method: method, headers: headers, body: body});
  const ctx = {waitUntil: function(p){ try { Promise.resolve(p).catch(() => {}); } catch(e){} }};

  let out;
  try {
    out = await worker.fetch(request, process.env, ctx);
  } catch(e){
    res.statusCode = 500;
    res.setHeader('content-type', 'application/json; charset=utf-8');
    res.end(JSON.stringify({error: String(e && e.message || e)}));
    return;
  }

  res.statusCode = out.status;
  out.headers.forEach(function(v, k){ try { res.setHeader(k, v); } catch(e){} });
  const buf = Buffer.from(await out.arrayBuffer());
  res.end(buf);
}
