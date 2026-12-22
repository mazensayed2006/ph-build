# The chat lock, moved to a native screen

Status: written, **not wired in**. `PinActivity.ENABLED` is `false`, nothing declares the activity in
`AndroidManifest.xml`, and no code path opens it. This note records what the web already does, what the
native side already had, what was added, and what still has to happen before the screen can be turned
on.

## 1. What the web does today (`src/app.js`, `src/index.html`, `src/api.js`)

**The screen** (`src/index.html:223-239`): `#scrPin`, a header with a back button, the title
"قفل الجهاز" and the pill "مقفل", then one card: the label "أدخل رقم PIN", six dots (`#pinDots`), a
ghost fingerprint button (`#pinBio`), a 3x4 pad (`#pinPad`: 1-9, ⌫, 0, ✓) and the link "نسيت الرقم؟".
The look is `styles.css:299-313`: dots 12dp, 14dp apart, `--track` off / `--acc` on; pad buttons 66dp,
round, pad max 290dp wide; the ✓ is the accent, the ⌫ is muted.

**Typing** (`app.js:1357-1484`): `pinBuf` holds up to 6 digits; `renderPinDots` paints them;
`buildPad` draws the keys; `onPad` appends, deletes, or submits on ✓; the sixth digit submits itself.
Under 4 digits it refuses with "٤ أرقام على الأقل".

**Verifying** (`app.js:1485-1518`, `submitPin`): POST `/api/pin/verify {pin}` first.
- 200 → `pinLocalSave(pin)`, `bioReArm()`, `afterUnlock()`.
- 403 → "الرقم غير صحيح" + a 40ms buzz, buffer cleared.
- 401 → "انتهت الجلسة، سجّل الدخول من جديد" and the auth screen.
- any other failure (no answer from the server) → `pinLocalCheck(pin)`: `true` opens with "فتحت من غير
  نت", `false` is a wrong PIN, `null` (nothing stored on this phone) opens with the note that the lock
  is re-checked when the connection is back.

**The phone's own copy** (`app.js:1382-1408`): key `ph_pin_local` in localStorage, the JSON
`{"s":"<hex salt>","h":"<hex hash>"}`; `pinBits` is PBKDF2-HMAC-SHA256, **120000 iterations, 256 bits**,
salt = `crypto.getRandomValues(new Uint8Array(16))`, both stored as lowercase hex. `pinLocalCheck`
returns `true` / `false` / `null`.

**Setting one** (`app.js:10541-10559`): the settings sheet asks PIN + confirm (and the current PIN when
one exists), checks `/^[0-9]{4,6}$/`, POSTs `/api/pin/set {pin, old_pin}`, then POSTs `/api/pin/verify`
to prove it took, then `state.hasPin = true` and `pinLocalSave(pin)`.

**Recovering** (`app.js:1519-1541`): "نسيت الرقم؟" → POST `/api/pin/clear {password}` (or
`/api/pin/reset {username, password}` without a session), then `pinLocalClear()`.

**The server** (`src/api.js:929-979`): `/api/pin/set` (400 bad shape, 403 wrong current PIN, 401 no
session), `/api/pin/verify` (200 `{ok,hasPin}` — and `{ok:true,hasPin:false}` when no PIN is set at all;
403 wrong; 401 no session), `/api/pin/clear` (403 wrong account password), `/api/pin/reset`. Every PIN
goes through `normPin` (`api.js:22`): Arabic-Indic ٠-٩ and Persian ۰-۹ digits are turned into 0-9 before
anything is hashed.

**Biometrics** (`app.js:1409-1476`): `bioRefresh` reads `PhoneHealthBridge.bioStatus()` →
`{available, enabled, invalidated}`; `bioCanOpen` is `available && enabled && !invalidated && bioAsk
exists`; `showPin` shows the button and, when it can open, calls `bioAsk()` after **220ms** — the
fingerprint is offered first, the PIN stays as the fallback. `window.__phBio(ok, why)` is the reply: ok
opens the chat, `invalidated` re-reads the state and says a new fingerprint needs the PIN once,
anything else shows why the prompt did not open. `bioReArm` re-makes the key after a good PIN when the
key was invalidated. The settings row turns it on with `bioTurnOn()` and off with `bioTurnOff()`.

## 2. What the native side already had (`MainActivity.java`)

- `BASE` = the app's server (`MainActivity.java:55`), and the session token in `SharedPreferences "ph"`
  under `token`, written by the web through the bridge (`startWatch`, `MainActivity.java:1165-1176`).
- `httpBody(method, url, token, ct, body, timeout)` — an `HttpURLConnection` helper that already sends
  `Authorization: Bearer` (`MainActivity.java:777`).
- The biometric lock (`MainActivity.java:646-763`): `BIO_ALIAS = "ph_bio_unlock"`, a keystore AES/GCM
  key made with `setUserAuthenticationRequired(true)` and `setInvalidatedByBiometricEnrollment(true)`,
  `bioKeyState()` answering `missing` / `ok` / `invalidated` by opening the key, `bioShowPrompt()` using
  `android.hardware.biometrics.BiometricPrompt` on API 28+ with no crypto object (so face and
  under-display sensors work), the `bio` flag in prefs `"ph"`, and `bioReply` calling
  `window.__phBio(...)`. `bioHasHardware` already uses `androidx.biometric.BiometricManager` below 30.
- The app is a plain `Activity` app (`AppTheme`, `Theme.DeviceDefault.Light.NoActionBar`), `minSdk 26`,
  `compileSdk 37`, `androidx.biometric:biometric:1.1.0` already a dependency.

## 3. What was added

| File | What it is |
| --- | --- |
| `android/java/com/devicehealth/app/PinActivity.java` | The screen: verify mode and set-up mode, the pad, the dots, the fingerprint-first order, the offline fallback, "forgot the PIN" with the account password. `ENABLED = false`. |
| `android/java/com/devicehealth/app/PinStore.java` | The phone's record: PBKDF2-HMAC-SHA256, 120000 iterations, 256 bits, 16-byte random salt, the same `{"s","h"}` JSON, plus `normPin` and `check` → `MATCH` / `NO_MATCH` / `NONE`. |
| `android/java/com/devicehealth/app/PinServer.java` | `/api/pin/verify`, `/api/pin/set`, `/api/pin/clear` with the stored token; returns the HTTP status, `0` when there was no answer. |
| `android/java/com/devicehealth/app/BioUnlock.java` | The same keystore key and the same `bio` flag MainActivity uses, with a prompt whose result goes to the screen instead of to `window.__phBio`. |
| `android/java/com/devicehealth/app/BioPrompt28.java` | The platform biometric prompt, in a class of its own so API 26/27 never load it. |
| `android/java/com/devicehealth/app/PinWebMirror.java` | Copies the record between the native store and the WebView's `ph_pin_local`. |
| `android/res/values/pin_strings.xml`, `android/res/values-ar/pin_strings.xml` | The screen's strings. The Arabic ones are the words the web lock screen already shows. |
| `android/docs/native-pin.md` | This note. |

The screen repeats MainActivity's keystore code instead of calling it: those methods are private, and
making them shared would mean editing a file this change is not supposed to touch. When the screen is
wired in, `BioUnlock` is the natural home for them and MainActivity's copies can go.

**The look is the app's, not the stylesheet's.** The web screen was the reference for what the screen
does, not for how it looks: this one uses the app's green accent `#03CF78` with dark ink on it, the same
light `#F7F7F7` / dark `#000` surfaces, a 22dp card and round buttons, a 88dp fingerprint button above
the pad (drawn in code - three nested arcs and a line - so no image and no third-party icon set comes
with it), a 72dp pad with 26sp digits, 14dp dots, a red flash plus a 30ms buzz on a wrong PIN, and the
delete key drawn in code because `⌫` is missing from some device fonts. Light and dark follow the
device's own mode.

**The 120000 iterations never run on the UI thread.** `PinStore.save` and `PinStore.check` are called
inside the worker thread that also makes the HTTP call (`PinActivity.verifyPin`, `saveOnServer`); while
that is in flight the pad is dimmed and disabled and one quiet line (`pin_network_busy`) says it is
working. A mid-range phone can take a second or two over the derivation, and none of it lands on the
thread drawing the screen.

**Below API 28 the screen is the PIN, and it cannot crash.** The platform `BiometricPrompt` lives in its
own class, `BioPrompt28`, which is only loaded after the version check inside `BioUnlock.ask`; that call
is wrapped in a `catch (Throwable)`, `NoClassDefFoundError` included, and answers "old", which leaves the
PIN in place and hides the fingerprint button. `BioUnlock.canOpen` is checked before the prompt and is
itself guarded in `PinActivity.askFinger`. So API 26 and 27 run the PIN alone by construction, not by
assumption.

**On every open.** `PinActivity.required(ctx)` is true whenever a record exists — there is no grace
period and no "unlocked" flag kept anywhere, so the screen asks again on every open, not only the first.
Nothing is remembered across `onStop`/`onDestroy`.

## 4. Storage: the decision and its consequence

The KDF, the salt size, the iteration count and the record shape are **identical** to the web's, so the
two sides make byte-identical records for the same PIN. What cannot be shared is the place the record
lives: the web keeps it in the WebView's localStorage for the app's origin, and native code can only
reach that store through a page loaded from that origin — the one thing that is missing exactly when the
phone is offline, which is when the phone's own copy matters.

So the record lives in `SharedPreferences "ph"` under the key `ph_pin_local` (same name, so the file
reads as the same record), and `PinWebMirror` copies it into the WebView's localStorage whenever the
app has a page loaded:

- PIN set on the native screen → `PinStore.save` + `PinWebMirror.push` → the web lock screen accepts it.
- PIN set in the web → `PinWebMirror.pull` → the native screen accepts it.

**The mirror is a requirement, not a nicety.** Wiring this screen in without it leaves two independent
records, and the user gets locked out of whichever side holds the other PIN. It has to run before the
screen is turned on: `PinWebMirror.pull` once the WebView has finished loading, `PinWebMirror.push`
after any native set-up, and `PinWebMirror.clear` wherever the lock is dropped.

**The consequence, stated plainly:** until `PinWebMirror` runs, the two copies are independent. If a PIN
is set on the native screen and the mirror never runs (the WebView was never loaded on this launch), the
web layer still sees its old record and will keep checking the old PIN — and the reverse. The mirror is
the only thing that closes that gap; the alternative is a two-line change in `src/app.js` (a bridge
method that reads and writes `ph_pin_local` through native), which is a web change and out of scope
here.

One more detail that follows from the web's own behaviour: the web's `pinLocalSave` hashes whatever the
pad or the form handed it, so a PIN first set through the settings form on an Arabic keyboard is stored
in Arabic-Indic digits, while the server normalises to 0-9 before hashing. `PinStore.check` therefore
tries the normalised PIN first and the PIN exactly as typed second, so a record made by either side
matches. `PinStore.save` always stores the normalised form, which is what the server would have hashed.


## 4b. The rules every native conversion has to keep (Mazen, 22 Dec 2026)

The screen is built to these, not around them:

- **The PIN is asked on every open, not the first.** `PinActivity.required(ctx)` has no grace window and
  no "unlocked" flag is stored anywhere.
- **The fingerprint comes first, the PIN sits under it.** The prompt opens by itself 220ms after the
  screen appears (the web's own delay) and the pad is always there; a cancelled or failed prompt leaves
  the PIN ready.
- **The device language decides the words.** `values/` is English, `values-ar/` is the Arabic the web
  lock screen already shows; nothing is written into the code.
- **`Device Health` is the app's name** and this screen never renames it; there is no Signal branding
  anywhere in these files.
- **Screenshots work inside the app.** This screen sets no `FLAG_SECURE`; it clears the flag on its own
  window on the way in, so a screenshot of the lock screen is not blocked.
- **The recents thumbnail never shows the conversation.** This screen draws no chat content and puts no
  cover of its own over anything: the cover that keeps the thread out of Recents stays where it is in
  `MainActivity.onPause`, and the lock screen is what sits in front of it while the app is locked.
- Nothing here touches the battery card's five taps, the single notification, or the back behaviour:
  this change adds a screen, it does not redesign anything.

## 5. What could not be verified without a compiler

There is no Android toolchain on this machine (no `javac`, no SDK, no Gradle), so none of this has been
compiled or run. The points to check first on a real build:

1. `PinStore.pbkdf2` — `PBKDF2WithHmacSHA256` is API 24+, fine at `minSdk 26`, and it now runs off the
   UI thread. What has not been measured is how long 120000 iterations take on a low-end phone; the
   busy line covers it, but the number itself is unmeasured.
2. `BioPrompt28` — the split class is what keeps API 26/27 away from a class that does not exist there,
   and the prompt call is wrapped in `catch (Throwable)`. That is the code path; it has not been run on
   an API 26 device here.
3. The layout is built in code (`LinearLayout` rows for the pad, `dp()` sizes): the 290dp cap and the
   `min(width, screen - 96dp)` width have not been seen on a screen, and neither has the RTL direction
   of the dots and the pad (both are forced LTR, as on the web).
4. `androidx.biometric.BiometricManager` below API 30 — already used by `MainActivity.bioHasHardware`,
   but not by this new file.
5. `R.string.pin_*` — the two resource files are new; a duplicate name anywhere else in `res/values`
   would fail the build and has not been checked by aapt.

## 6. Wiring it in later (deliberately not done)

1. `AndroidManifest.xml`, inside `<application>`:
   `<activity android:name=".PinActivity" android:exported="false" android:theme="@style/AppTheme"/>`
2. `PinActivity.ENABLED = true`.
3. `MainActivity.onCreate`, before `web.loadUrl(BASE)`:
   `if (PinActivity.required(this)) startActivityForResult(new Intent(this, PinActivity.class), REQ_PIN);`
   and the same check in `onResume` when the app comes back to the front from the background — that is
   what makes it "every open".
4. In `MainActivity`, where `bioReply` posts to `window.__phBio`, nothing changes: the native screen has
   its own prompt.
5. Keep the two copies in step: after the WebView finishes loading,
   `PinWebMirror.pull(web, this, done)`; after a native set-up, `PinWebMirror.push(web, PinStore.recordJson(this))`.
6. Only then remove `showPin()` from the web path, so the two screens never fight over the same open.
