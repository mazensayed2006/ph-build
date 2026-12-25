/* ---------- the bucket behind the store ----------
 *
 * `api.js` asks one question: "which bucket holds this key?". The answer used to be "the R2
 * binding, or nothing"; it can now also be Backblaze B2 over its S3-compatible API (10 GB free, no
 * card, private bucket), and B2 wins when it is configured.
 *
 * The three methods this exposes are the ones the R2 binding has and the rest of the store already
 * calls - get / put / delete, with `get` answering an object that has `text()`, `arrayBuffer()` and
 * `httpMetadata.contentType`. Nothing above this file changes: the piece splitting, the KV
 * fallback and the one-way migration in `mStoreGetMeta` all still run, whichever bucket answers.
 *
 * Configuration, from the worker's environment, never from the repo:
 *   B2_KEY_ID     the application key id
 *   B2_APP_KEY    the application key
 *   B2_BUCKET     the private bucket's name
 *   B2_ENDPOINT   for example https://s3.us-west-004.backblazeb2.com
 *
 * With any of the four missing, the answer is the R2 binding if one is bound and KV otherwise:
 * deploying this file without the keys changes nothing, which is what makes it safe to ship before
 * the bucket exists.
 *
 * Ciphertext in, ciphertext out. The page seals a file before it uploads it, so every value here is
 * already encrypted; `content-type` is carried as object metadata so a download can hand it back,
 * and the bytes are never inspected, re-encoded or rewritten.
 */

const B2_PREFIXES = ['m/', 'p/', 'dl/'];

const B2_CACHE = new WeakMap();

function b2Configured(env){
  return !!(env && env.B2_KEY_ID && env.B2_APP_KEY && env.B2_BUCKET && env.B2_ENDPOINT);
}

/* the bucket for this key, or null when the key belongs on KV (config, backups, keys) */
function bucketFor(env, key){
  if(!env) return null;
  let prefixed = false;
  for(const p of B2_PREFIXES){ if(String(key).indexOf(p) === 0){ prefixed = true; break; } }
  if(!prefixed) return null;
  if(b2Configured(env)) return b2Bucket(env);
  return env.MEDIA_BUCKET || null;
}

/* one adapter per request environment, so the signing setup is not rebuilt per call */
function b2Bucket(env){
  const cached = B2_CACHE.get(env);
  if(cached) return cached;
  const bucket = {
    get: (key) => b2Get(env, key),
    put: (key, value, opts) => b2Put(env, key, value, opts),
    delete: (key) => b2Delete(env, key)
  };
  B2_CACHE.set(env, bucket);
  return bucket;
}

/* ---------- S3 against B2 ----------
 * SigV4 by hand: a worker has no node_modules, and pulling a signer in would be a build step for
 * forty lines of HMAC. `crypto.subtle` is the platform's own.
 */

const S3_ENC = new TextEncoder();

function s3Hex(bytes){
  let out = '';
  for(const b of new Uint8Array(bytes)) out += b.toString(16).padStart(2, '0');
  return out;
}

async function s3Sha256(bytes){
  return new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
}

async function s3Hmac(keyBytes, message){
  const key = await crypto.subtle.importKey('raw', keyBytes, {name: 'HMAC', hash: 'SHA-256'}, false, ['sign']);
  const data = typeof message === 'string' ? S3_ENC.encode(message) : message;
  return new Uint8Array(await crypto.subtle.sign('HMAC', key, data));
}

/* the region is the second label of the endpoint: s3.us-west-004.backblazeb2.com -> us-west-004 */
function s3Region(endpoint){
  try { return new URL(endpoint).hostname.split('.')[1] || 'us-east-1'; }
  catch(e){ return 'us-east-1'; }
}

/* 2026-12-22T09:00:00.000Z -> 20261222T090000Z */
function s3AmzDate(now){
  return new Date(now).toISOString().replace(/[:-]|\.\d{3}/g, '');
}

/* encodeURIComponent leaves ! ' ( ) * alone and S3's canonical URI does not; the signature is over
   this string, so a key that signs one way and is fetched another comes back 403 */
function s3Encode(part){
  return encodeURIComponent(part).replace(/[!'()*]/g, c => '%' + c.charCodeAt(0).toString(16).toUpperCase());
}

/* the path of one object, path-style, every segment encoded but the separators kept */
function s3Path(bucket, key){
  const parts = String(key).split('/').map(s3Encode);
  return '/' + s3Encode(bucket) + '/' + parts.join('/');
}

/*
 * The signature, split out of the request so it can be checked against a published vector without
 * a network: same inputs, same signature.
 *
 *   method, path, query, headers (lowercase names), payloadHash, keyId, appKey, region, amzDate
 *
 * Returns the headers to send, including Authorization.
 */
async function s3Sign(opts){
  const headers = Object.assign({}, opts.headers || {});
  headers['x-amz-content-sha256'] = opts.payloadHash;
  headers['x-amz-date'] = opts.amzDate;

  const names = Object.keys(headers).map(h => h.toLowerCase()).sort();
  const canonicalHeaders = names.map(n => n + ':' + String(headers[n]).trim() + '\n').join('');
  const signedHeaders = names.join(';');

  const canonicalRequest = [
    opts.method,
    opts.path,
    opts.query || '',
    canonicalHeaders,
    signedHeaders,
    opts.payloadHash
  ].join('\n');

  const dateStamp = opts.amzDate.slice(0, 8);
  const scope = dateStamp + '/' + opts.region + '/s3/aws4_request';
  const stringToSign = [
    'AWS4-HMAC-SHA256',
    opts.amzDate,
    scope,
    s3Hex(await s3Sha256(S3_ENC.encode(canonicalRequest)))
  ].join('\n');

  let signingKey = await s3Hmac(S3_ENC.encode('AWS4' + opts.appKey), dateStamp);
  signingKey = await s3Hmac(signingKey, opts.region);
  signingKey = await s3Hmac(signingKey, 's3');
  signingKey = await s3Hmac(signingKey, 'aws4_request');
  const signature = s3Hex(await s3Hmac(signingKey, stringToSign));

  const out = Object.assign({}, headers);
  out['authorization'] = 'AWS4-HMAC-SHA256 Credential=' + opts.keyId + '/' + scope +
    ', SignedHeaders=' + signedHeaders + ', Signature=' + signature;
  return out;
}

/* one signed request. `body` is a Uint8Array or null. */
async function s3Request(env, method, key, body, extraHeaders){
  const endpoint = String(env.B2_ENDPOINT).replace(/\/+$/, '');
  const host = new URL(endpoint).host;
  const payloadHash = s3Hex(await s3Sha256(body || new Uint8Array(0)));
  const headers = Object.assign({host: host}, extraHeaders || {});
  const signed = await s3Sign({
    method: method,
    path: s3Path(env.B2_BUCKET, key),
    query: '',
    headers: headers,
    payloadHash: payloadHash,
    keyId: env.B2_KEY_ID,
    appKey: env.B2_APP_KEY,
    region: s3Region(endpoint),
    amzDate: s3AmzDate(Date.now())
  });

  const send = {};
  for(const name of Object.keys(signed)){
    if(name === 'host') continue;              /* fetch sets it from the url */
    send[name] = signed[name];
  }
  const init = {method: method, headers: send};
  if(body) init.body = body;
  return await fetch(endpoint + s3Path(env.B2_BUCKET, key), init);
}

/* a value as bytes: a string is UTF-8, an ArrayBuffer is itself, a view is its bytes */
function s3Bytes(value){
  if(value === null || value === undefined) return new Uint8Array(0);
  if(typeof value === 'string') return S3_ENC.encode(value);
  if(value instanceof ArrayBuffer) return new Uint8Array(value);
  if(ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
  return S3_ENC.encode(String(value));
}

async function b2Put(env, key, value, opts){
  const body = s3Bytes(value);
  const ct = opts && opts.httpMetadata && opts.httpMetadata.contentType;
  const headers = ct ? {'x-amz-meta-ct': String(ct)} : {};
  const res = await s3Request(env, 'PUT', key, body, headers);
  if(!res.ok){
    const text = await res.text().catch(() => '');
    throw new Error('b2 put ' + res.status + ' ' + text.slice(0, 120));
  }
}

/* The R2 object the store expects: text(), arrayBuffer(), httpMetadata.contentType. The body is
   read once and both readers hand back what was read - a piece is at most 20 MB and the caller was
   going to read all of it anyway. */
async function b2Get(env, key){
  const res = await s3Request(env, 'GET', key, null, {});
  if(res.status === 404) return null;
  if(!res.ok){
    const text = await res.text().catch(() => '');
    throw new Error('b2 get ' + res.status + ' ' + text.slice(0, 120));
  }
  const contentType = res.headers.get('x-amz-meta-ct') || res.headers.get('content-type') || 'application/octet-stream';
  const bytes = await res.arrayBuffer();
  return {
    httpMetadata: {contentType: contentType},
    text: async () => new TextDecoder().decode(bytes),
    arrayBuffer: async () => bytes
  };
}

async function b2Delete(env, key){
  const res = await s3Request(env, 'DELETE', key, null, {});
  /* S3 answers 204; 404 means it was already gone, which the R2 binding also treats as success */
  if(!res.ok && res.status !== 404){
    const text = await res.text().catch(() => '');
    throw new Error('b2 delete ' + res.status + ' ' + text.slice(0, 120));
  }
}
