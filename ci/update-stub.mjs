#!/usr/bin/env node
/*
 * OURS. The loopback stub the updater's device proof needs, and why it is a PROXY rather than a server.
 *
 * The app has one compiled-in address (`Endpoints.BASE`, the preview worker) and no way to be pointed
 * anywhere else: no server field, no intent extra, no build knob. So the proof intercepts at the
 * emulator instead - the worker's hostname resolves to 10.0.2.2 in the device's /system/etc/hosts and
 * this process answers on 443 for that hostname. Everything the app asks for is forwarded to the real
 * worker unchanged, except the two routes under test:
 *
 *   GET /api/update      -> the manifest, built here, so its sha256/size/version can be made to match
 *                           the bytes we serve, or deliberately NOT match them for the refusal case.
 *   GET /api/update/apk  -> the bytes, with the range behaviour the worker promises: 206 for a Range,
 *                           416 when the range starts past the end, 200 with the whole file when no
 *                           Range was sent.
 *
 * The APK under test is therefore byte-for-byte the shipped one, which is what makes "the download
 * happens inside the app" mean anything.
 *
 * Env:
 *   STUB_PORT        default 443 (the emulator reaches 10.0.2.2:443; TLS is required, see the CA note)
 *   STUB_TLS_KEY     path to the leaf key (ci/update-stub-cert.sh makes it)
 *   STUB_TLS_CERT    path to the leaf certificate, issued for the worker's hostname
 *   STUB_UPSTREAM    default https://phone-health-preview.studentmailmail28.workers.dev
 *   STUB_APK         path to the bytes to serve as the update (default: the APK under test)
 *   STUB_SHA256      the checksum the manifest CLAIMS (default: the real one). Set it to something
 *                    else to prove a mismatched manifest installs nothing.
 *   STUB_VERSION     default 999999
 *   STUB_NAME        default "phone-health stub"
 *   STUB_TRUNCATE    bytes to stop at, to prove an interrupted download resumes or restarts
 *   STUB_LOG         a file to append one JSON line per request to (default /tmp/update-stub.log)
 *
 * The log is the evidence: every request the app made, with its Range header and the status we
 * answered, so "the download happened inside the app" is a row rather than an opinion.
 */
import fs from 'node:fs';
import https from 'node:https';
import crypto from 'node:crypto';

const PORT = Number(process.env.STUB_PORT || 443);
const KEY = process.env.STUB_TLS_KEY;
const CERT = process.env.STUB_TLS_CERT;
const UPSTREAM = process.env.STUB_UPSTREAM || 'https://phone-health-preview.studentmailmail28.workers.dev';
const APK = process.env.STUB_APK;
const LOG = process.env.STUB_LOG || '/tmp/update-stub.log';
const VERSION = Number(process.env.STUB_VERSION || 999999);
const NAME = process.env.STUB_NAME || 'phone-health stub';
const TRUNCATE = Number(process.env.STUB_TRUNCATE || 0);

if (!KEY || !CERT) {
  console.error('STUB_TLS_KEY and STUB_TLS_CERT are required');
  process.exit(2);
}
if (!APK || !fs.existsSync(APK)) {
  console.error('STUB_APK must point at the APK to serve');
  process.exit(2);
}

const bytes = fs.readFileSync(APK);
const realSha = crypto.createHash('sha256').update(bytes).digest('hex');
const CLAIMED = (process.env.STUB_SHA256 || realSha).toLowerCase();

function log(entry) {
  const line = JSON.stringify({ at: new Date().toISOString(), ...entry });
  fs.appendFileSync(LOG, line + '\n');
  console.log(line);
}

function manifest() {
  return {
    versionCode: VERSION,
    versionName: NAME,
    sha256: CLAIMED,
    size: bytes.length,
    url: '/api/update/apk'
  };
}

function sendBytes(req, res) {
  /* THE WORKER'S RANGE CONTRACT, in the same three answers: a Range gets 206 with just that slice, a
     Range past the end gets 416, and no Range gets the whole file with 200. A 200 to a Range would be
     the range ignored, which is the case the app's UpdateHttp treats as "start again from zero". */
  const range = req.headers.range;
  const limit = TRUNCATE > 0 ? Math.min(TRUNCATE, bytes.length) : bytes.length;
  if (range) {
    const m = /^bytes=(\d+)-(\d*)$/.exec(range);
    if (!m) {
      log({ path: req.url, range, status: 400, note: 'unparsable range' });
      res.writeHead(400, { 'content-type': 'text/plain' });
      return res.end('bad range');
    }
    const start = Number(m[1]);
    const end = m[2] ? Number(m[2]) : limit - 1;
    if (start >= limit) {
      log({ path: req.url, range, status: 416, note: 'range past the end' });
      res.writeHead(416, { 'content-range': `bytes */${limit}` });
      return res.end();
    }
    const slice = bytes.subarray(start, Math.min(end + 1, limit));
    log({ path: req.url, range, status: 206, start, end: start + slice.length - 1, limit });
    res.writeHead(206, {
      'content-type': 'application/vnd.android.package-archive',
      'content-length': slice.length,
      'content-range': `bytes ${start}-${start + slice.length - 1}/${limit}`,
      'accept-ranges': 'bytes'
    });
    return res.end(slice);
  }
  log({ path: req.url, range: null, status: 200, limit });
  res.writeHead(200, {
    'content-type': 'application/vnd.android.package-archive',
    'content-length': limit,
    'accept-ranges': 'bytes'
  });
  return res.end(bytes.subarray(0, limit));
}

const server = https.createServer({ key: fs.readFileSync(KEY), cert: fs.readFileSync(CERT) }, (req, res) => {
  const path = req.url.split('?')[0];

  if (path === '/api/update' && req.method === 'GET') {
    const body = JSON.stringify(manifest());
    log({ path, status: 200, note: 'manifest', claimed: CLAIMED, real: realSha, size: bytes.length });
    res.writeHead(200, { 'content-type': 'application/json', 'content-length': Buffer.byteLength(body) });
    return res.end(body);
  }

  if (path === '/api/update/apk' && req.method === 'GET') {
    return sendBytes(req, res);
  }

  /* EVERYTHING ELSE IS THE REAL WORKER. The app signs in, syncs and reads presence exactly as it does
     in life; only the two routes above are ours. The host header is rewritten to the upstream's so the
     worker answers for its own hostname. */
  const upstream = new URL(UPSTREAM + req.url);
  const proxied = https.request(
    {
      hostname: upstream.hostname,
      port: 443,
      path: upstream.pathname + upstream.search,
      method: req.method,
      headers: { ...req.headers, host: upstream.hostname }
    },
    (up) => {
      log({ path, status: up.statusCode, note: 'proxied' });
      res.writeHead(up.statusCode || 502, up.headers);
      up.pipe(res);
    }
  );
  proxied.on('error', (e) => {
    log({ path, status: 502, note: 'upstream failed: ' + e.message });
    res.writeHead(502, { 'content-type': 'text/plain' });
    res.end('upstream failed');
  });
  req.pipe(proxied);
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`update stub on :${PORT}, upstream ${UPSTREAM}, serving ${APK}`);
  console.log(`claimed sha256 ${CLAIMED} (real ${realSha}), size ${bytes.length}`);
});
