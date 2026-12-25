import fs from 'node:fs';

/* The page is gone from this repository. The app is native: nothing loads a document any more, the
   WebView that hosted the page went with MainActivity, and the health screen is the launcher. What
   is left to package is the API the app talks to (`src/api.js`) and the bucket signer it needs
   (`src/store.js`), so that is the whole bundle.

   The asset map stays as an empty object rather than disappearing: `api.js` reads it when a request
   is not one of its own routes, and an empty map is what makes that answer 404 instead of throwing.

   `src/bridge.js` and `src/webauthn.mjs` are a different worker with its own deploy (bridge/deploy.mjs)
   and are not part of this bundle. */

const S = 'src';
const BUILD = String(Date.now());

const api = fs.readFileSync(`${S}/api.js`, 'utf8');
const store = fs.readFileSync(`${S}/store.js`, 'utf8');

const out = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\nconst ASSETS = {};\n' + store + '\n' + api;
fs.writeFileSync('dist/worker.js', out);
console.log('worker.js bytes:', Buffer.byteLength(out));
