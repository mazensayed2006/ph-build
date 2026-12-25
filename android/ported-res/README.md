# android/ported-res — resources the ported code reads, taken from their 8.40.2 tree

This directory is a resource source root of its own. It is **not** in `res.srcDirs` yet; wiring is one line:

```gradle
res.srcDirs += '../ported-res'
```

Nothing in it redefines a name our own res already has: every name below was checked against
`android/res`, `android/bubble-res`, `android/share-res`, `android/emoji-res` and `android/avatar-res`,
by type, before it was emitted. Collisions: **0**.

## Source

Their tree at `c05596c` (v8.40.2, 2026-12-18). Not only `app/src/main/res`: most of the names the ported
code reads live in their module res dirs, so the index covered `app/src/main/res`, `core/ui`,
`core/util`, `feature/*` and `lib/*` (20 res roots). Where the same name exists in more than one module,
the app module wins, then core/ui, core/util, feature/*, lib/*.

## How the set was decided

1. **Call sites.** Every `R.<type>.<name>` in the ported source (`android/*-port`, `.kt`/`.java`, build
   dirs skipped) — the same reference set the wiring build compiles against.
2. **Resource-to-resource reads.** `@type/name` and `?attr/name` inside the res dirs already ported
   (`bubble-res`, `share-res`, `emoji-res`, `avatar-res`), because a ported layout that reads a missing
   string is the same failure as code reading it.
3. **Closure.** Anything those entries themselves reference (a style parent, a `@drawable`, a
   `@string` inside a ported layout), taken only when it exists in their res and not in ours.
4. **Excluded:** every name any of our res dirs already defines (0 collisions); every name their res does
   not define at all (those are library or framework resources, listed at the end).

That yields **3127 unique names**: 2073 values entries, 376 files and **678 ids** declared as
`<item type="id">`. The wiring branch's "2,852" figure was a count of call-site occurrences, not of
unique names; the unique names behind it are these.

## Counts

| type | entries |
| --- | --- |
| string | 1905 |
| drawable | 179 |
| layout | 172 |
| plurals | 104 |
| color | 45 |
| dimen | 16 |
| style | 13 |
| raw | 9 |
| anim | 2 |
| attr | 2 |
| menu | 1 |
| id (declared) | 678 |

Values entries are written to `values/` files by type (`strings.xml`, `plurals.xml`, `arrays.xml`,
`colors.xml`, `dimens.xml`, `styles.xml`, `attrs.xml`, `ids.xml`, `drawables.xml`); file resources keep
their own type directory (`layout/`, `drawable/`, `anim/`, `menu/`, `raw/`).

## Rules applied

- Entries are copied verbatim: same key, same value, same attributes, same formatting placeholders
  (`%1$s`, `%2$d`, `%d`, `%%`) and escape sequences (`\'`, `\"`, `\n`). A rewritten body was checked to keep
  exactly the placeholders it started with.
- Internal resource keys keep their names, including keys that contain their name (e.g.
  `DonateToSignalFragment__...`, `Signal.Widget.Button...`). Only bodies were touched.
- English only. Their `values-*` translations were not ported.
- No code was touched.

## Brand rewrites

Every body that named their app or their organisation was rewritten in plain neutral English and is
listed one by one in `BRAND-REWRITES.md`, old and new, so a human can read the list and object.
The app name in those bodies is this app's own name (`Device Health`, from `app_name`), "the app" where
a name would read oddly, and their product names were dropped ("Signal PIN" -> "app PIN", "Signal Secure
Backups" -> "Secure Backups", "Signal Login" -> "Account Login").

## Not ported, on purpose

- **13 URL strings** whose whole body is one of their links (`support.signal.org`, `signal.org`). There is
  no neutral equivalent to substitute, and shipping their link would advertise them. They are listed in
  `BRAND-REWRITES.md` with their original values so a human can supply our own URL or drop the link:
  - `AccountLockedFragment__learn_more_url`
  - `AdvancedPrivacySettingsFragment__sealed_sender_link`
  - `backup_support_url`
  - `donate_faq_url`
  - `donate_url`
  - `donation_decline_code_error_url`
  - `export_account_data_url`
  - `pending_transfer_url`
  - `recovery_key_phishing_support_url`
  - `support_center_url`
  - `terms_and_privacy_policy_url`
  - `username_support_url`
  - `verify_display_fragment__link`
- **1 string with no English source**: `ReviewCardDialogFragment__d_group_members_have_the_same_name` is
  referenced by their `layout/fragment_review.xml` but exists only in their translation files; there is no
  default body to copy.

## References inside ported files that neither tree defines

These are read by ported layouts/drawables and are expected from dependencies or the framework:

`attr/actionBarSize`, `attr/actionBarStyle`, `attr/colorControlNormal`, `attr/dialogPreferredPadding`, `attr/listPreferredItemHeightSmall`, `attr/progressBarStyleLarge`, `attr/selectableItemBackground`, `attr/selectableItemBackgroundBorderless`, `attr/textAppearanceListItem`, `attr/textAppearanceMedium`, `attr/windowBackground`, `color/blue`, `dimen/material_emphasis_disabled`, `integer/config_shortAnimTime`, `style/TextAppearance.MaterialComponents.Body1`, `style/Widget.Material3.CircularProgressIndicator`

Framework refs (`@android:string/ok`, `@android:string/cancel`, `@android:color/blue`,
`@android:integer/config_shortAnimTime`) need nothing. `attr/*` are theme attributes and Material
attribute names; `style/TextAppearance.MaterialComponents.Body1` and
`style/Widget.Material3.CircularProgressIndicator` come from the Material dependency;
`dimen/material_emphasis_disabled` likewise.

## One finding for the wiring branch

`wire/stack` commit `90b68730` ("drop the 62 ported resource files that android/res already provides")
deleted `android/bubble-res/values/bubble_values.xml`, which defines 1,136 names. **1,113 of them exist in
no res dir of ours** — `android/res`, `share-res`, `emoji-res` and `avatar-res` define none of them. If that
deletion stands, the bubble module loses those names. They were not ported here because on `main` they
still exist and porting them would duplicate them; restoring the deleted file is the smaller fix.
