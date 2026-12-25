# Native account screen (retired)

**This screen is gone.** `NativeProfileActivity` was deleted from the tree and its `<activity>` from
`AndroidManifest.xml`, by his decision: every row it held is a row on the account screen
(`NativeOwnerDashActivity`, see `NATIVE-OWNER-DASH.md`), so two screens were two ways to do the same
thing.

| what the profile screen had | where it is now |
| --- | --- |
| the picture, and Edit photo | the avatar and **تعديل الصورة / Edit photo** at the top of the account screen, through the same `NativePicture` flow |
| Change display name | **الاسم** in **حسابي**, the shared `NativeDashSections.editDisplayName` form |
| Change username | **اسم المستخدم** in **حسابي**, the shared `editUsername` form |
| Change password | **كلمة المرور** in **حسابي**, the shared `editPassword` form |
| Set up a passkey (and its state) | **مفتاح المرور** under **الاسترداد**, the same `passkeySetUp` call |
| Sign out | **تسجيل الخروج**, the last row of **حسابي**: it asks first, then `POST api/logout` and the phone's own sign-out |

The four entries that used to open it - `MainActivity`'s `openNativeAccount`, `openNativeProfile`
and the two `reopenLastNative` tags (`profile`, `account`) - were rewritten to name
`NativeOwnerDashActivity.open(...)` directly, and the `startIfEnabled` shim that briefly stood in
their place is gone with the screen. No bridge method names a screen that no longer exists.

`NativeProfile.java` stays: it is the account's calls (token, `me`, `call`, the picture upload,
`logout`, `clearSession`), and the chat, the account screen and the picture flow all read them.

---

The rest of this file is the record of what that screen was, kept because the rows, the numbers and
the endpoints did not change - only the screen they are drawn on.


`NativeProfileActivity` is the account block and the page's settings sheet rows, native: the
picture, the display name, the username, the password, the passkey, and sign out. It is **on**: the
page's settings sheet opens it from the account block itself (`#acctRow`), which reaches the app
through `MainActivity`'s `openNativeProfile` bridge; `NativeProfile.ENABLED` is `true` and the
activity is declared in `AndroidManifest.xml`.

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
| `POST api/upload?name=avatar.enc` | the sealed bytes (see "The picture is sealed" below) | `{key}` |
| `POST api/account/avatar` | `{"key":"..."}` | `{ok, avatar}` |
| `GET api/media/<key>?t=<token>` | - | the picture itself |
| `POST api/logout` | - | `{ok}` |

The username and password changes are the owner's alone: the worker answers a member with
`تغيير اسم المستخدم من حساب المالك فقط` / `تغيير كلمة المرور من حساب المالك فقط`, and the screen
shows that text as it comes.

## What is stored, and where

Nothing new. The screen reads the session from the copy of the page's own keys that the page pushes
across the bridge: the page owns `ph_t` in its WebView `localStorage` and mirrors every write of it
through `PhoneHealthBridge.pref()` (`src/app.js` lines 1206-1220) into `WebSession`
(`MainActivity.pref` -> `WebSession.write`), and `NativeProfile.token()` is `WebSession.read(ph_t)`.
That is the same value the page signs in with, not a second session and not a second store. The
copy is refreshed on every write and pushed once at page load, so a session that predates this
build is in the mirror too; a token the worker has already dropped answers 401 here and the screen
clears the copy.

Sign-out removes `ph_t` and `ph_last` from that copy, which is what the page's `logoutLocal()` does
to its own store (`src/app.js` lines 1697-1701), and stops `WatchService` the way the page's
`stopWatch` bridge call does. The page's in-memory session is dropped by the page itself: its next
request answers 401 and it signs out there. The password never leaves the request body.

## The look

The app's identity, not the page's: `native_accent` (#03CF78) from `res/values/colors.xml`, a rounded
account card with the picture as a disc, one rounded row per action with a chevron, red for sign
out, rounded fields inside the edit dialogs, and a light/dark pair that follows the phone's `uiMode`
(read in code, so no theme and no manifest change). No window flags are set, so screenshots keep
working; back just closes the screen and lands on the chat underneath.

The picture is picked with the stock gallery (`ACTION_PICK` on MediaStore with the collection and
the type set together, the same picker `MainActivity.pickFromGallery` opens) and cut to the middle
square at 256px, JPEG quality 88 - the same size and quality the page writes. The page lets you
drag and zoom the crop; this takes the middle of the picture, so it shows the square it would
upload and waits for a yes (`native_profile_picture_confirm`) before a byte leaves the phone.

## The picture is sealed

The picture is the one file the worker used to be able to read: `api/upload` stores the bytes it is
given and `api/media` serves them back as they were. So the JPEG is sealed on the phone first, in
`AvatarSeal.java`: AES-256-GCM, a fresh 32-byte key and a fresh 12-byte IV per picture, and the body
that goes up is `PHA1` + IV + ciphertext + tag. The worker stores ciphertext it cannot open, and
**no server route changed** - the upload, the account's key and the media read are the same three
calls with the same shapes.

The key stays on the phone, in the private prefs file the rest of the native side uses (`ph`, key
`ph_avatar_keys`, the last six kept as `{k,s}` newest first), and is never sent anywhere. A
reinstall, a cleared data folder, or a picture uploaded before this change has no key: the read
answers null and the screens draw the letter they already draw. A body that is not sealed (a
picture from before this change, which starts with the JPEG magic and never with `PHA1`) is painted
as it is, so an old avatar does not turn into a letter.

## How it is wired in

1. `NativeProfile.ENABLED = true` (`NativeProfile.java`).
2. `NativeProfileActivity` is declared in `AndroidManifest.xml`, `exported="false"`, portrait.
3. `MainActivity`'s bridge has one method, `openNativeProfile()`, whose one line calls
   `NativeProfile.startIfEnabled(MainActivity.this)` - the same shape as `openNativeAccount()`.
4. The page's settings sheet opens it from the account block itself (`#acctRow`: the picture, the
   name and "الحساب المرتبط"), wired in `src/app.js`. The avatar inside the block keeps its own job
   (choosing a picture), and a build from before this screen answers `openNativeAccount()` instead,
   so the block is never a dead tap while the page and the APK are out of step. The page closes the
   sheet before it opens the screen, so the screen is not sitting behind an open sheet when it
   comes back.

This is now the only account screen the app opens. `NativeAccountActivity` was removed from the
tree and from the manifest; `openNativeAccount()` stays on the bridge for the page that predates
this screen (its "manage account" row calls it), and it opens this screen too.

The owner dashboard is **not** on this screen any more: it is a screen of its own
(`NativeOwnerDashActivity`, `NATIVE-OWNER-DASH.md`), opened from the settings screen's row that
exists only for the owner. This screen is the account block - picture, name, username, password,
passkey, sign-out - for both accounts.

The passkey row was moved here from that screen: `Passkeys.isSupported()` decides whether it is
drawn at all, and the ceremony takes the session this screen already read - no second WebView, no
second read of the same key.

A session that ends on this screen is the page's own problem too: the mirror it reads is cleared,
and the page signs out the next time it asks the worker anything (a 401 signs it out everywhere).
Nothing here reloads the page.

The account block is the one thing the page caches that this screen changes, so opening the sheet
re-reads `/api/me` and repaints it (`phAccountRefresh`, `src/app.js`): a name or a picture changed
here is the one the sheet shows, without a reload.

## The owner dashboard, inside this screen

The page's owner dashboard is not a screen of its own: its four sections (my account, the other
phone, recovery, the day's usage) are laid into this screen, between the header and the sign-out
row, and they are built only when the worker's own answer (`GET api/me` -> `user.isOwner`) says the
account is the owner's. The other account's screen is the screen it has always been. The app-lock
row and the passkey state belong to the account block, so they sit with the rows above.

The sections, the gate, the routes and the values that are a dash when nothing answers them are in
`android/NATIVE-OWNER-DASH.md`.

## What it does not do

* The page's **peer profile** screen (`openProfile`, `src/app.js` lines 639-668): the other
  person's media/files/links tabs, the safety number, mute, and the "message" button. Those are
  their own screens.
* The page's **peer management** screen (`openManage`, lines 10677-10696): an owner editing the
  other account. Different job, different endpoints (`api/manage/peer`).
* Drag-to-frame on the avatar, the page's toast styling, and the "clear all chats" row.
