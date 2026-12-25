# The account screen («الحساب»), a screen of its own

The page has an owner dashboard of its own (`src/index.html` lines 412-490, `src/app.js` lines
879-1180): four sections - my account, the other phone, recovery, the day's usage. His decision was
that the app gets a screen for it: `NativeOwnerDashActivity`. It is called **«الحساب» / Account** on
every row and as its own title, whoever is looking at it, and it opens from the chat's own ⋮: a row
in the conversation settings, and the same row on the empty chat that has nobody paired yet. Native,
with no page anywhere in the path. It used to sit in the app's settings screen; that row is gone, so
the health screen has no way into it. The four sections are built by `NativeDashSections` into that
screen's one column, in his order: the avatar and its button, then **my account**, then **the other
party**, then **recovery**, and **the day's usage** last. The shape is the picture he sent
(224970043) and it is matched row for row: a small icon, the label, the value, a chevron, and - on
the four rows that need it - a small ⓘ.

It was first laid into the account screen, and for a while there were two screens with the same
rows on them. The account screen (`NativeProfileActivity`) is **retired**: everything it held is a
row here - the picture, the display name, the username, the password, the passkey and the sign-out -
so this is now the only account screen in the app. The edits are shared, not copied:
`NativeDashSections.editDisplayName/editUsername/editPassword` and `NativePicture` are the same forms
and the same picture flow the retired screen used. `NATIVE-PROFILE.md` keeps the record of what that
screen was and the table of where each of its rows went.

Nothing new is stored and nothing is a second session: every call goes through
`NativeProfile.call`, which sends the same `ph_t` token the page signed in with.

## The four sections

| section | rows (with the row's icon) | what each one does |
| --- | --- | --- |
| **the avatar** (no section) | the letter, the picture when there is one, and **تعديل الصورة / Edit photo** | the picture is the account's: the button opens `NativePicture`, the same picker, square, confirm and upload the account screen uses |
| **حسابي / My account** | الاسم (person) · اسم المستخدم (@) · كلمة المرور (lock) · قفل التطبيق (face) · تسجيل الخروج (red, no icon) | الاسم opens the shared display-name form, اسم المستخدم the shared username form, كلمة المرور the shared password form. قفل التطبيق is the PIN row: its value is "مش مقفول" / "Not locked", "رقم سري" / "PIN", or "رقم سري + بصمة" / "PIN + fingerprint". تسجيل الخروج is the profile screen's last row, moved here when that screen was retired: it asks first, then `POST api/logout` and the phone's own sign-out, and it closes the screen |
| **الطرف التاني / The other party** | the card (letter, name, "متصل الآن" / "آخر ظهور") · اسم المستخدم (@) · كلمة المرور (lock) · ربط جهاز جديد (circular arrow) · إزالة الجهاز (phone, red) | `GET api/manage/peer` for the state, `POST api/manage/peer` for the username and the password, `POST api/manage/peer/provision` for the eight-character code, `POST api/manage/peer/revoke` for the removal |
| **الاسترداد / Recovery** | مفتاح المرور (passkey) (key) · كود الاسترداد بتاعي (QR) | the passkey row asks `Passkeys.status` and runs the ceremony on tap; the recovery row shows the words the page already holds (`ph_rec_words`), numbered in two columns |

The recovery sheet carries **نسخ الكلمات / Copy the words** beside Close, because the code is
useful only once it is off the phone: the row's own line says "print it and keep it off the phone"
and a sheet you can only read cannot be printed. It copies the words in one line, in the order they
are numbered - the same string the page's `#recCopy` copies and the restore field takes - and the
button stays dead while the sheet has no words on it (the code is still being made on the other
phone, or the route did not answer). Nothing is copied on open: the words leave the screen only when
he taps the button.

**The words are behind the chat PIN**, the way the page keeps them (`src/app.js` `recOpen` →
`pinAsk`): `showWords()` asks the server (`POST api/pin/verify`) when the account has a PIN or the
phone holds one, and only a good answer opens the sheet - closing the form reveals nothing. A phone
with no PIN has nothing to ask for and goes straight in. The page remembers a good answer for the
life of the page; this asks every time the sheet opens, which is the stricter half of the same rule.
| **الاستخدام / Usage** | one line and a thin bar (clock) | `GET api/usage`, shown as `≈ used of limit · percent`, with the page's own "estimated" note when the answer is degraded. No card title: the section header says what it is |

A fifth section - privacy and encryption - was dropped by his decision and is not built. The
appearance row is not here either, and it has no value: the settings screen's row describes the
policy ("follows the system setting") and shows no result beside it.

## The gate, in three places

1. **The row.** `IndividualSettingsScreen` (the chat's conversation settings) draws one row,
   «الحساب», which calls `NativeOwnerDashActivity.open(context)` - the context walk lives there, and
   the switch is still `NativeDash.ENABLED`. The row is not gated by `isOwner`: the screen decides
   what an account may see once it is open, and the worker refuses the owner's routes to anyone
   else.
1b. **The same row on the empty chat.** `ConversationHostActivity.waitingPage` draws that row too -
   same name, same icon, same call - because the chat with nobody on the other end yet is still the
   chat he opens, and the way into his account cannot depend on a conversation existing. It is one
   row under the ⋮, not a second dashboard button, and it disappears with `NativeDash.ENABLED`.
2. **The screen.** `NativeOwnerDashActivity` asks the same question when it opens and closes itself
   if the answer is no, so a row that somehow opened it still cannot show an empty page.

`NativeDashSections.build()` checks the same flag a third time, so no section is built and no route
is called for an account that is not the owner's. The one row the other account keeps is **تسجيل
الخروج**, below its pairing rows: the retired profile screen served both accounts and had a sign-out
on it, and taking that screen away must not take the way out away from the phone that is not the
owner's. The flag is never taken from a row that opened the
screen, and it is never cached on the phone.

`/api/manage/peer`, `/api/manage/peer/provision`, `/api/manage/peer/revoke` and
`/api/account/username` answer `403` to anyone else on the server as well, so a screen that
somehow got past the gate would still be refused by the worker, and its words are what the form
shows.

## A value the route does not answer is a dash

The other phone's state, the usage line, the recovery words and the passkey state all start as
`—`. They are replaced only by an answer that actually carries the value:

* the other phone: `appSeen` from `/api/manage/peer`; within two minutes it reads "online now",
  otherwise "last seen HH:MM", and `—` when the route answered without it or did not answer at all.
* usage: `used` and `limit`; if either is missing the line stays `—` and the bar is hidden.
* passkey: `Passkeys.status` (the bridge's own answer); `—` until it comes back.

Nothing on this screen guesses a number, and nothing shows a state it was not told.

## The little i, on four rows only

His decision (224976250), after seeing the first version: too many. Four rows carry the small grey
**ⓘ** - its own tap target, so tapping it does not open the row - and tapping it opens the app's own
dialog with one sentence and one button ("تمام" / OK). Not a screen, not a sheet: `AlertDialog` with
a message and a positive button.

| row | sentence (Arabic) |
| --- | --- |
| ربط جهاز جديد | كود بيتكتب على الجهاز التاني، مرة واحدة، وبعد ساعة يبطل. |
| إزالة الجهاز | بيمسح الجهاز التاني من الحساب ويقفل المحادثة عليه، والرجوع بكود جديد. |
| كود الاسترداد بتاعي | بيسترجع المفاتيح على جهاز جديد من غير ما تطلب من حد. |
| الاستخدام | نسبة الاستهلاك من الحد، وبتتحدّث لوحدها. |

The other sentences are still in the strings (`native_dash_info_peer`, `_username`, `_display`,
`_password`, `_lock`) with no row drawing them, so turning one back on is one argument in the row
builder. The button is `native_dash_ok`.

**The small line under a row is gone** (his decision, 225019530): on the four rows that carry the
ⓘ the line under the label was saying what the ⓘ says, so reprovision, revoke and the recovery row
are one line each now, and the usage block is its line and its bar. The strings
(`native_dash_reprovision_sub`, `_revoke_sub`, `_recovery_sub`) stay in `strings.xml`, unused.

## What this screen is, finally

**Four sections, a small icon on every row, and an ⓘ on four of them** - that is the whole shape.
Two sections are **not** built
and must not be proposed again: **"terms agreed"** (his decision, 224952932: he does not want it) and
**privacy and encryption** (his earlier decision, before the screen existed). If either comes back
it is a new request from him, not an omission to fix.

## The lock

The page's `pinSetupForm` (`src/app.js` line 11656) in native form: a new PIN and its confirmation,
and the current PIN first when one is already set. The order is the page's: `POST api/pin/set`,
then `POST api/pin/verify`, and only a good answer writes the phone's own record (`PinStore.save`).
The row's value is the account's `hasPin` from `/api/me` plus the phone's fingerprint flag
(`BioUnlock.enabled`), which is what "PIN + fingerprint" means.

`PinActivity` has a setup mode of its own, but it sends no current PIN, so on an account that
already has one the server refuses it. That is why the change goes through this form instead.

## Turning it off

One constant: `NativeDash.ENABLED` (`java/com/devicehealth/app/NativeDash.java`). Set it to `false`
and the settings row is not drawn, `NativeDash.startIfEnabled` opens nothing, the screen closes
itself if it is started anyway, and no section is built and no route is called. It is the same shape
as `NativeSettings.ENABLED`, so the next person looking for the switch finds it in the same place as
the others. The retired profile screen had one too; it went with the screen.

The passkey row's state is not part of the dashboard: it belongs to the account screen's own row
and stays whatever the switch says.

## Files

* `java/com/devicehealth/app/NativeOwnerDashActivity.java` - the screen: header, the avatar and its
  button, scroll, one column, the `/api/me` read, and the owner gate.
* `java/com/devicehealth/app/NativePicture.java` - the profile picture, once: pick, square, confirm,
  upload, and the round avatar. The account screen and this one both call it.
* `java/com/devicehealth/app/NativeDash.java` - the calls: peer, provision, revoke, usage, pin set
  and verify, the page's recovery words, and `startIfEnabled` for the settings row.
* `java/com/devicehealth/app/NativeDashSections.java` - the four sections in his order, the gate,
  the rows, the forms and the sheets, and the one display-name form both screens open.
* `java/com/devicehealth/app/NativeSettingsActivity.java` - the app's settings, which no longer
  carries a row into this screen: the way in is the chat's own ⋮, not the health page.
* `java/com/devicehealth/app/ConversationHostActivity.kt` - the empty chat's one row, «الحساب»,
  beside the ⋮; the same name, the same call, gone with `NativeDash.ENABLED`.
* `java/com/devicehealth/app/NativeProfile.java` - the account's calls (token, `/api/me`, `call`,
  the picture upload, `logout`, `clearSession`), and `startIfEnabled`, which now opens this screen
  so the bridge methods that used to open the retired profile screen are not dead taps.
* `res/values/colors_native_dash.xml`, `res/values-night/colors_native_dash.xml` - the screen's
  palette, so it follows the system theme from resources.
* `java/com/devicehealth/app/NativeProfile.java` - `call` is package-private and has a JSON
  overload, so both halves of the screen send one header set and one timeout.
* `res/values/strings.xml`, `res/values-ar/strings.xml` - 53 strings, English and Arabic.
* `res/values/colors.xml` - `native_on_accent`, the ink on the avatar disc.

## What could not be verified without a build

1. The rendering itself: spacing, RTL order, the section names over their cards, the usage bar and
   the eight-character code sheet have not been seen on a device.
2. The dialogs are the platform's (`AlertDialog`), so their title and buttons follow the app theme
   and the phone's night mode; the fields inside are drawn in the screen's own colours. That mix
   has not been looked at on a phone.
3. The PIN form's numeric keyboard (`TYPE_CLASS_NUMBER | TYPE_NUMBER_VARIATION_PASSWORD`) has not
   been typed into.
4. The passkey ceremony still needs a real device with a provider (it already did).
5. `/api/usage` is answered outside the session check in `src/api.js` (it survives the daily cap);
   the screen sends the token anyway, so a signed-out phone gets the same `—` it gets for any other
   refused route.

## If he wants it somewhere else

The four sections are one class with one call site: `NativeDashSections.build(activity, colours,
token, meJson, column)`. Moving them to another screen is that one call and one container; nothing
in the class reads `NativeOwnerDashActivity`.
