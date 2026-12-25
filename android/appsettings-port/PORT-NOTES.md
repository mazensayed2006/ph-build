# appsettings-port — their settings routes and screens, stage 2 of port/account-settings

## What this is

Their `org.signal.appsettings` package, which is their `feature/app-settings` module, copied
verbatim from `signalapp/Signal-Android` at commit `c05596c` (8.40.2,
`app/build.gradle.kts:34` reads `canonicalVersionName = "8.40.2"`).

Measured at that commit, main source set only:

- `feature/app-settings/src/main/java/org/signal/appsettings` — **186 files, 19,994 lines**, all
  Kotlin.

That is the whole module source: the settings home screen, the route and navigation types
(`routes/`), and every settings screen it owns (`about`, `account`, `advancedpin`, `advancedprivacy`,
`appearance`, `appicon`, `backups`, `badges`, `chats`, `dataandstorage`, `deleteaccount`,
`editprofile`, `expiretimer`, `exportaccountdata`, `help`, `hiddencontacts`, `home`, `invite`, `labs`,
`managestorage`, `mutednotifications`, `notificationprofilecreated`, `notifications`, `passkeysetup`,
`phonenumberprivacy`, `privacy`, `profilename`, `screenlock`, `selectrecipients`, `totp`,
`totpcodeentry`, `totpsetup`, `twofactornameentry`, `twofactorverify`, `updates`,
`usernamecolorpicker`, `usernameedit`, `usernamelinks`), plus three root files
(`AppSettingsLazyColumn.kt`, `ModifierExtensions.kt`, `ProgressTonalButton.kt`).

This is what the rest of the tree already asks for: 23 files in the ports already on main import
`org.signal.appsettings.*` (`routes.AppSettingsRoute`, `routes.AppSettingsNavigationEvent`,
`appSettingsScreen`, `about.EditAboutScreen`, `profilename.EditProfileNameScreen`,
`usernameedit.UsernameEditScreen`, `appicon.AppIconUtility`, `usernamelinks.UsernameQrCodeColorScheme`,
`R`), and stage 1 of this branch asks for 20 more of its keys.

## Where it lands

`android/appsettings-port/org/signal/appsettings/` — parked, **not** in `java.srcDirs` or
`kotlin.srcDirs`, per `android/MERGE-NOTES.md`. Nothing outside this directory is touched.

## Declared edits — none

The package is byte-identical to theirs: `diff -r` against the tarball reports zero differences.

Their own `R` is left as `org.signal.appsettings.R` (51 files import it, one aliases it as
`AppSettingsR`), because it is a module `R`, not the app `R`. It needs the same forwarding shim the
wiring branch already carries for `org.signal.core.ui.R` — a file at
`android/glue/org/signal/appsettings/R.kt` with their names forwarded to our `R`. That file is
outside my packages, so I did not write it; it is the one glue item this stage needs.

`org.signal.core.ui.R as CoreUiR` (34 files) is covered by the shim that already exists.

The module's own `res/` (26 drawable, 8 drawable-night, a default `values/` and 70 locale folders) is
not copied; `RESOURCES.md` is its inventory.

## Duplicates

None. Zero exact-path duplicates. Two files share a name with a file already in the tree and are
neither the same file nor the same package:

- `notifications/Banner.kt` (package `org.signal.appsettings.notifications`) vs
  `bubble-port/org/thoughtcrime/securesms/banner/Banner.kt` (package
  `org.thoughtcrime.securesms.banner`) — 99 differing lines, different screens.
- `ModifierExtensions.kt` (package `org.signal.appsettings`) vs
  `ui-port/org/signal/core/ui/compose/ModifierExtensions.kt` (package `org.signal.core.ui.compose`)
  — 190 differing lines, different extensions.

## The three features he removed

- **Stories** — the settings home row that opens it (`home/AppSettingsScreen.kt:245-249`, icon
  `SignalIcons.Stories`, event `AppSettingsEvent.StoriesClicked` in `home/AppSettingsEvent.kt:47`) and
  the story-archive labs toggle (`labs/LabsSettingsScreen.kt:38` `ROW_STORY_ARCHIVE`, `:83-86` the row
  and its "Story Archive" label, `labs/LabsSettingsEvent.kt:20`, `labs/LabsSettingsState.kt:15`).
- **Payments** — `badges/**`, 7 files: `BadgeGrid.kt`, `BadgesOverviewScreen.kt`,
  `BadgesOverviewState.kt`, `BadgesOverviewEvent.kt`, `SelectFeaturedBadgeScreen.kt`,
  `SelectFeaturedBadgeState.kt`, `SelectFeaturedBadgeEvent.kt`. These are their donation badges
  (monthly-donation badge, cancelled-donation badge, the "support us" grid); no other screen here is
  a payments screen.
- **Verify-identity** — nothing in this module belongs to it.

## Brand, left for the res stage rather than invented

- No body changed. `RESOURCES.md` lists all **715** resource keys this module reads, none of which
  exist in our `android/res` yet, and quotes the **58** string and plural bodies that name their app
  or advertise their product.
- Hardcoded brand text in the code, left exactly as theirs:
  - `appicon/AppIconSelectionScreen.kt:313` — the default icon name returned as `"Signal"`.
  - `badges/BadgesOverviewScreen.kt:125-128` and `badges/SelectFeaturedBadgeScreen.kt:146-148` — the
    preview badge names `"Signal Star"`, `"Signal Planet"`, `"Signal Heart"`, `"Signal Boost"`.
  - `invite/InviteScreen.kt:110` — the preview invite text `"Join me on Signal!"`.

## What this module needs that is still missing

43 imported symbols resolve to packages not in the tree yet: `org.signal.core.ui.compose` (15) and
`...compose.split` (9) — parts of their core/ui module not in `ui-port` yet;
`org.signal.uicomponents.codeentryfield` (4); `org.signal.core.util` (3); `org.signal.emoji` (2);
`org.signal.passwordmanager` (2); single symbols from `org.signal.core.models`, `core.models.media`,
`core.ui.navigation`, `core.ui.biometrics`, `org.signal.donations` and `org.signal.signallogin.beta`.
