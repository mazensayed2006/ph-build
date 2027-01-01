/* OURS: the worker, with the update routes taken over and everything else passed through.
 *
 * The app has one compiled-in https hostname and no build knob, so the proof intercepts at the
 * emulator: the device's hosts file points that hostname at the runner (10.0.2.2), this server
 * answers there with the stub's certificate, and every other route is forwarded to the real worker so
 * the phone can still sign in and sync. Nothing in the app is redirected by a build flag.
 *
 * Two routes are the stub's own, and they are the worker's shapes, not invented ones
 * (`UpdateManifest.from` and `UpdateHttp` read exactly these):
 *
 *   GET /api/update       -> {versionCode, versionName, sha256, size, url}
 *   GET /api/update/apk   -> the bytes; Range -> 206 with Content-Range, start past the end -> 416,
 *                            no Range -> 200 with the whole file
 *
 * STUB_TRUNCATE=<n> stops the body after n bytes and drops the socket, which is the interrupted
 * download the resume check needs. STUB_SHA256=<hex> makes the manifest name a hash the bytes do not
 * have, which is the refusal check.
 *
 * Every request is one JSON line in $STUB_LOG, so a check reads the log instead of the screen.
 */
import fs from 'node:fs';
import https from 'node:https';
import crypto from 'node:crypto';

const CERT = process.env.CERTDIR || '/tmp/update-stub-cert';
const TLS_KEY = process.env.STUB_TLS_KEY || CERT + '/leaf.key';
const TLS_CERT = process.env.STUB_TLS_CERT || CERT + '/leaf.pem';
const HOST = process.env.HOST;
const APK = process.env.STUB_APK || process.env.APK;
const LOG = process.env.STUB_LOG || '/tmp/update-stub.log';
const PORT = Number(process.env.STUB_PORT || 443);
const TRUNCATE = Number(process.env.STUB_TRUNCATE || 0);
const FORCED_SHA = (process.env.STUB_SHA256 || '').trim();
const VERSION_CODE = Number(process.env.STUB_VERSION_CODE || 0);
const VERSION_NAME = process.env.STUB_VERSION_NAME || '';

if (!HOST) { console.error('HOST is not set'); process.exit(2); }
if (!APK || !fs.existsSync(APK)) { console.error('APK is not a file: ' + APK); process.exit(2); }

const SIZE = fs.statSync(APK).size;
const SHA = crypto.createHash('sha256').update(fs.readFileSync(APK)).digest('hex');

function note(o) {
  try { fs.appendFileSync(LOG, JSON.stringify({ t: Date.now(), ...o }) + '\n'); } catch (e) {}
}

const server = https.createServer(
  { key: fs.readFileSync(TLS_KEY), cert: fs.readFileSync(TLS_CERT) },
  (req, res) => {
    const path = (req.url || '/').split('?')[0];
    note({ path, method: req.method, range: req.headers.range || null });

    if (path === '/api/update') {
      const body = JSON.stringify({
        versionCode: VERSION_CODE,
        versionName: VERSION_NAME,
        sha256: FORCED_SHA || SHA,
        size: SIZE,
        url: 'https://' + HOST + '/api/update/apk'
      });
      res.writeHead(200, {
        'content-type': 'application/json',
        'content-length': Buffer.byteLength(body),
        'cache-control': 'no-store'
      });
      return res.end(body);
    }

    if (path === '/api/update/apk') {
      let start = 0;
      let end = SIZE - 1;
      let code = 200;
      const range = req.headers.range;
      if (range) {
        const m = /bytes=(\d+)-(\d*)/.exec(String(range));
        if (m) {
          start = Number(m[1]);
          if (m[2]) end = Math.min(Number(m[2]), SIZE - 1);
          if (start >= SIZE) {
            note({ path, range, answer: 416 });
            res.writeHead(416, { 'content-range': 'bytes */' + SIZE });
            return res.end();
          }
          code = 206;
        }
      }
      const length = end - start + 1;
      const headers = {
        'content-type': 'application/vnd.android.package-archive',
        'content-length': String(length),
        'accept-ranges': 'bytes'
      };
      if (code === 206) headers['content-range'] = 'bytes ' + start + '-' + end + '/' + SIZE;
      note({ path, range, answer: code, start, end });
      res.writeHead(code, headers);

      const stream = fs.createReadStream(APK, { start, end });
      if (TRUNCATE > 0 && TRUNCATE < length) {
        let sent = 0;
        stream.on('data', (chunk) => {
          const room = TRUNCATE - sent;
          if (room <= 0) return;
          const slice = chunk.length <= room ? chunk : chunk.subarray(0, room);
          sent += slice.length;
          res.write(slice);
          if (sent >= TRUNCATE) {
            note({ path, truncated_after: sent });
            stream.destroy();
            setTimeout(() => res.destroy(), 50);
          }
        });
        stream.on('error', () => { try { res.destroy(); } catch (e) {} });
        return;
      }
      stream.on('error', () => { try { res.destroy(); } catch (e) {} });
      stream.pipe(res);
      return;
    }

    /* everything else is the real worker's: the phone still has to sign in and sync through here */
    const headers = { ...req.headers, host: HOST };
    const upstream = https.request(
      { host: HOST, port: 443, path: req.url, method: req.method, headers },
      (up) => {
        note({ path, forwarded: true, answer: up.statusCode });
        res.writeHead(up.statusCode || 502, up.headers);
        up.pipe(res);
      }
    );
    upstream.on('error', (e) => {
      note({ path, forwarded: true, error: String(e && e.message) });
      if (!res.headersSent) res.writeHead(502, { 'content-type': 'text/plain' });
      res.end('stub: upstream failed');
    });
    req.pipe(upstream);
  }
);

server.listen(PORT, '0.0.0.0', () => {
  console.log('update stub on ' + PORT + ' for ' + HOST + ' serving ' + APK +
    ' (' + SIZE + ' bytes, sha256 ' + SHA + ') truncate=' + TRUNCATE +
    ' sha256=' + (FORCED_SHA || 'as-is'));
});
