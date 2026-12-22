# Native sign-in screen

`NativeLoginActivity` is a native username + password screen that signs in and registers against
the same worker the web form talks to, and leaves the app in the same state the web form leaves
it in. It is written and it is **off**: no manifest entry, no navigation, `NativeLogin.ENABLED`
is `false`. Nothing in the running app can reach it.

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

## Errors, exactly as the web form shows them

| case | what the screen shows |
|---|---|
| a field is empty | `أدخل اسم المستخدم وكلمة المرور` / *Enter username and password* |
| the worker answers 401 | `انتهت الجلسة` / *Session expired* |
| any other non-2xx | the worker's own `error` string, verbatim |
| nothing came back | `تعذّر الاتصال` / *Could not connect* |
| the token could not be stored | `تعذّر الحفظ` / *Could not save* |

The 401 row is the web form's own behaviour, not a simplification: `api()` (`src/app.js` lines
124-127) treats every 401 as a possibly-dead session, asks `/api/me` who it is, and only when that
is refused too does it throw `auth`, which `doAuth` shows as "session expired". On a sign-in every
401 is refused, so a wrong password reads "session expired" in the web form as well.

## Turning it on

1. `NativeLogin.ENABLED = true`.
2. Add to `AndroidManifest.xml`, inside `<application>`:
   `<activity android:name=".NativeLoginActivity" android:exported="false" android:theme="@style/AppTheme"/>`
3. Open it where the sign-in belongs, e.g. `NativeLogin.startIfEnabled(this)`.

Until step 1 the activity finishes itself in `onCreate`, so an accidental manifest entry cannot
open a blank screen.

## What it does not do

The web form, after a successful sign-in, also fetches `/api/me` (for `hasPin` and the avatar),
enables push if the browser already granted notifications, calls `syncWatch()`, and then opens the
PIN screen or the chat. The native screen stops after the token is stored: the navigation, the
`/api/me` cache and push are the wiring step's business, and the page does all of them on its next
load anyway.
