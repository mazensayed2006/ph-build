# The owner dashboard, inside the account screen

The page has an owner dashboard of its own (`src/index.html` lines 412-490, `src/app.js` lines
879-1180): four sections - my account, the other phone, recovery, the day's usage. It is **not a
screen of its own here**. His decision was that it lives inside the native account screen, so the
four sections are laid into `NativeProfileActivity`, the screen the settings sheet's account block
opens (`#acctRow` -> `openNativeProfile`), and they are built only after the worker says the account
is the owner's.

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

## The gate

`NativeDashSections.build()` reads `user.isOwner` from the worker's own answer
(`GET api/me` -> `{user:{...}, hasPin, avatar, peer}`). An account that is not the owner's gets the
account screen it has always had, with **nothing** of the dashboard on it: no section names, no
rows, no calls. The flag is never taken from a row that opened the screen, and it is never cached
on the phone.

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
and the four sections are not built, none of their routes is called, and the account screen is the
screen it was before this work - no other file has to change. It is the same shape as
`NativeProfile.ENABLED` and `NativeSettings.ENABLED`, so the next person looking for the switch
finds it in the same place as the others.

The passkey row's state is not part of the dashboard: it belongs to the account screen's own row
and stays whatever the switch says.

## Files

* `java/com/devicehealth/app/NativeDash.java` - the calls: peer, provision, revoke, usage, pin set
  and verify, and the page's recovery words.
* `java/com/devicehealth/app/NativeDashSections.java` - the four sections, the gate, the rows, the
  forms and the sheets.
* `java/com/devicehealth/app/NativeProfileActivity.java` - three empty slots in the account screen
  (above the account block, between the password and the passkey, below the passkey), filled only
  for the owner; and the passkey row now shows its state.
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
token, meJson, topSlot, lockSlot, bottomSlot)`. Moving them to another screen is that one call and
three empty containers; nothing in the class reads `NativeProfileActivity`.
