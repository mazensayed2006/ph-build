# badges-port — their badges layer, minus the own-profile screens

## What this is

Their `org.thoughtcrime.securesms.badges` package plus the one model it hangs off, copied verbatim
from `signalapp/Signal-Android` at commit `c05596c`, which is 8.40.2 (`canonicalVersionName = "8.40.2"`).

Measured at that commit, main source set only:

- `app/src/main/java/org/thoughtcrime/securesms/badges` — **51 files, 4,425 lines**, all Kotlin.
- `core/util/src/main/java/org/signal/core/models/badges/Badge.kt` — **1 file, 62 lines**.

### What was in scope

- `badges/self` — **16 files, 1,082 lines** — is **not** ported. Those are the badge screens on the
  user's own profile (overview, featured badge, expired and canceled sheets, and the navigation
  registration that wires them). He took that surface out of this app on purpose; the files are
  listed below so the merge owner knows the omission is a decision, not an oversight.
- What is left of the package: **35 files, 3,343 lines**.

### What this branch carries

| | files | lines |
| --- | --- | --- |
| `android/badges-port/org/thoughtcrime/securesms/badges/` | 21 | 1,745 |
| `android/core-util-port/org/signal/core/models/badges/Badge.kt` | 1 | 62 |
| **total** | **22** | **1,807** |

The other **14 files, 1,598 lines** of the 35 were already in `android/bubble-port/` and are not
copied again; they are listed with their path below.

`Badge` is the single most imported piece of this layer: **45 files** in the tree outside the
package import `org.signal.core.models.badges.Badge`, and nothing provided it before this branch.

## Where it sits

- `android/badges-port/org/thoughtcrime/securesms/badges/` — their own package path, parked and
  **not** in `java.srcDirs` or `kotlin.srcDirs`, per the rule in `android/MERGE-NOTES.md`.
- `android/core-util-port/org/signal/core/models/badges/Badge.kt` — `Badge` lives in their
  `core/util` module (its path is `core/util/src/main/java/...`), and `core-util-port` is this
  repo's port of that module, so it lands there rather than in `badges-port`. That directory is
  another branch's, so it is a new file only: nothing existing there was touched.

No file outside these two paths is touched.

## What is here, by area

| area | files | lines |
| --- | --- | --- |
| `gifts/` — the gift sheet entry, `ExpiredGiftSheet` | 1 | 54 |
| `gifts/flow/` — the send-a-gift flow: start, recipient selection, confirmation, repository, view model, state, row item, Google Pay button | 9 | 852 |
| `gifts/thanks/` — `GiftThanksSheet` | 1 | 84 |
| `gifts/viewgift/received/` — the received-gift sheet's state and view model | 2 | 180 |
| `gifts/viewgift/sent/` — the sent-gift sheet's state and view model | 2 | 62 |
| `models/` — `BadgePreview`, the sample badge the profile and chat surfaces render | 1 | 70 |
| `view/` — the badge sheet: host fragment, Compose sheet, content, event, state | 5 | 443 |
| **total** | **21** | **1,745** |

### Every file

| file | lines |
| --- | --- |
| `org/thoughtcrime/securesms/badges/gifts/ExpiredGiftSheet.kt` | 54 |
| `org/thoughtcrime/securesms/badges/gifts/flow/Gift.kt` | 8 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowConfirmationFragment.kt` | 293 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowRecipientSelectionFragment.kt` | 93 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowRepository.kt` | 65 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowStartFragment.kt` | 126 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowState.kt` | 30 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftFlowViewModel.kt` | 163 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GiftRowItem.kt` | 53 |
| `org/thoughtcrime/securesms/badges/gifts/flow/GooglePayButton.kt` | 21 |
| `org/thoughtcrime/securesms/badges/gifts/thanks/GiftThanksSheet.kt` | 84 |
| `org/thoughtcrime/securesms/badges/gifts/viewgift/received/ViewReceivedGiftState.kt` | 36 |
| `org/thoughtcrime/securesms/badges/gifts/viewgift/received/ViewReceivedGiftViewModel.kt` | 144 |
| `org/thoughtcrime/securesms/badges/gifts/viewgift/sent/ViewSentGiftState.kt` | 9 |
| `org/thoughtcrime/securesms/badges/gifts/viewgift/sent/ViewSentGiftViewModel.kt` | 53 |
| `org/thoughtcrime/securesms/badges/models/BadgePreview.kt` | 70 |
| `org/thoughtcrime/securesms/badges/view/ViewBadgeBottomSheetDialogFragment.kt` | 58 |
| `org/thoughtcrime/securesms/badges/view/ViewBadgeSheet.kt` | 89 |
| `org/thoughtcrime/securesms/badges/view/ViewBadgeSheetContent.kt` | 263 |
| `org/thoughtcrime/securesms/badges/view/ViewBadgeSheetEvent.kt` | 11 |
| `org/thoughtcrime/securesms/badges/view/ViewBadgeSheetState.kt` | 22 |
| `org/signal/core/models/badges/Badge.kt` (in `core-util-port`) | 62 |

## The 14 files already in `bubble-port`, not duplicated

Every one of these is in `android/bubble-port/org/thoughtcrime/securesms/badges/`, at the same
relative path, and every one differs from `c05596c` only by the `com.devicehealth.app.R` import
where it has one:

| file | lines | where |
| --- | --- | --- |
| `BadgeImageView.kt` | 129 | `bubble-port` |
| `BadgeRepository.kt` | 118 | `bubble-port` |
| `Badges.kt` | 86 | `bubble-port` |
| `gifts/ExpiredGiftSheetConfiguration.kt` | 82 | `bubble-port` |
| `gifts/GiftMessageView.kt` | 113 | `bubble-port` |
| `gifts/Gifts.kt` | 74 | `bubble-port` |
| `gifts/OpenableGift.kt` | 55 | `bubble-port` |
| `gifts/OpenableGiftItemDecoration.kt` | 308 | `bubble-port` |
| `gifts/viewgift/ViewGiftRepository.kt` | 56 | `bubble-port` |
| `gifts/viewgift/received/ViewReceivedGiftBottomSheet.kt` | 284 | `bubble-port` |
| `gifts/viewgift/sent/ViewSentGiftBottomSheet.kt` | 97 | `bubble-port` |
| `load/GiftBadgeModel.kt` | 104 | `bubble-port` |
| `models/BadgeDisplay112.kt` | 56 | `bubble-port` |
| `models/BadgeDisplay160.kt` | 36 | `bubble-port` |

Five of them (`Badges.kt`, `BadgeRepository.kt`, `load/GiftBadgeModel.kt`, `gifts/OpenableGift.kt`,
`gifts/viewgift/ViewGiftRepository.kt`) are byte-identical to theirs; the other nine carry the one R
import. Nothing in this branch's 22 files duplicates any of them, by exact path or by class name.

## The 16 files skipped, `badges/self` — his decision

| file | lines |
| --- | --- |
| `BadgesNavigation.kt` | 27 |
| `expired/ExpiredBadgeSheet.kt` | 64 |
| `expired/ExpiredBadgeSheetContent.kt` | 193 |
| `expired/ExpiredBadgeSheetEvent.kt` | 14 |
| `expired/ExpiredBadgeSheetState.kt` | 17 |
| `expired/ExpiredOneTimeBadgeBottomSheetDialogFragment.kt` | 43 |
| `expired/MonthlyDonationCanceledBottomSheetDialogFragment.kt` | 205 |
| `expired/MonthlyDonationCanceledState.kt` | 21 |
| `expired/MonthlyDonationCanceledViewModel.kt` | 80 |
| `featured/SelectFeaturedBadgeEntry.kt` | 55 |
| `featured/SelectFeaturedBadgeFragment.kt` | 23 |
| `featured/SelectFeaturedBadgeViewModel.kt` | 80 |
| `overview/BadgesOverviewEntry.kt` | 49 |
| `overview/BadgesOverviewFragment.kt` | 34 |
| `overview/BadgesOverviewRepository.kt` | 77 |
| `overview/BadgesOverviewViewModel.kt` | 100 |
| **total** | **1,082** |

What that removes: the badge overview, the featured-badge picker, the expired-badge sheet, the
"monthly donation canceled" sheet, and `registerBadgeScreens`, the function that registers their
two routes with the settings navigation. Nothing in this branch imports any of them.

**Three call sites in the tree already import the skipped package** and will not compile while it
stays out. They are the merge owner's to remove, not mine to edit:

- `android/settings-port/org/thoughtcrime/securesms/components/settings/app/AppSettingsNavigationActivity.kt:25` — `registerBadgeScreens`
- `android/settings-port/org/thoughtcrime/securesms/components/settings/app/subscription/completed/InAppPaymentsBottomSheetDelegate.kt:22` — `MonthlyDonationCanceledBottomSheetDialogFragment`
- `android/bubble-port/org/thoughtcrime/securesms/profiles/manage/editprofile/EditProfileNavigation.kt:28` — `registerBadgeScreens`

The newer Compose half of the same surface is already in the tree as `org.signal.appsettings.badges`
(7 files, 686 lines, `appsettings-port`); nothing outside `appsettings-port` references it, so it is
present but unreached, not a second copy of what was skipped.

## Declared edits — 8 files, 16 changed lines

Their `org.thoughtcrime.securesms.R` becomes our `com.devicehealth.app.R`, one import line each:

| file | line |
| --- | --- |
| `gifts/flow/GiftFlowConfirmationFragment.kt` | 23 |
| `gifts/flow/GiftFlowRecipientSelectionFragment.kt` | 11 |
| `gifts/flow/GiftFlowStartFragment.kt` | 12 |
| `gifts/flow/GiftRowItem.kt` | 5 |
| `gifts/thanks/GiftThanksSheet.kt` | 12 |
| `models/BadgePreview.kt` | 5 |
| `view/ViewBadgeSheet.kt` | 20 |
| `view/ViewBadgeSheetContent.kt` | 48 |

`diff -r` against the downloaded source reports exactly those 8 files differing and 16 changed
lines: eight imports and nothing else. No package path was rewritten, no resource key renamed, no
body touched, no line reordered, and the copyright headers are theirs.

`Badge.kt` is byte-identical to theirs: it refers to no resource, no `BuildConfig` and no string.

## Left exactly as theirs, and what it needs at wiring

- `import org.signal.core.ui.R as CoreUiR` (3 files: `GiftFlowStartFragment.kt`, and
  `GiftMessageView.kt` and `OpenableGiftItemDecoration.kt` in `bubble-port`). The glue file
  `android/glue/org/signal/core/ui/R.kt` on `wire/stack` is generated from call sites and carries
  neither of the two names this layer asks of it: **`style.Signal_Text_Headline`** and
  **`color.core_ultramarine`**. Both must be added there, or the style and colour must exist in our
  own `res` under those names.
- `import org.thoughtcrime.securesms.BuildConfig` (`bubble-port`'s `Badges.kt:8`) reads
  `BuildConfig.BADGE_STATIC_ROOT` to build badge image URIs. The glue `BuildConfig.kt` carries it as
  `""` on purpose, like their other hosts; with it empty, badge art resolves to a path with no host
  and will not load. Their value is `https://updates2.signal.org/static/badges/`, which is their
  CDN: pointing it anywhere is a decision for the wiring owner, not for this port.
- `import org.thoughtcrime.securesms.MainActivity` (`GiftFlowConfirmationFragment.kt:22`, used at
  `:271` as `MainActivity.clearTop(requireContext())` to clear back to the app's main screen). Our
  app's main activity is `com.devicehealth.app.MainActivity` and has no `clearTop`. Left as theirs
  rather than invented: see the gaps below.

## Resources it needs

85 references across the 35 files: **40 strings, 5 plurals, 12 layouts, 17 ids, 5 drawables, 6
styleables**. One exists in our `android/res` today (`drawable/ic_keyboard_24`); **84 do not**. The
res stage carries them.

The string and plural bodies that name their app or advertise their product, left untouched as
theirs, each of them a person-visible line:

| key | body |
| --- | --- |
| `preferences__donate_to_signal` | Donate to Signal |
| `donate_url` | https://signal.org/donate |
| `ViewBadgeBottomSheetDialogFragment__s_supports_signal` | %1$s supports Signal |
| `ViewBadgeBottomSheetDialogFragment__s_supports_signal_with_a_donation` | %1$s supports Signal with a donation. Signal is a nonprofit with no advertisers or investors, supported only by people like you. |
| `ViewBadgeBottomSheetDialogFragment__s_supports_signal_with_a_monthly` | %1$s supports Signal with a monthly donation. Signal is a nonprofit with no advertisers or investors, supported only by people like you. |
| `ViewBadgeBottomSheetDialogFragment__your_device_doesn_t_support` | Your device doesn't support in-app donations, so you can't subscribe to earn a badge. You can still support Signal by making a donation on our website. |
| `GiftThanksSheet__youve_made_a_donation` | You've made a donation to Signal on behalf of %1$s. They'll be given the option to show their support on their profile. |
| `GiftMessageView__s_donated_to_signal_on` | %1$s donated to Signal on your behalf |
| `ViewReceivedGiftBottomSheet__s_made_a_donation_to_signal` | %1$s made a donation to Signal on your behalf! Show your support for Signal on your profile. |
| `ViewSentGiftBottomSheet__youve_made_a_donation_to_signal` | You've made a donation to Signal on behalf of %1$s. They'll be given the option to show their support on their profile. |
| `plurals/GiftFlowStartFragment__support_signal_by` | Support Signal by making a donation for a friend or family member who uses Signal. They'll receive a badge to display on their profile for %1$d day/days |

Two keys name them without saying it in the body, so the key stays and only the body is ours to
write: `DonateToSignal__donation_amount_too_high`, `DonateToSignalFragment__you_can_send_up_to_s_via_bank_transfer`.

Hardcoded brand text in the code, left exactly as theirs:

- `view/ViewBadgeSheetContent.kt:233` — the sample badges `"Signal Star"`, `"Signal Boost"`,
  `"Signal Planet"`. They are the arguments of a `@PreviewWrapper` sample only; no shipped screen
  reads them, but they are hardcoded strings a person could see in a preview.

Nothing else in these files is user-visible brand text. `Signal_Text_Headline` and the
`ViewBadgeBottomSheetDialogFragment__*` keys are internal names and keep their spelling.

## Duplicates

None for the 22 files here: zero exact-path matches and zero class-name matches anywhere else in
the tree. The 14 that are already in `bubble-port` are named above.

## What it needs that is not in the tree

Their code, 12 gaps:

| missing | needed by | what it is |
| --- | --- | --- |
| `org.signal.glide.badges.BadgeSpriteTransformation` | `BadgeImageView`, `settings-port/.../BadgeImage.kt` | their `core/glide` module, not ported |
| `org.signal.glide.load.OkHttpStreamFetcher` | `load/GiftBadgeModel.kt` | same module |
| `org.signal.donations.InAppPaymentType`, `org.signal.donations.R.layout.donate_with_googlepay_button` | `GiftFlowConfirmationFragment`, `GiftFlowRepository`, `GiftFlowStartFragment`, `GooglePayButton` | their `lib/donations` module, not ported |
| `org.signal.core.ui.activityViewModel` | `GiftFlowConfirmationFragment:15`, `GiftFlowRecipientSelectionFragment:9`, `GiftFlowStartFragment:7` | their `core/ui`; `ui-port` has no such file |
| `org.thoughtcrime.securesms.conversation.mutiselect.forward.SearchConfigurationProvider` | `GiftFlowRecipientSelectionFragment:17` | `bubble-port` carries the forward fragment and activity, not this interface |
| `org.thoughtcrime.securesms.recipients.rememberRecipientField` | `view/ViewBadgeSheet.kt:24` | their Compose recipient field; `recipients-port` carries the recipient model, not this |
| `org.thoughtcrime.securesms.util.visible` | `gifts/flow/GiftRowItem.kt:12` | imported by 29 files tree-wide and declared in none of them; their `util` package never carried it here |
| `org.thoughtcrime.securesms.MainActivity` | `GiftFlowConfirmationFragment:22` | our app's main activity is `com.devicehealth.app.MainActivity` and has no `clearTop(Context)` |
| `org.thoughtcrime.securesms.BuildConfig` | `bubble-port`'s `Badges.kt` | glue file, on `wire/stack` only, and missing `BADGE_STATIC_ROOT`'s value |
| `org.signal.core.ui.R` | 3 files | glue file, on `wire/stack` only, missing the two names above |
| `org.thoughtcrime.securesms.database.model.databaseprotos.{BadgeList, GiftBadge, InAppPaymentData}` | `Badges`, `GiftBadgeModel`, `Gifts`, `BadgeDisplay112`, `GiftFlowRepository`, `ViewReceivedGiftViewModel` | generated from their database protos; arrive with the wire/database build |
| `org.thoughtcrime.securesms.databinding.SubscriptionPreferenceBinding` | `gifts/flow/GiftRowItem.kt` | view binding generated from layout `subscription_flow_badge_preview_preference.xml`, which the res stage carries |

Libraries the 35 files import: `io.reactivex.rxjava3` (11), `com.bumptech.glide` (11),
`kotlinx-coroutines` (3), `kotlinx-parcelize` (1), `kotlinx-serialization` (1), `okhttp3` (1),
`org.signal.libsignal.zkgroup` (2 — `InvalidInputException`, `ReceiptCredentialPresentation`).

Resolved in the tree today: 100 of the 260 distinct imports, mostly `settings-port` (28),
`util-port` (15), `ui-port` (12), `bubble-port` (11), `editor-port` (10), `database-port` (6).

## Compilation

There is no Android SDK and no Gradle toolchain in this sandbox, so nothing was compiled. What was
checked: all 22 files are byte-identical to `c05596c` apart from the eight declared import lines;
every `package` line matches the directory the file sits in; no file references `R` except through
the one import; no file in this branch reads `BuildConfig`; every import is accounted for above as
platform, a library, this layer, the tree, or one of the 12 gaps; and no class name in this branch
collides with a file already in the tree.

## Deployer

1. Add `../badges-port` to `java.srcDirs` and `kotlin.srcDirs` when its dependency set is in place.
   `core-util-port` gains `org/signal/core/models/badges/Badge.kt` and needs no new srcDir line.
2. Add the two names this layer asks of `android/glue/org/signal/core/ui/R.kt` and give
   `BADGE_STATIC_ROOT` a value in `android/glue/org/thoughtcrime/securesms/BuildConfig.kt`.
3. Carry the 84 resources into `res`, writing our own wording for the eleven string and plural
   bodies tabled above.
4. Remove the three call sites that reach into the skipped `badges/self`.
5. Decide the three gaps that are not a port: `MainActivity.clearTop`, `SearchConfigurationProvider`
   and `util.visible`.
