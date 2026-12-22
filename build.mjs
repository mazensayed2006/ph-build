import fs from 'node:fs';
const S = 'src';
const b64 = f => fs.readFileSync(`${S}/${f}`).toString('base64');
const b64Text = t => Buffer.from(String(t), 'utf8').toString('base64');

/* the stylesheet is inlined into the HTML: a separate /styles.css request was the one thing
   that could fail on a device (cached wrong MIME + nosniff, proxy, service worker) and leave
   the whole app unstyled. Inlined, the HTML and its styling always arrive together. */
let css = fs.readFileSync(`${S}/styles.css`, 'utf8');

/* the blue chat's tick masks travel inside the stylesheet as data URIs. as separate files they
   depended on a second request per glyph, and a cached 404 at one edge left the blue chat with
   no indicator at all - which is exactly what happened on his phone. inlined, the styling and
   the masks can never arrive apart. */
/* 21 dec: the ringed PNG tick masks are retired. the two shapes now come from Signal's own
   check path as inline SVG, so there is nothing left to inline here. */
for (const f of ['tick-one-sig.png', 'tick-two-sig.png', 'tick-read-sig.png']) {
  if (css.includes(`/${f}`)) throw new Error('retired tick mask still referenced: ' + f);
}
const BUILD = String(Date.now());
const htmlRaw = fs.readFileSync(`${S}/index.html`, 'utf8');
const link = '<link rel="stylesheet" href="/styles.css">';
if(!htmlRaw.includes(link)) throw new Error('styles link not found in index.html');
const html = htmlRaw.replace(link, '<style>\n' + css.replace(/<\/style>/gi, '<\\/style>') + '\n</style>');
/* the page carries the same build id as the script that runs on it. the service worker can hand
   the browser a page one deploy old, and a stale page running a fresh script is what kept a removed
   row on the screen; with the id on both, app.js can throw the stale copy away and fetch again. */
const htmlStamped = html.replace('__PH_BUILD__', BUILD);
if (htmlStamped === html) throw new Error('build stamp placeholder missing from index.html');
const htmlB64 = Buffer.from(htmlStamped, 'utf8').toString('base64');
console.log('inlined css bytes:', Buffer.byteLength(css), 'html bytes:', Buffer.byteLength(html));

/* the standby's address travels inside the app: a phone that has never seen it still knows
   where to go the first time the primary refuses. PH_STANDBY is set at build time. */
const STAND = String(process.env.PH_STANDBY || '').trim().replace(/\/+$/, '');
const appjs = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\n' +
  'const PH_STANDBY = ' + JSON.stringify(STAND) + ';\n' + fs.readFileSync(`${S}/app.js`, 'utf8');

const assets = {
  '/': ['text/html; charset=utf-8', htmlB64, 'no-cache'],
  '/index.html': ['text/html; charset=utf-8', htmlB64, 'no-cache'],
  '/app.js': ['application/javascript; charset=utf-8', Buffer.from(appjs, 'utf8').toString('base64'), 'no-cache'],
  '/demo.js': ['application/javascript; charset=utf-8', b64('demo.js'), 'no-cache'],
  /* the QR encoder for the safety number (MIT, Kazuhiko Arase) - vendored, served like the rest */
  '/vendor-qrcode.js': ['application/javascript; charset=utf-8', b64('vendor-qrcode.js'), 'no-cache'],
  /* reads a code out of a picture: the other person's saved code arrives as an image and is
     decoded on this phone, never sent anywhere (MIT, cozmo/jsQR) */
  '/vendor-jsqr.js': ['application/javascript; charset=utf-8', b64('vendor-jsqr.js'), 'no-cache'],
  '/vendor-lottie.js': ['application/javascript; charset=utf-8', b64('vendor-lottie.js'), 'no-cache'],
  '/lottie-skip-back.json': ['application/json; charset=utf-8', b64('lottie-skip-back.json'), 'no-cache'],
  '/lottie-skip-forward.json': ['application/json; charset=utf-8', b64('lottie-skip-forward.json'), 'no-cache'],
  /* the double ratchet, ported from libsignal; loaded by the app when a session starts */
  '/ratchet.js': ['application/javascript; charset=utf-8', b64('ratchet.js'), 'no-cache'],
  /* BIP39's own English list (2048 words), the standard source for a twelve-word code */
  '/wordlist.js': ['application/javascript; charset=utf-8', b64('wordlist.js'), 'no-cache'],
  '/styles.css': ['text/css; charset=utf-8', b64('styles.css'), 'no-cache'],
  /* the build id is stamped into the service worker too: its cache name changes with every deploy,
     so the phone installs the new worker instead of keeping the old shell for a whole launch */
  '/sw.js': ['application/javascript; charset=utf-8', b64Text(fs.readFileSync(`${S}/sw.js`, 'utf8').replace('__PH_BUILD__', BUILD)), 'no-cache'],
  '/doodle.svg': ['image/svg+xml; charset=utf-8', b64('doodle.svg'), 'public, max-age=604800'],
  '/manifest.webmanifest': ['application/manifest+json; charset=utf-8', b64('manifest.json'), 'public, max-age=600'],
  '/icon-192.png': ['image/png', b64('icons/icon-192.png'), 'public, max-age=604800'],
  '/icon-512.png': ['image/png', b64('icons/icon-512.png'), 'public, max-age=604800'],
  '/icon-maskable-512.png': ['image/png', b64('icons/icon-maskable-512.png'), 'public, max-age=604800'],
  /* the green chat's ticks: the glyphs cut out of his own pictures, alpha only, so the mask paints
     the check and nothing else. these used to point at src/ticks/*.png, which are the full pictures
     the glyphs were cut from - a 720px canvas whose alpha covers the whole frame, so the mask
     painted a solid block: the filled blue blobs he saw instead of the double tick. */
  '/tick-one.png': ['image/png', b64('tick-one.png'), 'public, max-age=604800'],
  '/tick-two.png': ['image/png', b64('tick-two.png'), 'public, max-age=604800'],
  '/tick-read.png': ['image/png', b64('tick-read.png'), 'public, max-age=604800'],
  /* the blue chat's Signal-shaped ticks. they have to be listed here: a file that exists in src/
     but not in this map is simply not served, and a mask url that 404s renders nothing at all. */
  '/tick-one-sig.png': ['image/png', b64('tick-one-sig.png'), 'public, max-age=604800'],
  '/tick-two-sig.png': ['image/png', b64('tick-two-sig.png'), 'public, max-age=604800'],
  '/tick-read-sig.png': ['image/png', b64('tick-read-sig.png'), 'public, max-age=604800'],
  '/ed-pen.png': ['image/png', b64('icons/ed_pen.png'), 'public, max-age=604800'],
  '/ed-text.png': ['image/png', b64('icons/ed_text.png'), 'public, max-age=604800'],
  '/ed-sticker.png': ['image/png', b64('icons/ed_sticker.png'), 'public, max-age=604800'],
  '/ed-crop.png': ['image/png', b64('icons/ed_crop.png'), 'public, max-age=604800'],
  '/ed-hd.png': ['image/png', b64('icons/ed_hd.png'), 'public, max-age=604800'],
  '/ed-save.png': ['image/png', b64('icons/ed_save.png'), 'public, max-age=604800'],
  '/ed-close.png': ['image/png', b64('icons/ed_close.png'), 'public, max-age=604800'],
  '/av-pencil.png': ['image/png', b64('icons/av_pencil.png'), 'public, max-age=604800'],
};
/* every asset the css points at must actually be served. a missing one is invisible at build
   time and renders as nothing in the app (the tick masks vanished on the device this way), so
   the build stops instead. */
{
  const css = fs.readFileSync(`${S}/styles.css`, 'utf8');
  const refs = new Set([...css.matchAll(/url\('\.?\/([^']+)'\)/g)].map(m => '/' + m[1]));
  const missing = [...refs].filter(r => !assets[r]);
  if (missing.length) {
    console.error('missing assets referenced by styles.css: ' + missing.join(', '));
    process.exit(1);
  }
  console.log('asset refs ok:', refs.size);
}

const api = fs.readFileSync(`${S}/api.js`, 'utf8');
/* the store (bucketFor and the S3 signer) is a plain script with no imports, so it is concatenated
   in front of api.js: api.js is the module and holds the exports, everything before it is just
   definitions. */
const store = fs.readFileSync(`${S}/store.js`, 'utf8');
const out = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\nconst ASSETS = ' + JSON.stringify(assets) + ';\n' + store + '\n' + api;
fs.writeFileSync('dist/worker.js', out);
console.log('worker.js bytes:', Buffer.byteLength(out));

