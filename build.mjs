import fs from 'node:fs';

/* The page is gone from this repository. The app is native: nothing loads a document any more, the
   WebView that hosted the page went with MainActivity, and the health screen is the launcher. What
   is left to package is the API the app talks to (`src/api.js`) and the bucket signer it needs
   (`src/store.js`), so that is the whole bundle.

   The asset map stays as an empty object rather than disappearing: `api.js` reads it when a request
   is not one of its own routes, and an empty map is what makes that answer 404 instead of throwing.

   `src/bridge.js` is a different worker with its own deploy (bridge/deploy.mjs) and is not part of
   this bundle.

   `src/webauthn.mjs` IS part of it now: the passkey routes moved onto this worker so that a
   credential belongs to the account whose session issued the request - one database, one sessions
   table. It is inlined in its own scope (it has its own `enc`, `sha256`, `randomBytes`, and so does
   api.js) and only `passkeyRoutes` comes out of it. */

const S = 'src';
const BUILD = String(Date.now());

const api = fs.readFileSync(`${S}/api.js`, 'utf8')
  .replace(/^import \{ passkeyRoutes \} from '\.\/webauthn\.mjs';\n/m, '');
const store = fs.readFileSync(`${S}/store.js`, 'utf8');
/* the module keeps its own scope: its helpers are named like api.js's, and a bundle is one scope */
const webauthn = 'const { passkeyRoutes } = (() => {\n'
  + fs.readFileSync(`${S}/webauthn.mjs`, 'utf8').replace(/^export /gm, '')
  + '\nreturn { passkeyRoutes };\n})();\n';

const out = 'const PH_BUILD = ' + JSON.stringify(BUILD) + ';\nconst ASSETS = {};\n' + store + '\n' + webauthn + '\n' + api;
fs.writeFileSync('dist/worker.js', out);
console.log('worker.js bytes:', Buffer.byteLength(out));
