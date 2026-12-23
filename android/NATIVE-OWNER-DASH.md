# The owner dashboard, a screen of its own

The page has an owner dashboard of its own (`src/index.html` lines 412-490, `src/app.js` lines
879-1180): four sections - my account, the other phone, recovery, the day's usage. His decision was
that the app gets a screen for it: `NativeOwnerDashActivity`, opened from a row in the settings
screen that exists only for the owner. The four sections are built by `NativeDashSections` into that
screen's one column, in his order: **the other phone first** (the card and its rows), then **the
day's usage**, then **the recovery code**, and **the account's own lock last**.

It used to be laid into the account screen (`NativeProfileActivity`). That screen is the account
block again - picture, name, username, password, passkey, sign-out - with nothing of the dashboard
on it, so the two are no longer the same screen.

The one row the dashboard adds to the other-phone section is **"the name he sees"**
(`native_dash_peer_display`): it opens the account screen's own display-name form, which lives in
one place (`NativeDashSections.editDisplayName`) and is what both rows call.

Nothing new is stored and nothing is a second session: every call goes through
`NativeProfile.call`, which sends the same `ph_t` token the page signed in with.

## The four sections

| section | rows | what each one does |
| --- | --- | --- |
| **حسابي / My account** | the account block (picture, name, @username) and the rows the screen already had: picture, display name, username, password, **lock the app**, passkey | the first four are the screen's own rows, unchanged. **Lock the app** is new here: its value is Off / PIN / PIN + fingerprint, and tapping it sets or changes the PIN |
| **التليفون التاني / The other phone** | its picture letter, its name and state, username, password, "set up his device again", "remove the device" | `GET api/manage/peer` for the state, `POST api/manage/peer` for the username and the password, `POST api/manage/peer/provision` for the eight-character code, `POST api/manage/peer/revoke` for the removal |
| **الاسترداد / Recovery** | my recovery code | shows the words the page already holds (`ph_rec_words`), numbered in two columns; when the page has none yet it says so in the page's own sentence |
| **الاستخدام / Usage** | the day's line and bar | `GET api/usage`, shown as `≈ used of limit · percent`, with the bar and the page's own "estimated" note when the answer is degraded |

A fifth section - privacy and encryption - was dropped by his decision and is not built. The
appearance row is not here either, and it has no value: the settings screen's row describes the
policy ("follows the system setting") and shows no result beside it.

## The gate, in two places

1. **The row.** `NativeSettingsActivity` asks `GET api/me` off the UI thread when it opens and draws
   the "owner dashboard" row only when `user.isOwner` is true. No answer (offline, no session)
   leaves the row hidden: a row that opens a screen which then closes itself is worse than a row
   that was never drawn.
2. **The screen.** `NativeOwnerDashActivity` asks the same question when it opens and closes itself
   if the answer is no, so a row that somehow opened it still cannot show an empty page.

`NativeDashSections.build()` checks the same flag a third time, so no section is built and no route
is called for an account that is not the owner's. The flag is never taken from a row that opened the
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

## The little i on every row

His decision (224952932): every row explains itself. Each of the eight rows and cards carries a
small grey **ⓘ** beside its label - its own tap target, so tapping it does not open the row - and
tapping it opens the app's own dialog with one sentence and one button ("تمام" / OK). Not a screen,
not a sheet: `AlertDialog` with a message and a positive button.

The sentences are short and say what the row does, in his words:

| row | sentence (Arabic) |
| --- | --- |
| التليفون التاني (the card) | مين الطرف التاني وآخر مرة السيرفر شافه. |
| اسم المستخدم | اللي بيدخل بيه الطرف التاني، وتغييره من هنا بيسري على الجهاز التاني. |
| الاسم الظاهر عندي | الاسم اللي انت شايفه للطرف التاني، مش اللي هو شايفه. |
| كلمة المرور | بتتغير من هنا، والجهاز التاني بيسأل عليها في الدخول الجاي. |
| ربط جهازه من جديد | كود بيتكتب على الجهاز التاني، مرة واحدة، وبعد ساعة يبطل. |
| إزالة الجهاز | بيمسح الجهاز التاني من الحساب ويقفل المحادثة عليه، والرجوع بكود جديد. |
| الاستخدام | نسبة الاستهلاك من الحد، وبتتحدّث لوحدها. |
| كود الاسترداد بتاعي | بيسترجع المفاتيح على جهاز جديد من غير ما تطلب من حد. |
| قفل التطبيق | PIN بيفتح بيه التطبيق، والجهاز التاني ليه قفله لوحده. |

The strings are `native_dash_info_*` in `res/values/strings.xml` and `res/values-ar/strings.xml`
(English and Arabic), and the button is `native_dash_ok`. Every row and card on the screen has one,
the card at the top of the other-phone section included.

## What this screen is, finally

**Four sections, and an ⓘ on every row** - that is the whole shape. Two sections are **not** built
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
as `NativeProfile.ENABLED` and `NativeSettings.ENABLED`, so the next person looking for the switch
finds it in the same place as the others.

The passkey row's state is not part of the dashboard: it belongs to the account screen's own row
and stays whatever the switch says.

## Files

* `java/com/devicehealth/app/NativeOwnerDashActivity.java` - the screen: header, scroll, one column,
  the `/api/me` read, and the owner gate.
* `java/com/devicehealth/app/NativeDash.java` - the calls: peer, provision, revoke, usage, pin set
  and verify, the page's recovery words, and `startIfEnabled` for the settings row.
* `java/com/devicehealth/app/NativeDashSections.java` - the four sections in his order, the gate,
  the rows, the forms and the sheets, and the one display-name form both screens open.
* `java/com/devicehealth/app/NativeSettingsActivity.java` - the "owner dashboard" row, drawn only
  for the owner.
* `java/com/devicehealth/app/NativeProfileActivity.java` - the account block, unchanged; its
  display-name row now opens the shared form.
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
