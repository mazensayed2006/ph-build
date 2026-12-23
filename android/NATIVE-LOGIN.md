# Native sign-in screen

`NativeLoginActivity` is a native username + password screen that signs in and registers against
the same worker the web form talks to, and leaves the app in the same state the web form leaves
it in.

It is **on** and it is the way in: the hidden entry (five taps on the battery card) opens this
screen instead of the page's own form, and the page's form stays behind it as the fallback.

Two things are worded for what they do rather than copied from the page: the title is
تسجيل الدخول / *Sign in* (the page calls the screen مزامنة الجهاز / *Device sync*, which reads as
"sync my device" rather than "sign in"), and the button reads دخول / *Sign in* where the page says
مزامنة / *Sync*, a word that stops matching the action once the form has been toggled to register.

## The look

The page's own look is not carried over. The screen uses the app's identity instead: the green
`native_accent` (#03CF78) in `res/values/colors.xml` on the button, the pill and the toggle, rounded
14dp fields with a thin ring that turns green on focus and red on an empty field, one primary
button with a spinner in place of its label while the call is out, show/hide on the password field,
`SOFT_INPUT_ADJUST_RESIZE` so the keyboard never covers the field being typed in, and a light/dark
pair that follows the phone's `uiMode` (read in code, so no theme and no manifest change).

## The endpoints

Both are `POST` with `Content-Type: application/json`, on the base the app already loads
(`MainActivity.BASE`, `https://phone-health-preview.studentmailmail28.workers.dev/`), and the
worker answers with `cache-control: no-store` (`src/api.js` lines 793-824).

| | request | 200 | errors |
|---|---|---|---|
| `api/login` | `{"username": "...", "password": "..."}` | `{"token": "...", "user": {"id": 1, "username": "...", "displayName": "..."}}` | `401 {"error": "بيانات الدخول غير صحيحة"}` |
| `api/register` | `{"username": "...", "password": "...", "displayName": "..."}` | same shape | `400 {"error": "اسم مستخدم غير صالح"}` · `400 {"error": "كلمة المرور قصيرة"}` · `403 {"error": "اكتمل عدد الحسابات على هذا الخادم"}` · `409 {"error": "اسم المستخدم مستخدم بالفعل"}` |

The worker trims and lowercases the username itself; the password is sent as typed and is never
trimmed. `displayName` is capped at 40 characters by the worker and falls back to the username.

`token` is a 32-byte hex session token, good for 90 days (`makeSession`, `src/api.js` lines 83-89).
Every later call sends it as `Authorization: Bearer <token>`.

## What is stored, and where

Only what the web form stores:

| key | where | value |
|---|---|---|
| `ph_t` | the WebView's `localStorage` for the app's origin | the session token |
| `ph_last` | same | `"0"` |

That is `localStorage.setItem('ph_t', r.token)` and `localStorage.setItem('ph_last', '0')` in
`src/app.js` line 1684-1685. The password is never written anywhere: not to `localStorage`, not to
`SharedPreferences`, not to a file.

The rest of the app keeps working because everything else is derived from `ph_t`:

* the page reads it into `state.token` on load (`src/app.js` line 82) and sends it as a Bearer header;
* on the same load the page calls `syncWatch()` (`src/app.js` line 11632), which is what writes the
  `token` / `base` values into the `ph` SharedPreferences and starts `WatchService` through
  `PhoneHealthBridge.startWatch`. The native screen does not write those itself: the page does it,
  the same way it does after the web form signs in.

Writing `ph_t` from outside a page needs the page's origin, so `NativeLogin.saveSession` tries
`WebStorage` first (no page load, works once the site's storage exists on the phone) and falls back
to a hidden `WebView` that loads the site and writes both keys from inside it.

## Errors

| case | what the screen shows |
|---|---|
| a field is empty | `أدخل اسم المستخدم وكلمة المرور` / *Enter username and password* |
| the worker refuses the credentials (401 on the sign-in) | the worker's own words: `بيانات الدخول غير صحيحة` / *Incorrect username or password* |
| any other non-2xx | the worker's own `error` string, verbatim (`اسم مستخدم غير صالح`, `كلمة المرور قصيرة`, `اكتمل عدد الحسابات على هذا الخادم`, `اسم المستخدم مستخدم بالفعل`) |
| a 401 from anything that is not the sign-in | `انتهت الجلسة` / *Session expired*, and the stored token is dropped |
| nothing came back | `تعذّر الاتصال` / *Could not connect* |
| the token could not be stored | `تعذّر الحفظ` / *Could not save* |

The 401 line is the one place this screen reads the answer differently from the web form. `api()`
in the page (`src/app.js` lines 124-127) treats every 401 as a possibly-dead session, asks
`/api/me` who it is, and when that is refused too throws `auth`, which `doAuth` shows as "session
expired" - so today the web form answers a wrong password with "session expired" instead of the
worker's `بيانات الدخول غير صحيحة`. That is a bug in the page, not a behaviour worth copying:
`NativeLogin.call(path, body, signInCall)` keeps the two apart, and only a 401 from an endpoint
other than the sign-in becomes `AUTH`.

## How it is wired in

1. `NativeLogin.ENABLED` is `true`, and `NativeLoginActivity` is declared in `AndroidManifest.xml`
   (`exported="false"`, no intent filter: the bridge is the only way in).
2. The page's hidden entry asks for it. `openHidden()` in `src/app.js` is what the five taps call;
   with no session it now calls `PhoneHealthBridge.openNativeLogin()` before it falls back to
   `show('auth')`.
3. `MainActivity.Bridge.openNativeLogin()` starts the screen with
   `startActivityForResult(..., REQ_LOGIN)`, and says so natively (a toast, `native_login_failed`)
   when the screen could not start at all.
4. `MainActivity.onActivityResult` opens the conversation itself: `ChatEntry.open` for
   `RESULT_OK`. The page is not told the result any more, and it no longer has a
   `window.__phNativeLogin` to hear it with.

**No reload.** The page reads `ph_t` once, at startup (`src/app.js` line 82:
`token: localStorage.getItem('ph_t') || ''`), and nothing watches the key. A reload would work but
would throw away the page's state, so instead the token is handed back over the bridge
(`Bridge.sessionToken()`, reading the `WebSession` copy the screen wrote) and the page puts it in
`state.token` itself, the same way `doAuth` does. From there `openHidden()` continues exactly as
it does after a web sign-in: `/api/me`, the PIN screen, then the chat.

**The web form is still the way in.** A build with no bridge method, a screen that threw, or a
person who backed out of the screen all end at `show('auth')`: the same form the app has always
had. Nothing about it changed.

## What it does not do

The web form, after a successful sign-in, also fetches `/api/me` (for `hasPin` and the avatar),
enables push if the browser already granted notifications, calls `syncWatch()`, and then opens the
PIN screen or the chat. The native screen stops after the token is stored, and the page does the
rest, and the app no longer asks the page to do it: the native conversation opens straight from
`onActivityResult`. Push is not asked for from the native screen; it is asked for the next time
the page has a session and the browser permission is already granted.

