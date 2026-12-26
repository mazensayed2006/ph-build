/* api/index.mjs - the same handler, reachable at every /api/* depth.
   Vercel's file routing only matched the bracketed entry one segment deep, so /api/media/<key>
   never reached the function. vercel.json rewrites /api/:path* here. */
export { config, default } from './[...path].mjs';
