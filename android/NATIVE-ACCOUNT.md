# Native account screen (retired)

**This screen is gone.** `NativeAccountActivity` was deleted, and its `<activity>` with it: the
app's account screen is `NativeProfileActivity` (see `NATIVE-PROFILE.md`), which carries the same
rows plus a working picture, the sign-out and the owner dashboard. `MainActivity`'s
`openNativeAccount()` stays on the bridge - the page's "manage account" row still calls it
(`src/app.js` openManage) - and it now opens the profile screen, so an older page gets a live screen
instead of a dead tap. `NativeAccount` stays as the data layer: `NativePeerProfile` reads the
page's token through `withToken()` and posts to `BASE`.

---

A framework-views transfer of their profile screen (`EditProfileScreen`), with About, Badges and the
QR/link row removed, plus one row that is ours: Change password.

**Not in the tree any more.** The class and its manifest entry were removed; the rows below are
kept as the record of what the screen was, and of what the profile screen now carries.

## Rows, in order

| # | row | icon | what it does |
| --- | --- | --- | --- |
| 1 | avatar 80dp + **Edit photo** | `ic_avatar_abstract_01` | opens the picture picker (see "not wired" below) |
| 2 | **Profile name** | `symbol_person_24` | `POST /api/account/display` `{displayName}` |
| 3 | footer: profile visibility | — | static text |
| 4 | divider | — | — |
| 5 | **Username** | `symbol_at_24` | asks the current password, then `POST /api/account/username` `{current, username}` |
| 6 | **Change password** (ours) | `symbol_person_24` | asks current + new, then `POST /api/password` `{current, next}` |
| 7 | footer: username | — | static text |

Removed: About, Badges, the QR/link row and its tooltip. The username footer uses the no-link
sentence only, because the QR row is gone.


## Who sees what

The login response carries no role (`/api/login` returns `{token, user:{id, username, displayName}}`),
so the screen asks the worker on open: `GET /api/manage/peer` answers **200** for the owner and
**403** ("this setting is for the owner only") for the other side.

| row | owner | other side |
| --- | --- | --- |
| avatar + Edit photo | yes | yes |
| Profile name | editable | editable |
| Username | editable | visible, not tappable |
| Change password | yes | hidden |
| footers | yes | yes |

This is not just a hidden row: `/api/account/username` and `/api/password` are owner-only on the
server and answer 403 to anyone else.

## Where every number comes from

| value | source |
| --- | --- |
| avatar 80dp, top padding 16dp | `EditProfileScreen.kt`, `Box(Modifier.size(80.dp))`, `padding(top = 16.dp)` |
| Edit photo top padding 16dp | same file, `Buttons.Small` block |
| button inner padding 16dp/8dp | `Buttons.kt`, `smallButtonContentPadding` |
| row padding 16dp horizontal, 16dp vertical | `Rows.kt`, `defaultPadding()` = `PaddingValues(horizontal = R.dimen.gutter, vertical = 16.dp)` |
| icon 24dp and the 24dp gap | `Rows.kt`, `RowIcon(Box(24.dp))` then `Spacer(width = 24.dp)` |
| divider: 16.25dp vertical padding, 1.5dp line | `Dividers.kt`, `Default()` |
| profile name row top padding 20dp | `EditProfileScreen.kt` |
| footer padding 8dp/16dp and 24dp bottom | `EditProfileScreen.kt` |
| title 22sp, row text 16sp, footer 14sp, button label 14sp | Material3 type scale (`titleLarge`, `bodyLarge`, `bodyMedium`, `labelLarge`); this port has no custom type |
| `gutter` = 16dp | upstream `core/ui/src/main/res/values/dimens.xml` |

Colours are referenced, never written as hex: `signal_colorSurface`, `signal_colorSurface2`,
`signal_colorSurfaceVariant`, `signal_colorOnSurface`, `signal_colorOnSurfaceVariant`, all of which
resolve through the app's own `material3_colors_light.xml` and `values-night/material3_colors.xml`.

Icons are their vector drawables: `symbol_arrow_start_24`, `symbol_person_24`, `symbol_at_24`,
`ic_avatar_abstract_01`. Nothing is drawn by hand.

**Font:** device default everywhere. No custom typeface, no `res/font`, no weights or italics.

## Not wired, and why

- **Edit photo** shows a message instead of uploading. The avatar endpoint is
  `POST /api/account/avatar {key}`, and the key comes from the page's media uploader
  (`uploadPlain` in `src/app.js`), which is not ported. Either that uploader gets ported or the
  button goes, as agreed earlier.
- The session token is read from the WebView's `localStorage` under `ph_t`, the same key the page
  uses. It is never written and the password is never stored on the device.

## Endpoints used

- `POST /api/account/display` `{displayName}` → `{ok, displayName}`; empty name → 400 `اكتب الاسم`
- `POST /api/account/username` `{current, username}` → 403 `كلمة المرور الحالية خطأ` / 400 invalid
  username / 409 taken / 403 owner-only
- `POST /api/password` `{current, next}` → 403 wrong current / 400 `كلمة المرور قصيرة`

The worker's own message is shown verbatim; 401 shows the session-expired string.

## Not verified

No Gradle build and no device or emulator were available, so this has been type-checked against
stubs (ecj, 0 errors) and nothing more. The screen has never been rendered by Android.
