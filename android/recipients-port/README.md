# Their recipients package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.recipients` package: **13 of its 37 files, 2,859 of its 6,911 lines**.
Nothing here is drawn, rewritten or approximated: every file is byte identical to their source
except the two declared lines in the table below.

The package is the recipient model and the stores behind it: `Recipient` (the observable record
every screen reads), `LiveRecipient`, the repository, creator and caches, and the helpers that
build display names, pretty phone numbers and contact exports from them.

## Where it sits

`android/recipients-port/org/thoughtcrime/securesms/recipients/`, their own package path, following
the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| the model: `Recipient`, `LiveRecipient`, `PhoneNumber`, `RecipientGroupExtensions` | 4 | 1465 |
| the stores: `RecipientRepository`, `RecipientCreator`, `LiveRecipientCache`, `RecipientIdCache` | 4 | 807 |
| the rest: `RecipientUtil`, `RecipientExporter`, `RecipientIds`, `RecipientForeverObserver`, `RecipientModifiedListener` | 5 | 587 |
| **total** | **13** | **2859** |

### Every file

| file | lines |
| --- | --- |
| `LiveRecipient.java` | 243 |
| `LiveRecipientCache.java` | 323 |
| `PhoneNumber.kt` | 14 |
| `Recipient.kt` | 1193 |
| `RecipientCreator.kt` | 267 |
| `RecipientExporter.java` | 43 |
| `RecipientForeverObserver.java` | 9 |
| `RecipientGroupExtensions.kt` | 15 |
| `RecipientIdCache.java` | 91 |
| `RecipientIds.kt` | 91 |
| `RecipientModifiedListener.java` | 8 |
| `RecipientRepository.kt` | 126 |
| `RecipientUtil.java` | 436 |

## What is not here

24 files, 4,052 lines, all of it UI:

| directory | files | lines |
| --- | --- | --- |
| `recipients/` | 1 | 54 |
| `recipients/ui/` | 4 | 677 |
| `recipients/ui/about/` | 3 | 909 |
| `recipients/ui/bottomsheet/` | 4 | 1071 |
| `recipients/ui/disappearingmessages/` | 1 | 38 |
| `recipients/ui/findby/` | 5 | 703 |
| `recipients/ui/sharablegrouplink/` | 4 | 402 |
| `recipients/ui/sharablegrouplink/qr/` | 2 | 198 |
| **total** | **24** | **4052** |

`ui/` is their screens and sheets (recipient picker and chips, the recipient bottom sheet and its
view model, find-by phone/username, the about sheet, the group-link share sheet and its QR dialog,
the disappearing-messages activity). None of it is the model the brief names, and none of it is
referenced from the files here. `Composables.kt` is a Compose helper (`rememberRecipientField`)
that subscribes a composable to a recipient field; it is UI, not model, so it stays out. Both are
available from their tree whenever a screen port needs them.

## Declared edits

| file | line | theirs | here |
| --- | --- | --- | --- |
| `recipients/Recipient.kt` | 27 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `recipients/Recipient.kt` | 558 | `R.string.Recipient_signal_call` | `R.string.Recipient_call` |

The first is the app name: this app has one `R`, at `com.devicehealth.app`. The second is the brand
rule: `Recipient_signal_call` carried their brand in the key, so the key is renamed here. What their
string body says is in the resources table below; the body is theirs and stays theirs.

| their key | here | what their string says |
| --- | --- | --- |
| `Recipient_signal_call` | `Recipient_call` | "Signal call" |

## What it resolves against today

204 imports. 67 are platform (android, androidx, java, kotlin), 6 are
third party libraries, 72 resolve to their code already in this tree
(database-port 22, editor-port 19, store-port-next 7, groups-port 5, signal-service-port 5, util-port 4, dependencies-port 4, ui-port 3, core-util-port 1, avatar-port 1, storage-port 1), and 59 point at their code that is not here yet,
25 packages:

| package | classes | examples |
| --- | --- | --- |
| `org.thoughtcrime.securesms.database.RecipientTable` | 10 | MissingRecipientException, MissingRecipientException, NotificationSetting |
| `org.signal.core.models` | 4 | ServiceId, ServiceId, ServiceId |
| `org.signal.core.util` | 4 | isNotNullOrBlank, nullIfBlank, requireDrawable |
| `org.thoughtcrime.securesms.contacts.avatars` | 4 | ContactPhoto, GroupRecordContactPhoto, ProfileContactPhoto |
| `org.thoughtcrime.securesms.conversation.colors` | 4 | AvatarColor, ChatColors, ChatColorsPalette |
| `org.thoughtcrime.securesms.jobs` | 4 | GroupV2UpdateSelfProfileKeyJob, MultiDeviceBlockedUpdateJob, RefreshOwnProfileJob |
| `org.signal.core.models.ServiceId` | 3 | ACI, ACI, PNI |
| `org.signal.core.util.groups` | 3 | GroupChangeBusyException, GroupChangeException, GroupChangeFailedException |
| `org.thoughtcrime.securesms.mms` | 3 | PartAuthority, MmsException, OutgoingMessage |
| `org.thoughtcrime.securesms.wallpaper` | 3 | ChatWallpaper, ChatWallpaper, UriChatWallpaper |
| `org.thoughtcrime.securesms.contacts.sync` | 2 | ContactDiscovery, ContactDiscovery |
| `org.thoughtcrime.securesms.phonenumbers` | 2 | NumberUtil, NumberUtil |
| `com.devicehealth.app` | 1 | R |
| `org.signal.core.models.badges` | 1 | Badge |
| `org.signal.core.ui` | 1 | R |
| `org.signal.core.util.UsernameUtil` | 1 | isValidUsernameForSearch |
| `org.signal.core.util.concurrent` | 1 | FilteredExecutor |
| `org.signal.libsignal.zkgroup.profiles` | 1 | ExpiringProfileKeyCredential |
| `org.thoughtcrime.securesms.conversation.colors.ChatColors.Id` | 1 | Auto |
| `org.thoughtcrime.securesms.database.model.databaseprotos` | 1 | RecipientExtras |
| `org.thoughtcrime.securesms.notifications` | 1 | NotificationChannels |
| `org.thoughtcrime.securesms.profiles` | 1 | ProfileName |
| `org.thoughtcrime.securesms.recipients.Recipient.Companion` | 1 | external |
| `org.thoughtcrime.securesms.service.webrtc.links` | 1 | CallLinkRoomId |
| `org.thoughtcrime.securesms.sms` | 1 | MessageSender |

Two of those are worth naming: `org.signal.core.models.ServiceId` and
`org.thoughtcrime.securesms.database.RecipientTable`. The first is theirs in `core/models`, which
this tree does not carry yet; the second is in `database-port`, but the classes here are
`RecipientTable.NotificationSetting`, `RegisteredState`, `SealedSenderAccessMode` and
`MissingRecipientException`, which that port does not hold.

## Resources it needs

Ten references: nine strings and one drawable (`R.drawable.ic_official_28`, their verified-badge
mark). They are their resources and are not in this app's `res` yet, so the res stage carries them;
`Recipient_call` must exist under that name, not theirs.

## Deployer steps

1. Add `../recipients-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`
   when its dependency set is in place (`MERGE-NOTES.md` puts the model files after app util and
   the database).
2. Carry the ten resources above into `res`, with `Recipient_call` under the renamed key.
3. Nothing to delete: no file in this tree duplicates any file here.

## It does not compile in this tree yet

It is the recipient model without the tables, the profile, contact-discovery, job and wallpaper
packages it reads from, so it cannot compile alone. That is why it sits outside the source sets,
which is the rule this repo already follows for every ported package.
