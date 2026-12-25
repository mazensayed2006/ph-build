/* test/stage-helpers.mjs - the shared pieces of the stage 2/3/4 suites.

   Every stage suite follows one rule: it is written before the code, so it cannot be a suite that
   turns the gate red for work that has not landed. It probes for the thing it tests; if the thing is
   not there yet it prints SKIP with the reason and exits 0. The stage's own branch sets
   STAGE<N>_REQUIRED=1, which turns that skip into a failure, so a skip cannot be quietly forgotten.

   The crypto here follows the frozen interface sheet: base64url without padding, 65-byte
   uncompressed P-256 points, raw r||s signatures, 16-byte device ids. */

import { webcrypto } from 'node:crypto';

export const subtle = webcrypto.subtle;

export const b64u = (bytes) =>
  Buffer.from(bytes).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

export async function sha256(text) {
  return new Uint8Array(await subtle.digest('SHA-256', new TextEncoder().encode(text)));
}

export async function keypair() {
  return subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
}

export async function pub(key) {
  return b64u(new Uint8Array(await subtle.exportKey('raw', key.publicKey)));
}

/** The legacy endpoints take standard base64 and refuse '-' and '_'. Same point, other shape. */
export async function pubStd(key) {
  return Buffer.from(new Uint8Array(await subtle.exportKey('raw', key.publicKey))).toString('base64');
}

export async function sign(key, text) {
  return b64u(new Uint8Array(await subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key.privateKey, new TextEncoder().encode(text))));
}

export function newDeviceId() {
  const b = new Uint8Array(16);
  webcrypto.getRandomValues(b);
  return b64u(b);
}

export function signedMessage(accountKeyPub, deviceId, devicePub, admittedBy) {
  return 'ph/device/v1|' + accountKeyPub + '|' + deviceId + '|' + devicePub + '|' + admittedBy;
}

export function counters() {
  let pass = 0, fail = 0, skipped = 0;
  return {
    check(name, ok, detail) {
      if (ok) { pass++; console.log('ok   ', name); } else { fail++; console.log('FAIL ', name, JSON.stringify(detail === undefined ? '' : detail).slice(0, 400)); }
    },
    skip(name, why) { skipped++; console.log('SKIP ', name, '-', why); },
    finish() {
      console.log('\n' + pass + ' passed, ' + fail + ' failed' + (skipped ? ', ' + skipped + ' skipped' : ''));
      process.exit(fail ? 1 : 0);
    },
    get failed() { return fail; },
  };
}

/**
 * The skip-or-fail decision for a suite whose feature is not in the tree yet.
 * Returns true when the suite should stop here (and has already decided the exit code).
 */
export function notYet(stage, what, detail, c) {
  if (process.env['STAGE' + stage + '_REQUIRED'] === '1') {
    c.check(what + ' (STAGE' + stage + '_REQUIRED=1)', false, detail);
    c.finish();
    return true;
  }
  c.skip(what, 'stage ' + stage + ' has not landed in this worker yet: ' + (detail === undefined ? '' : JSON.stringify(detail).slice(0, 200)));
  c.finish();
  return true;
}

/** Two paired accounts, ready for whatever the suite does next. */
export async function pairedAccounts(worker, h, call, tag) {
  const a = await call(worker, h, '/api/register', { body: { username: tag + 'a', password: tag + '-a-password-1' } });
  const b = await call(worker, h, '/api/register', { body: { username: tag + 'b', password: tag + '-b-password-1' } });
  if (a.status !== 200 || b.status !== 200) {
    throw new Error('could not register the two accounts: ' + a.text.slice(0, 120) + ' / ' + b.text.slice(0, 120));
  }
  const ta = a.data.token, tb = b.data.token;
  let r = await call(worker, h, '/api/peer/invite', { token: ta, body: {} });
  const code = r.data && r.data.code;
  r = await call(worker, h, '/api/peer/accept', { token: tb, body: { code } });
  return { a, b, ta, tb, paired: r.status === 200, pairAnswer: r.data };
}
