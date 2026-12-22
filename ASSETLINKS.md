# `/.well-known/assetlinks.json`: what Google needs before it will hand the app a passkey

Google fetches this file from the web origin before it will give an Android app a passkey. If it is
missing, or the fingerprint in it is not the certificate the app was signed with, the passkey
request fails on the phone and the error says nothing useful.

```
GET /.well-known/assetlinks.json
200 application/json
cache-control: public, max-age=300
```

```json
[
  {
    "relation": ["delegate_permission/common.get_login_creds"],
    "target": {
      "namespace": "android_app",
      "package_name": "com.devicehealth.wiring",
      "sha256_cert_fingerprints": ["14:6D:E9:…:A2"]
    }
  },
  {
    "relation": ["delegate_permission/common.get_login_creds"],
    "target": {
      "namespace": "android_app",
      "package_name": "com.devicehealth.wiring",
      "sha256_cert_fingerprints": ["7B:11:…:0F"]
    }
  }
]
```

One statement per certificate: the release one first, the debug one second. `HEAD` answers with the
headers and no body.

## Where the values come from

Nothing is typed into the route. Three variables on the worker:

| variable | value |
|---|---|
| `ANDROID_PACKAGE` | the app's **applicationId**, `com.devicehealth.app` (`android/app/build.gradle` line 42). Optional: the route falls back to the same value, so the fingerprint variables alone are enough |
| `ANDROID_SHA256_RELEASE` | the release certificate's SHA-256, as keytool prints it |
| `ANDROID_SHA256_DEBUG` | the debug certificate's SHA-256 |

`package_name` is the applicationId. Google compares the installed package, which is the
applicationId, not the namespace - and here the two are the same string, `com.devicehealth.app`.

A fingerprint is 32 bytes in colon-separated uppercase hex (`AA:BB:…`, 95 characters), which is what
`keytool -list -v -keystore <keystore> -alias <alias>` prints as `SHA256:`. Two can be given in one
variable, separated by a comma. Lowercase is accepted and normalised.

## Not done yet: the bridge origin

The passkey's relying party is the bridge origin, `phone-health-bridge.studentmailmail28.workers.dev`,
so the statement has to be served from that domain too - the preview origin serving it is not the
same thing. The bridge worker does not answer `/.well-known/assetlinks.json` yet. When it does, it
carries the same package and the release certificate's fingerprint from `android/.secrets`'
`phonehealth.jks`, and `ANDROID_SHA256_RELEASE` in the environment gets the same value.

Deferred on purpose: resources and the APK first.

## Until the certificates exist

With both fingerprints unset, the route answers `[]`. A malformed
package or a fingerprint that is not 32 colon-separated hex bytes also answers `[]` rather than a
half-filled statement, because Google rejects a bad statement exactly as loudly as a missing one and
a file that looks right but is not is the worse failure.

So: fetch the URL after the deploy. An empty array means it is not configured yet; two statements
mean it is.

## The passkey origin on Android is not `https://`

When an Android app asks for a passkey, the relying-party origin it presents is

```
android:apk-key-hash:<base64url of the SHA-256 of the signing certificate>
```

not `https://<host>`. The hash is the same certificate as the fingerprint above, base64url-encoded
and unpadded (43 characters), and it is what the `assetlinks.json` statement authorises.

The worker validates no origin today: the passkey work is on the phone, and the recovery endpoints
take a session, not a WebAuthn assertion. When something here does start checking one, it has to
accept that form, or every passkey request answers 403 for a reason that looks like a server fault:

```js
function passkeyOriginOk(origin, allowedHttps){
  const o = String(origin || '').trim();
  if(!o) return false;
  if(o.indexOf('android:apk-key-hash:') === 0){
    return /^[A-Za-z0-9_-]{43}$/.test(o.slice('android:apk-key-hash:'.length));
  }
  return allowedHttps.indexOf(o) >= 0;
}
```

## No phone number

The file carries a package name and certificate hashes. Nothing else, and nothing about the file is
logged.

## Checked

`node build.mjs`, `node --check dist/worker.js`, and 19 checks against the built worker with a
database stub that throws if it is touched (the route never queries): unset answers `[]` with the
right content type, a package with a release fingerprint answers one statement with the right
relation, namespace, package and fingerprint, both certificates answer two statements with the
release first, lowercase and comma-separated inputs are handled, a bad fingerprint, a bad package
and a missing package each answer `[]`, `HEAD` answers with no body, and no phone number appears.
