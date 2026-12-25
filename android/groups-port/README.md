# Their groups package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.groups` package: **37 of its 118 files, 6,329 of its 15,483 lines**.
Nothing here is drawn, rewritten or approximated: every file is byte identical to their source
except the five declared lines in the table below.

What landed is the group model and the machinery behind it: the group id and the live group, the
access-control and mutation types, both group managers, the V2 authorization and capability checks,
the state processor and its patch chain, the invite-link model and the proto helpers. What did not
land is their group UI, which is 71 of the package's files.

## Where it sits

`android/groups-port/org/thoughtcrime/securesms/groups/`, their own package path, following the
rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

## What is here

| area | files | lines |
| --- | --- | --- |
| the group model: `GroupId`, `LiveGroup`, `GroupAccessControl`, `GroupMutation`, `GroupMigrationMembershipChange`, `BadGroupIdException` | 6 | 754 |
| their group managers and authorization: `GroupManager`, `GroupManagerV2`, `GroupsV2Authorization`, `GroupsV2AuthorizationMemoryValueCache`, `GroupsV2CapabilityChecker`, `GroupsV2ProcessingLock`, `GroupsInCommonRepository` | 7 | 2547 |
| their group proto helpers: `GroupProtoUtil`, `GV2AccessLevelUtil`, `DecryptedGroupV2ContextStorage` | 3 | 171 |
| `v2/`: invite links, link passwords, the management repository and its results, `GroupCandidateHelper`, `GroupChangeDeleteData`, `GroupDescriptionUtil`, `ProfileKeySet` | 9 | 742 |
| `v2/processing/`: the state chain and its patcher, `GroupsV2StateProcessor`, the state diff, the change log, the result types | 8 | 1694 |
| the four model types their `ui/` and `memberlabel/` hold and the model needs: `GroupMemberEntry`, `GroupMemberOrder`, `GroupChangeFailureReason`, `MemberLabel` | 4 | 421 |
| **total** | **37** | **6329** |

### Every file

| file | lines |
| --- | --- |
| `BadGroupIdException.java` | 18 |
| `DecryptedGroupV2ContextStorage.kt` | 31 |
| `GV2AccessLevelUtil.java` | 23 |
| `GroupAccessControl.java` | 34 |
| `GroupId.kt` | 343 |
| `GroupManager.java` | 493 |
| `GroupManagerV2.java` | 1508 |
| `GroupMigrationMembershipChange.java` | 58 |
| `GroupMutation.java` | 31 |
| `GroupProtoUtil.java` | 117 |
| `GroupsInCommonRepository.kt` | 116 |
| `GroupsV2Authorization.java` | 166 |
| `GroupsV2AuthorizationMemoryValueCache.java` | 44 |
| `GroupsV2CapabilityChecker.java` | 34 |
| `GroupsV2ProcessingLock.kt` | 186 |
| `LiveGroup.java` | 270 |
| `memberlabel/MemberLabel.kt` | 78 |
| `ui/GroupChangeFailureReason.kt` | 32 |
| `ui/GroupMemberEntry.java` | 254 |
| `ui/GroupMemberOrder.kt` | 57 |
| `v2/GroupCandidateHelper.java` | 104 |
| `v2/GroupChangeDeleteData.kt` | 78 |
| `v2/GroupDescriptionUtil.java` | 77 |
| `v2/GroupInviteLinkUrl.java` | 153 |
| `v2/GroupLinkPassword.java` | 44 |
| `v2/GroupLinkUrlAndStatus.java` | 33 |
| `v2/GroupManagementRepository.kt` | 116 |
| `v2/GroupManagementResults.kt` | 18 |
| `v2/ProfileKeySet.java` | 119 |
| `v2/processing/AdvanceGroupStateResult.kt` | 17 |
| `v2/processing/AppliedGroupChangeLog.kt` | 19 |
| `v2/processing/GroupStateDiff.kt` | 45 |
| `v2/processing/GroupStatePatcher.java` | 154 |
| `v2/processing/GroupUpdateResult.kt` | 29 |
| `v2/processing/GroupsV2StateProcessor.kt` | 1236 |
| `v2/processing/StateChain.java` | 172 |
| `v2/processing/TriggeringMessage.kt` | 22 |

## What is not here

81 files, 9,154 lines, all of it UI except where noted:

| directory | files | lines |
| --- | --- | --- |
| `groups/memberlabel/` | 10 | 1709 |
| `groups/ui/` | 18 | 1842 |
| `groups/ui/addmembers/` | 2 | 493 |
| `groups/ui/addtogroup/` | 2 | 462 |
| `groups/ui/chooseadmin/` | 3 | 237 |
| `groups/ui/creategroup/` | 2 | 429 |
| `groups/ui/creategroup/details/` | 10 | 1131 |
| `groups/ui/incommon/` | 6 | 347 |
| `groups/ui/invitesandrequests/` | 1 | 114 |
| `groups/ui/invitesandrequests/invite/` | 4 | 348 |
| `groups/ui/invitesandrequests/invited/` | 4 | 518 |
| `groups/ui/invitesandrequests/joining/` | 8 | 583 |
| `groups/ui/invitesandrequests/requesting/` | 4 | 336 |
| `groups/ui/managegroup/dialogs/` | 4 | 298 |
| `groups/ui/migration/` | 3 | 307 |
| **total** | **81** | **9154** |

`ui/` is their group screens: create, add members, add to group, choose admin, groups in common,
invites and requests (invite, invited, joining, requesting), manage-group dialogs, the V1 migration
sheets, the member list and its adapters, and the popup and dialog plumbing. `memberlabel/` is
their member-label feature: the pill, the education and override sheets, the activity, the
fragment and the repository.

Four of those files are model types the model itself needs, so they are here rather than in the
exclusion: `GroupMemberEntry` (the member entry `LiveGroup` returns), `GroupMemberOrder` (the
member sort), `GroupChangeFailureReason` (the failure enum their management results carry) and
`memberlabel/MemberLabel` (the label value `GroupMemberEntry` holds). They live under `ui/` and
`memberlabel/` only because their package path does; nothing in them is a screen.

## Declared edits

| file | line | theirs | here |
| --- | --- | --- | --- |
| `groups/GV2AccessLevelUtil.java` | 8 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `groups/GroupAccessControl.java` | 6 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `groups/GroupsInCommonRepository.kt` | 20 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `groups/LiveGroup.java` | 20 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `groups/v2/GroupDescriptionUtil.java` | 19 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |

All five are the app name: this app has one `R`, at `com.devicehealth.app`. No resource key in this
package carries their brand, so nothing is renamed here.

## What it resolves against today

506 imports. 160 are platform, 8 are third party libraries,
169 resolve to their code already in this tree (signal-service-port 49, groups-port 26, editor-port 25, database-port 20, recipients-port 17, store-port-next 11, util-port 6, dependencies-port 5, core-network-port 3, core-util-port 3, storage-port 2, viewer-port 1, staged 1), and
169 point at their code that is not here yet, 30 packages:

| package | classes | examples |
| --- | --- | --- |
| `org.signal.storageservice.storage.protos.groups.local` | 33 | DecryptedGroup, DecryptedGroupJoinInfo, DecryptedGroup |
| `org.signal.core.util.groups` | 21 | GroupChangeBusyException, GroupChangeFailedException, GroupInsufficientRightsException |
| `org.signal.libsignal.zkgroup.groups` | 16 | GroupIdentifier, GroupMasterKey, GroupSecretParams |
| `org.thoughtcrime.securesms.jobs` | 13 | ConversationShortcutUpdateJob, DeleteGroupDataAfterSendJob, DeleteThreadMessagesJob |
| `org.signal.libsignal.zkgroup` | 10 | InvalidInputException, VerificationFailedException, InvalidInputException |
| `org.signal.storageservice.storage.protos.groups` | 10 | AccessControl, ExternalGroupCredential, AccessControl |
| `org.signal.core.models` | 9 | ServiceId, ServiceId, ServiceId |
| `org.thoughtcrime.securesms.database.model.databaseprotos` | 7 | DecryptedGroupV2Context, MessageExtras, GV2UpdateDescription |
| `com.devicehealth.app` | 5 | R, R, R |
| `org.signal.core.models.ServiceId` | 5 | ACI, PNI, ACI |
| `org.thoughtcrime.securesms.mms` | 5 | MmsException, OutgoingMessage, IncomingMessage |
| `org.signal.core.util` | 4 | Hex, StreamUtil, LinkifierSpannableExtensionsKt |
| `org.signal.libsignal.zkgroup.calllinks` | 4 | CallLinkAuthCredential, CallLinkAuthCredentialPresentation, CallLinkAuthCredentialResponse |
| `org.signal.libsignal.zkgroup.profiles` | 4 | ExpiringProfileKeyCredential, ProfileKey, ExpiringProfileKeyCredential |
| `org.whispersystems.signalservice.internal.push` | 4 | GroupContextV2, GroupContextV2, GroupContextV2 |
| `org.signal.libsignal.zkgroup.auth` | 2 | AuthCredentialWithPniResponse, AuthCredentialWithPniResponse |
| `org.thoughtcrime.securesms.conversation.colors` | 2 | NameColor, NameColor |
| `org.thoughtcrime.securesms.crypto` | 2 | ProfileKeyUtil, ReentrantSessionLock |
| `org.whispersystems.signalservice.api.groupsv2` | 2 | getChangedFields, isSilent |
| `org.signal.archive.proto` | 1 | GroupChangeChatUpdate |
| `org.signal.core.util.logging` | 1 | logV |
| `org.signal.libsignal.protocol.kdf` | 1 | HKDF |
| `org.signal.libsignal.zkgroup.groupsend` | 1 | GroupSendEndorsementsResponse |
| `org.signal.remoteconfig` | 1 | RemoteConfig |
| `org.thoughtcrime.securesms.components.emoji` | 1 | EmojiTextView |
| `org.thoughtcrime.securesms.contacts.sync` | 1 | ContactDiscovery |
| `org.thoughtcrime.securesms.groups.v2.processing.GroupsV2StateProcessor.Companion` | 1 | LATEST |
| `org.thoughtcrime.securesms.messages` | 1 | IncomingMessageObserver |
| `org.thoughtcrime.securesms.profiles` | 1 | AvatarHelper |
| `org.thoughtcrime.securesms.sms` | 1 | MessageSender |

The large ones are the group protos and the zkgroup types. `org.signal.storageservice.storage.protos.groups`
and `.groups.local` (43 classes together) are generated from libsignal-service's storage protos, and
`org.signal.libsignal.zkgroup.*` (30 classes) comes from libsignal-client, which the tree carries as
a dependency but not as source. Neither is a package of theirs this repo ports; both arrive with the
build, not with a directory.

## Resources it needs

Fifteen references: eleven strings and four plurals (group access levels, the "member of N groups"
line on the message-request profile, and the member-list "more" label). None is in this app's `res`
yet; the res stage carries them.

## Deployer steps

1. Add `../groups-port` to `java.srcDirs` and `kotlin.srcDirs` when its dependency set is in place.
2. Carry the fifteen resources above into `res`.
3. Nothing to delete: no file in this tree duplicates any file here.

## It does not compile in this tree yet

It needs the recipient model (this branch carries it), the database, the job layer, the profile and
avatar packages, the crypto session lock, the message sender and the two libraries above, so it
cannot compile alone. That is why it sits outside the source sets, which is the rule this repo
already follows for every ported package.
