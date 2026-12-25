/* bridge/webauthn.js — WebAuthn (passkeys) for the bridge worker.

   Five routes, and nothing else: registration options, registration verification, login options,
   login verification, and the status the settings page reads. The RP ID is the worker's own host, which is on the public suffix list, so a
   credential is scoped to that host and cannot be replayed at another origin.

   The module is deliberately a module: it takes the bridge's own helpers (q, one, json) as an
   argument instead of reaching for globals, so it can be mounted in bridge.js with one import and
   four lines, and exercised in a test without a worker at all.

     const wa = passkeyRoutes({q, one, json, rpId: env.RP_ID, origin: env.RP_ORIGIN});
     if (path.startsWith('/v1/passkey/')) return wa(req, env, url);

   Nothing here logs or returns a phone number: a credential belongs to an account row, and the
   answers name it by user id only.
*/

/* ---------- small helpers ---------- */

const enc = new TextEncoder();

export function b64uToBytes(s) {
  const t = String(s || '').replace(/-/g, '+').replace(/_/g, '/');
  const pad = t.length % 4 ? '='.repeat(4 - (t.length % 4)) : '';
  const bin = atob(t + pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

export function bytesToB64u(b) {
  const u = new Uint8Array(b);
  let bin = '';
  for (let i = 0; i < u.length; i++) bin += String.fromCharCode(u[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function sha256(bytes) {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
}

function sameBytes(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

function randomBytes(n) {
  const b = new Uint8Array(n);
  crypto.getRandomValues(b);
  return b;
}

/* ---------- a minimal CBOR reader ----------
   Enough of RFC 8949 for what WebAuthn actually puts on the wire: unsigned ints, byte strings,
   text strings, arrays, maps, tags, and the three simple values that appear in an attestation
   object. Anything else is refused rather than guessed at. */
export function cborDecode(buf) {
  const u = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
  let at = 0;

  function head() {
    const first = u[at++];
    const major = first >> 5;
    const info = first & 0x1f;
    let value;
    if (info < 24) value = info;
    else if (info === 24) value = u[at++];
    else if (info === 25) { value = (u[at] << 8) | u[at + 1]; at += 2; }
    else if (info === 26) { value = ((u[at] << 24) >>> 0) + (u[at + 1] << 16) + (u[at + 2] << 8) + u[at + 3]; at += 4; }
    else if (info === 27) {
      let v = 0;
      for (let i = 0; i < 8; i++) v = v * 256 + u[at + i];
      at += 8; value = v;
    } else throw new Error('cbor: bad length');
    return { major, value };
  }

  function item() {
    const { major, value } = head();
    if (major === 0) return value;
    if (major === 1) return -1 - value;
    if (major === 2) { const s = u.subarray(at, at + value); at += value; return s; }
    if (major === 3) { const s = u.subarray(at, at + value); at += value; return new TextDecoder().decode(s); }
    if (major === 4) { const out = []; for (let i = 0; i < value; i++) out.push(item()); return out; }
    if (major === 5) {
      const out = {};
      for (let i = 0; i < value; i++) {
        const k = item();
        out[typeof k === 'string' ? k : String(k)] = item();
      }
      return out;
    }
    if (major === 6) return item();          /* tag: the value is what we care about */
    if (major === 7) {
      if (value === 20) return false;
      if (value === 21) return true;
      if (value === 22) return null;
      throw new Error('cbor: unsupported simple value');
    }
    throw new Error('cbor: unsupported major type');
  }

  const out = item();
  if (at !== u.length) throw new Error('cbor: trailing bytes');
  return out;
}

/* ---------- COSE key -> SPKI ----------
   WebAuthn hands over a COSE_Key; crypto.subtle wants SPKI. Only the two algorithms the options
   advertise are accepted: ES256 (-7) on P-256, and RS256 (-257). */
function spkiFromCose(cose) {
  if (!cose || typeof cose !== 'object') throw new Error('cose: missing');
  const kty = cose[1], alg = cose[3];
  if (kty === 2 && alg === -7) {
    const x = cose[-2], y = cose[-3];
    if (!x || !y || x.length !== 32 || y.length !== 32) throw new Error('cose: bad ec point');
    /* SubjectPublicKeyInfo for id-ecPublicKey / prime256v1, with the uncompressed point */
    const prefix = Uint8Array.from([
      0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x02, 0x01,
      0x06, 0x08, 0x2a, 0x86, 0x48, 0xce, 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00, 0x04
    ]);
    const out = new Uint8Array(prefix.length + 64);
    out.set(prefix, 0);
    out.set(x, prefix.length);
    out.set(y, prefix.length + 32);
    return { spki: out, alg: -7 };
  }
  if (kty === 3 && alg === -257) {
    const n = cose[-1], e = cose[-2];
    if (!n || !e) throw new Error('cose: bad rsa key');
    const rsa = derSeq(derInt(n), derInt(e));
    const bitString = concatBytes(Uint8Array.from([0x00]), rsa);
    const algo = Uint8Array.from([
      0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00
    ]);
    const spki = derSeq(algo, derBitString(bitString));
    return { spki, alg: -257 };
  }
  throw new Error('cose: unsupported algorithm');
}

function concatBytes(...parts) {
  let n = 0;
  for (const p of parts) n += p.length;
  const out = new Uint8Array(n);
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
}

function derLen(n) {
  if (n < 0x80) return Uint8Array.from([n]);
  const bytes = [];
  let v = n;
  while (v > 0) { bytes.unshift(v & 0xff); v >>= 8; }
  return Uint8Array.from([0x80 | bytes.length, ...bytes]);
}

function der(tag, body) {
  return concatBytes(Uint8Array.from([tag]), derLen(body.length), body);
}

function derSeq(...parts) { return der(0x30, concatBytes(...parts)); }

function derInt(bytes) {
  let i = 0;
  while (i < bytes.length - 1 && bytes[i] === 0) i++;
  let v = bytes.subarray(i);
  if (v[0] & 0x80) v = concatBytes(Uint8Array.from([0x00]), v);
  return der(0x02, v);
}

function derBitString(bytes) { return der(0x03, bytes); }

/* ---------- the routes ---------- */

/* ninety days: the lifetime /api/login gives a session */
const SESSION_TTL_MS = 90 * 24 * 3600 * 1000;

const CHALLENGE_TTL_MS = 5 * 60 * 1000;

function hexToBytes(hex) {
  const clean = String(hex).replace(/:/g, '');
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) out[i] = parseInt(clean.substr(i * 2, 2), 16);
  return out;
}

export function passkeyRoutes({ q, one, json, rpId, origin, android, app }) {
  if (!rpId || !origin) throw new Error('passkeyRoutes needs rpId and origin');
  if (!app || typeof app.all !== 'function' || typeof app.run !== 'function') {
    throw new Error('passkeyRoutes needs the app database: app.all / app.run');
  }

  /* An Android app does not send an https origin: it sends android:apk-key-hash:<b64url(sha256 of
     the signing certificate DER)>. That is only acceptable for a certificate we already know, so
     the accepted values are derived from the fingerprint binding and nothing else - an arbitrary
     hash in a clientDataJSON is refused like any other wrong origin. */
  const pkg = android && android.packageName ? String(android.packageName) : '';
  const prints = ((android && android.fingerprints) || [])
    .map(f => String(f).trim().toUpperCase())
    .filter(f => /^([0-9A-F]{2}:){31}[0-9A-F]{2}$/.test(f));
  const androidOrigins = new Set(prints.map(f => 'android:apk-key-hash:' + bytesToB64u(hexToBytes(f))));

  const RP_HASH = async () => sha256(enc.encode(rpId));

  /* The tables, created on first use. The bridge owns no migration step: a worker that ships these
     routes creates what it needs once per isolate, and a database that cannot be reached keeps
     answering "not ready" rather than failing a request with a stack trace. Every statement is
     IF NOT EXISTS, so a database that already has them is untouched. */
  const SCHEMA = [
    `CREATE TABLE IF NOT EXISTS passkey_credentials (
       credential_id TEXT PRIMARY KEY,
       user_id       TEXT NOT NULL,
       public_key    TEXT NOT NULL,
       alg           INTEGER NOT NULL,
       sign_count    INTEGER NOT NULL DEFAULT 0,
       transports    TEXT,
       aaguid        TEXT,
       created_at    INTEGER NOT NULL,
       last_used_at  INTEGER
     )`,
    'CREATE INDEX IF NOT EXISTS idx_passkey_user ON passkey_credentials (user_id)',
    `CREATE TABLE IF NOT EXISTS passkey_challenges (
       id         TEXT PRIMARY KEY,
       kind       TEXT NOT NULL,
       challenge  TEXT NOT NULL,
       user_id    TEXT,
       expires_at INTEGER NOT NULL,
       used       INTEGER NOT NULL DEFAULT 0
     )`,
    'CREATE INDEX IF NOT EXISTS idx_passkey_challenge_exp ON passkey_challenges (expires_at)'
  ];

  /* one attempt per isolate, shared by every request it serves */
  let schemaReady = null;
  async function ensureSchema() {
    if (schemaReady) return schemaReady;
    schemaReady = (async () => {
      for (const stmt of SCHEMA) await q(stmt, []);
      return true;
    })().catch(() => { schemaReady = null; return false; });
    return schemaReady;
  }

  /* A deployment that has been given the routes but not yet the tables answers "not ready" instead
     of throwing: a 503 that names the missing step is worth more than a worker exception, and it
     tells a client nothing about the database. */
  async function saveChallenge(kind, userId) {
    const challenge = bytesToB64u(randomBytes(32));
    const id = bytesToB64u(randomBytes(18));
    const exp = Date.now() + CHALLENGE_TTL_MS;
    try {
      await q('INSERT INTO passkey_challenges (id, kind, challenge, user_id, expires_at, used) VALUES (?,?,?,?,?,0)',
        [id, kind, challenge, userId == null ? null : String(userId), exp]);
    } catch (e) {
      return null;
    }
    return { id, challenge, exp };
  }

  /* one use, and only inside its five minutes: the row is deleted the moment it is looked up */
  async function takeChallenge(id, kind) {
    const row = await one('SELECT id, kind, challenge, user_id, expires_at FROM passkey_challenges WHERE id = ?', [String(id || '')]);
    if (!row) return null;
    await q('DELETE FROM passkey_challenges WHERE id = ?', [row.id]);
    if (String(row.kind) !== kind) return null;
    /* an expired ceremony is the one failure worth naming: it tells the person to try again, and
       tells a caller nothing it did not already know */
    if (Number(row.expires_at) < Date.now()) return { expired: true };
    return row;
  }

  /* The codes a client may branch on. Everything that is about the credential itself is the same
     "unauthorized" on the wire: which check failed is not something an attacker should learn.
     Two are named because the screen has a different sentence for them and no other way to know:
     `expired` (start again) and `unknown credential` (nothing is registered here - set one up). */
  const NAMED_CODES = new Set(['expired', 'unknown credential']);
  const deny = (code) => json({ error: 'unauthorized', code: NAMED_CODES.has(code) ? code : 'unauthorized' }, 401);

  async function sweepChallenges() {
    try { await q('DELETE FROM passkey_challenges WHERE expires_at < ?', [Date.now()]); } catch (e) {}
  }

  /* the client data has to be the browser's own, for this ceremony, at this origin, with our
     challenge - compared as strings, never with startsWith */
  async function checkClientData(clientDataJSON, wantType, wantChallenge) {
    let data;
    try {
      data = JSON.parse(new TextDecoder().decode(b64uToBytes(clientDataJSON)));
    } catch (e) { return null; }
    if (!data || data.type !== wantType) return null;
    if (String(data.challenge) !== String(wantChallenge)) return null;
    const o = String(data.origin);
    if (o !== origin && !androidOrigins.has(o)) return null;
    return data;
  }

  function parseAuthData(authData) {
    const u = authData instanceof Uint8Array ? authData : new Uint8Array(authData);
    if (u.length < 37) return null;
    const rpIdHash = u.subarray(0, 32);
    const flags = u[32];
    const signCount = ((u[33] << 24) >>> 0) + (u[34] << 16) + (u[35] << 8) + u[36];
    let rest = u.subarray(37);
    let aaguid = null, credentialId = null, cose = null;
    if (flags & 0x40) {                      /* AT: attested credential data follows */
      if (rest.length < 18) return null;
      aaguid = rest.subarray(0, 16);
      const idLen = (rest[16] << 8) | rest[17];
      if (rest.length < 18 + idLen) return null;
      credentialId = rest.subarray(18, 18 + idLen);
      try { cose = cborDecode(rest.subarray(18 + idLen)); } catch (e) { return null; }
    }
    return { rpIdHash, flags, signCount, aaguid, credentialId, cose, raw: u };
  }

  /* The account a credential belongs to is the account whose session issued the request: a row in
     the app's own sessions table, the same token every /api/* call already carries. The identity is
     the app account id - never a phone number, never an e-mail, and never anything the client
     chooses: no user id, no phone and no name appears in a request body. */
  async function userIdFrom(req) {
    const h = req.headers.get('authorization') || '';
    const t = h.replace(/^Bearer\s+/i, '').trim();
    if (!t) return null;
    const rows = await app.all(
      'SELECT u.id AS id FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ? AND s.expires_at > ?',
      [t, Date.now()]);
    if (!rows || !rows.length) return null;
    return String(rows[0].id);
  }

  /* a session token in the shape /api/login mints: 32 random bytes, hex */
  function newSessionToken() {
    const b = randomBytes(32);
    let out = '';
    for (let i = 0; i < b.length; i++) out += (b[i] < 16 ? '0' : '') + b[i].toString(16);
    return out;
  }

  return async function handle(req, env, url) {
    try {
      return await route(req, env, url);
    } catch (e) {
      /* a deployment that has the routes but not the tables, or a database that is not answering,
         is "not ready" - never a stack trace, never a 500 with a body */
      return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);
    }
  };

  async function route(req, env, url) {
    const p = url.pathname;
    const m = req.method;

    /* Android fetches this before it will hand a credential to the app. An unenrolled deployment
       serves [] - the same answer an origin with no app gives - and never a half-filled entry. */
    if (p === '/.well-known/assetlinks.json' && (m === 'GET' || m === 'HEAD')) {
      const body = (pkg && prints.length)
        ? [{ relation: ['delegate_permission/common.get_login_creds', 'delegate_permission/common.handle_all_urls'],
             target: { namespace: 'android_app', package_name: pkg, sha256_cert_fingerprints: prints } }]
        : [];
      return json(body);
    }

    /* every route below reads or writes the two tables, so the tables come first */
    if (!(await ensureSchema())) return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);

    let body = {};
    if (m === 'POST') { try { body = await req.json(); } catch (e) { return json({ error: 'bad request', code: 'bad-request' }, 400); } }

    /* ---- registration options: the caller proves it owns the account first ---- */
    if (p === '/v1/passkey/register/options' && m === 'POST') {
      const userId = await userIdFrom(req);
      if (!userId) return deny();

      await sweepChallenges();
      const existing = await q('SELECT credential_id FROM passkey_credentials WHERE user_id = ?', [userId]);
      /* OURS: one credential per account.
         This account ended up with two because the phone ignored excludeCredentials (and, until the
         options carried it, there was nothing to ignore) - a second way in that the person never
         chose to have. The refusal lives here as well as on the way in, because this is the answer a
         screen can act on: it says the state instead of running a ceremony that will be turned down
         at the end. Removing the old one is the way through, and it is a route of its own. */
      if ((existing.rows || []).length > 0) return json({ error: 'already registered', code: 'already-registered' }, 409);
      const saved = await saveChallenge('register', userId);
      if (!saved) return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);
      const { id, challenge } = saved;

      return json({
        challengeId: id,
        publicKey: {
          challenge,
          rp: { id: rpId, name: 'Device Health' },
          user: { id: bytesToB64u(enc.encode(userId)), name: 'account', displayName: 'Device Health' },
          pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
          timeout: CHALLENGE_TTL_MS,
          attestation: 'none',
          authenticatorSelection: { residentKey: 'required', requireResidentKey: true, userVerification: 'preferred' },
          excludeCredentials: (existing.rows || []).map(r => ({ type: 'public-key', id: String(r.credential_id) }))
        }
      });
    }

    /* ---- registration verification ---- */
    if (p === '/v1/passkey/register/verify' && m === 'POST') {
      const taken = await takeChallenge(body.challengeId, 'register');
      if (!taken) return deny();
      if (taken.expired) return deny('expired');

      const data = await checkClientData(body.clientDataJSON, 'webauthn.create', taken.challenge);
      if (!data) return deny();

      let att;
      try { att = cborDecode(b64uToBytes(body.attestationObject)); } catch (e) { return deny(); }
      if (!att || typeof att !== 'object' || !att.authData) return deny();
      /* attestation "none" is what the options ask for: a statement of another format would mean
         the client ignored the request, and we do not verify formats we did not ask for */
      if (att.fmt && att.fmt !== 'none') return deny();

      const auth = parseAuthData(att.authData);
      if (!auth || !auth.credentialId || !auth.cose) return deny();
      if (!(auth.flags & 0x01)) return deny();       /* UP */
      if (!sameBytes(auth.rpIdHash, await RP_HASH())) return deny();

      let key;
      try { key = spkiFromCose(auth.cose); } catch (e) { return deny(); }

      const credentialId = bytesToB64u(auth.credentialId);
      const userId = String(taken.user_id);
      const now = Date.now();
      /* the same rule on the way in: an options call minted before it existed still verifies here,
         and it must not add a second row either */
      try {
        const have = await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', [userId]);
        if (Number((have && have.n) || 0) > 0) return json({ error: 'already registered', code: 'already-registered' }, 409);
      } catch (e) {}
      try {
        await q('INSERT INTO passkey_credentials (credential_id, user_id, public_key, alg, sign_count, transports, aaguid, created_at, last_used_at) VALUES (?,?,?,?,?,?,?,?,?)',
          [credentialId, userId, bytesToB64u(key.spki), key.alg, auth.signCount,
           Array.isArray(body.transports) ? body.transports.join(',') : '', bytesToB64u(auth.aaguid || new Uint8Array(16)), now, now]);
      } catch (e) {
        return json({ error: 'already registered', code: 'already-registered' }, 409);
      }
      return json({ ok: true, credentialId, userId });
    }

    /* ---- the credentials this account holds, and the way to take one away ----
       The status route answers one word on purpose. This one answers what a person needs to choose
       between two of their own passkeys: when it was added, when it was last used, and the handle
       that removes it. The handle is the credential id, which is not a secret - the phone presents
       it to this same server on every sign-in - and the session is the only authority that reaches
       it, so no other account's rows are visible or removable. */
    if (p === '/v1/passkey/list' && (m === 'GET' || m === 'HEAD')) {
      const userId = await userIdFrom(req);
      if (!userId) return deny();
      let rows;
      try {
        rows = await q('SELECT credential_id, created_at, last_used_at, transports FROM passkey_credentials WHERE user_id = ? ORDER BY created_at ASC', [userId]);
      } catch (e) {
        return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);
      }
      return json({
        credentials: (rows.rows || []).map(r => ({
          id: String(r.credential_id),
          createdAt: Number(r.created_at) || 0,
          lastUsedAt: Number(r.last_used_at) || 0,
          transports: String(r.transports || '')
        }))
      });
    }

    /* remove one of this account's own credentials. Counted before and after rather than read from
       the driver's own metadata: a delete that took nothing (an id that is not this account's) has
       to be told apart from one that took the row, and both answer the same shape. */
    if (p === '/v1/passkey/remove' && m === 'POST') {
      const userId = await userIdFrom(req);
      if (!userId) return deny();
      const id = String((body && body.credentialId) || '');
      if (!id) return json({ error: 'bad request', code: 'bad-request' }, 400);
      try {
        const before = await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', [userId]);
        await q('DELETE FROM passkey_credentials WHERE credential_id = ? AND user_id = ?', [id, userId]);
        const after = await one('SELECT count(*) AS n FROM passkey_credentials WHERE user_id = ?', [userId]);
        const removed = Number((before && before.n) || 0) - Number((after && after.n) || 0);
        return json({ ok: removed > 0, removed: removed, remaining: Number((after && after.n) || 0) });
      } catch (e) {
        return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);
      }
    }

    /* ---- status: does this account have a passkey, and nothing else ----
       The settings page shows one word, "on" or "off", so this answers with a count and two dates.
       No credential id, no public key, no fingerprint, no number: a status endpoint that leaks
       detail is a leak with a friendly name. */
    if (p === '/v1/passkey/status' && (m === 'GET' || m === 'HEAD')) {
      const userId = await userIdFrom(req);
      if (!userId) return deny();

      const row = await one('SELECT count(*) AS n, min(created_at) AS first_at, max(last_used_at) AS last_at FROM passkey_credentials WHERE user_id = ?', [userId]);
      const count = Number((row && row.n) || 0);
      return json({
        registered: count > 0,
        count,
        createdAt: count ? Number(row.first_at) || null : null,
        lastUsedAt: count ? Number(row.last_at) || null : null
      });
    }

    /* ---- login options: discoverable, so no allow list ---- */
    if (p === '/v1/passkey/login/options' && m === 'POST') {
      await sweepChallenges();
      const saved = await saveChallenge('login', null);
      if (!saved) return json({ error: 'passkeys not ready', code: 'not-ready' }, 503);
      const { id, challenge } = saved;
      return json({
        challengeId: id,
        publicKey: {
          challenge,
          rpId,
          timeout: CHALLENGE_TTL_MS,
          userVerification: 'preferred',
          allowCredentials: []
        }
      });
    }

    /* ---- login verification ---- */
    if (p === '/v1/passkey/login/verify' && m === 'POST') {
      const taken = await takeChallenge(body.challengeId, 'login');
      if (!taken) return deny();
      if (taken.expired) return deny('expired');

      const data = await checkClientData(body.clientDataJSON, 'webauthn.get', taken.challenge);
      if (!data) return deny();

      const credentialId = String(body.credentialId || '');
      if (!credentialId) return deny();
      const cred = await one('SELECT credential_id, user_id, public_key, alg, sign_count FROM passkey_credentials WHERE credential_id = ?', [credentialId]);
      /* OURS: this one is named. A credential the server has no row for is not "the passkey did
         not work" - it is "no passkey is registered for this account here", which is what the
         person has to act on (set one up). Every other credential check stays the same
         "unauthorized": which of them failed is not something a caller should learn. */
      if (!cred) return deny('unknown credential');

      const authRaw = b64uToBytes(body.authenticatorData);
      const auth = parseAuthData(authRaw);
      if (!auth) return deny();
      if (!(auth.flags & 0x01)) return deny();       /* UP */
      if (!sameBytes(auth.rpIdHash, await RP_HASH())) return deny();

      /* the signature covers the authenticator data and the hash of the client data, in that order */
      const signed = concatBytes(authRaw, await sha256(b64uToBytes(body.clientDataJSON)));
      /* an EC import needs the curve named, or the import throws and every login would look like a
         bad signature */
      const importParams = Number(cred.alg) === -257
        ? { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }
        : { name: 'ECDSA', namedCurve: 'P-256', hash: 'SHA-256' };
      const verifyParams = Number(cred.alg) === -257
        ? { name: 'RSASSA-PKCS1-v1_5' }
        : { name: 'ECDSA', hash: 'SHA-256' };
      let ok = false;
      try {
        const key = await crypto.subtle.importKey('spki', b64uToBytes(cred.public_key), importParams, false, ['verify']);
        ok = await crypto.subtle.verify(verifyParams, key, b64uToBytes(body.signature), signed);
      } catch (e) { ok = false; }
      if (!ok) return deny();

      /* a counter that goes backwards is a cloned authenticator; one that stays still is allowed
         only when it was never used (both sides zero) */
      const stored = Number(cred.sign_count) || 0;
      const now = auth.signCount;
      if (!(now > stored) && !(stored === 0 && now === 0)) return deny();

      await q('UPDATE passkey_credentials SET sign_count = ?, last_used_at = ? WHERE credential_id = ?', [now, Date.now(), credentialId]);

      /* the account the credential belongs to, and the session the app carries from here on: the
         same row /api/login would have written, so every /api/* call accepts it unchanged */
      const userId = String(cred.user_id);
      if (!/^[0-9]+$/.test(userId)) return deny();
      const owner = await app.all('SELECT id FROM users WHERE id = ?', [Number(userId)]);
      if (!owner || !owner.length) return deny();

      const token = newSessionToken();
      const at = Date.now();
      await app.run('INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?,?,?,?)',
        [token, Number(userId), at, at + SESSION_TTL_MS]);
      return json({ ok: true, session: token, userId });
    }

    return json({ error: 'not found' }, 404);
  };
}
