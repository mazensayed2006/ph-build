# Native account screen

`NativeProfileActivity` is the account block and the four rows of the page's settings sheet, native:
the picture, the display name, the username, the password, and sign out. It is written and it is
**off**: `NativeProfile.ENABLED` is `false`, nothing calls `startIfEnabled()`, and the activity is
not declared in `AndroidManifest.xml`. Nothing in the running app can reach it.

It reads the session the page already has and writes nothing of its own: the password is never
stored, and the only thing this screen ever removes is the session the page itself owns.

## The endpoints

All on `MainActivity.BASE` (`https://phone-health-preview.studentmailmail28.workers.dev/`), sent
with `Authorization: Bearer <token>` (`src/api.js`).

| call | body | answer |
|---|---|---|
| `GET api/me` | - | `{user:{id,username,displayName,isOwner}, hasPin, avatar, peer}` |
| `POST api/account/display` | `{"displayName":"...","peerName":"..."}` | `{ok, displayName, peerName}`; `400 {"error":"اكتب الاسم"}` |
| `POST api/account/username` | `{"username":"...","current":"..."}` | `{ok, username}`; `403` owner-only, `403 {"error":"كلمة المرور الحالية خطأ"}`, `400` invalid username, `409 {"error":"الاسم مستخدم بالفعل"}` |
| `POST api/password` | `{"current":"...","next":"..."}` | `{ok}`; `403` owner-only, `403` wrong current password, `400 {"error":"كلمة المرور قصيرة"}` (under 8) |
| `POST api/upload?name=avatar.jpg` | the JPEG bytes | `{key}` |
| `POST api/account/avatar` | `{"key":"..."}` | `{ok, avatar}` |
| `GET api/media/<key>?t=<token>` | - | the picture itself |
| `POST api/logout` | - | `{ok}` |

The username and password changes are the owner's alone: the worker answers a member with
`تغيير اسم المستخدم من حساب المالك فقط` / `تغيير كلمة المرور من حساب المالك فقط`, and the screen
shows that text as it comes.

## What is stored, and where

Nothing new. The screen reads the token the page keeps in this app's WebView `localStorage` under
`ph_t` (`src/app.js` line 82) and signs out by removing `ph_t` and `ph_last`, which is exactly what
the page's `logoutLocal()` does (`src/app.js` lines 1697-1701). It also stops `WatchService`, the
same thing the page's `stopWatch` bridge call does. The password never leaves the request body.

## The look

The app's identity, not the page's: `native_accent` (#03CF78) from `res/values/colors.xml`, a rounded
account card with the picture as a disc, one rounded row per action with a chevron, red for sign
out, rounded fields inside the edit dialogs, and a light/dark pair that follows the phone's `uiMode`
(read in code, so no theme and no manifest change). No window flags are set, so screenshots keep
working; back just closes the screen and lands on the chat underneath.

The picture is picked with the stock gallery (`ACTION_PICK` on MediaStore, the same picker
`MainActivity.pickFromGallery` opens) and cut to the middle square at 256px, JPEG quality 88 - the
same size and quality the page writes. The page lets you drag the crop; this does not.

## Turning it on

1. `NativeProfile.ENABLED = true`.
2. Add to `AndroidManifest.xml`, inside `<application>`:
   `<activity android:name=".NativeProfileActivity" android:exported="false" android:theme="@style/AppTheme"/>`
3. Open it where the settings belong, e.g. `NativeProfile.startIfEnabled(this)`.

Until step 1 the activity finishes itself in `onCreate`, so an accidental manifest entry cannot
open a blank screen. This screen needs no reload afterwards: it changes nothing the page caches,
except after sign out, where the page has to be reloaded to drop its in-memory session.

## What it does not do

* The page's **peer profile** screen (`openProfile`, `src/app.js` lines 639-668): the other
  person's media/files/links tabs, the safety number, mute, and the "message" button. Those are
  their own screens.
* The page's **peer management** screen (`openManage`, lines 10677-10696): an owner editing the
  other account. Different job, different endpoints (`api/manage/peer`).
* Drag-to-frame on the avatar, the page's toast styling, and the "clear all chats" row.
