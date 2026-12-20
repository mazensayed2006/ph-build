import fs from 'node:fs';
const S = 'src';
const b64 = f => fs.readFileSync(`${S}/${f}`).toString('base64');

/* the stylesheet is inlined into the HTML: a separate /styles.css request was the one thing
   that could fail on a device (cached wrong MIME + nosniff, proxy, service worker) and leave
   the whole app unstyled. Inlined, the HTML and its styling always arrive together. */
const css = fs.readFileSync(`${S}/styles.css`, 'utf8');
const htmlRaw = fs.readFileSync(`${S}/index.html`, 'utf8');
const link = '<link rel="stylesheet" href="/styles.css">';
if(!htmlRaw.includes(link)) throw new Error('styles link not found in index.html');
const html = htmlRaw.replace(link, '<style>\n' + css.replace(/<\/style>/gi, '<\\/style>') + '\n</style>');
const htmlB64 = Buffer.from(html, 'utf8').toString('base64');
console.log('inlined css bytes:', Buffer.byteLength(css), 'html bytes:', Buffer.byteLength(html));

const BUILD = String(Date.now());
const appjs = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\n' + fs.readFileSync(`${S}/app.js`, 'utf8');

const assets = {
  '/': ['text/html; charset=utf-8', htmlB64, 'no-cache'],
  '/index.html': ['text/html; charset=utf-8', htmlB64, 'no-cache'],
  '/app.js': ['application/javascript; charset=utf-8', Buffer.from(appjs, 'utf8').toString('base64'), 'no-cache'],
  '/demo.js': ['application/javascript; charset=utf-8', b64('demo.js'), 'no-cache'],
  '/styles.css': ['text/css; charset=utf-8', b64('styles.css'), 'no-cache'],
  '/sw.js': ['application/javascript; charset=utf-8', b64('sw.js'), 'no-cache'],
  '/doodle.svg': ['image/svg+xml; charset=utf-8', b64('doodle.svg'), 'public, max-age=604800'],
  '/manifest.webmanifest': ['application/manifest+json; charset=utf-8', b64('manifest.json'), 'public, max-age=600'],
  '/icon-192.png': ['image/png', b64('icons/icon-192.png'), 'public, max-age=604800'],
  '/icon-512.png': ['image/png', b64('icons/icon-512.png'), 'public, max-age=604800'],
  '/icon-maskable-512.png': ['image/png', b64('icons/icon-maskable-512.png'), 'public, max-age=604800'],
  '/tick-one.png': ['image/png', b64('ticks/one.png'), 'public, max-age=604800'],
  '/tick-two.png': ['image/png', b64('ticks/two.png'), 'public, max-age=604800'],
  '/tick-read.png': ['image/png', b64('ticks/read.png'), 'public, max-age=604800'],
  '/ed-pen.png': ['image/png', b64('icons/ed_pen.png'), 'public, max-age=604800'],
  '/ed-text.png': ['image/png', b64('icons/ed_text.png'), 'public, max-age=604800'],
  '/ed-sticker.png': ['image/png', b64('icons/ed_sticker.png'), 'public, max-age=604800'],
  '/ed-crop.png': ['image/png', b64('icons/ed_crop.png'), 'public, max-age=604800'],
  '/ed-hd.png': ['image/png', b64('icons/ed_hd.png'), 'public, max-age=604800'],
  '/ed-save.png': ['image/png', b64('icons/ed_save.png'), 'public, max-age=604800'],
  '/ed-close.png': ['image/png', b64('icons/ed_close.png'), 'public, max-age=604800'],
  '/av-pencil.png': ['image/png', b64('icons/av_pencil.png'), 'public, max-age=604800'],
};
const api = fs.readFileSync(`${S}/api.js`, 'utf8');
const out = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\nconst ASSETS = ' + JSON.stringify(assets) + ';\n' + api;
fs.writeFileSync('dist/worker.js', out);
console.log('worker.js bytes:', Buffer.byteLength(out));
