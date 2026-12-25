# Their database package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.database` package: **311 of its 338 files, 62,137 of its 65,151 lines**. Nothing here is drawn, rewritten or approximated.

The package is 338 files and 65,151 lines. What landed here is SignalDatabase, the tables and what those require, plus the models and the migration chain they pull in. The 27 files that nothing in that closure reaches are listed below with the reason each one stays out.

## Where it sits

`android/database-port/org/thoughtcrime/securesms/database/`, their own package path, following the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this directory is touched.

That matters for the thing that is blocking the build today. `store-port/org/thoughtcrime/securesms/database/` already holds four of these files byte for byte (AttachmentTable, MessageTable, ReactionTable, ThreadTable), but `store-port` is only in `java.srcDirs`, and under AGP 9 the Kotlin source dir is no longer folded into the java one, so those four `.kt` files are not compiled. That is why the merged attachments package cannot see `AttachmentTable`. Wiring `../database-port` into both source sets, and dropping the four copies in `store-port`, is what closes it.

## The files

| area | files | lines |
| --- | --- | --- |
| the package root (SignalDatabase, the tables, their helpers) | 71 | 43,459 |
| `documents/` | 5 | 238 |
| `helpers/` | 1 | 454 |
| `helpers/migration/` | 189 | 11,105 |
| `model/` | 45 | 6,881 |
| **total** | **311** | **62,137** |

### Every file that is here

| file | lines |
| --- | --- |
| `AttachmentMetadataTable.kt` | 144 |
| `AttachmentTable.kt` | 4715 |
| `BackupMediaSnapshotTable.kt` | 435 |
| `BodyAdjustment.kt` | 6 |
| `CallLinkTable.kt` | 589 |
| `CallTable.kt` | 1678 |
| `CdsTable.kt` | 119 |
| `ChatColorsTable.kt` | 136 |
| `ChatFolderQuery.kt` | 38 |
| `ChatFolderTables.kt` | 712 |
| `CollapsedState.kt` | 51 |
| `CollapsibleEvents.kt` | 66 |
| `DatabaseMonitor.kt` | 31 |
| `DatabaseObserver.java` | 495 |
| `DatabaseTable.java` | 95 |
| `DistributionListTables.kt` | 815 |
| `DonationReceiptTable.kt` | 104 |
| `DraftTable.kt` | 228 |
| `EarlyDeliveryReceiptCache.java` | 60 |
| `EmojiSearchTable.kt` | 166 |
| `GroupReceiptTable.kt` | 221 |
| `GroupTable.kt` | 2018 |
| `IdentityTable.kt` | 288 |
| `InAppPaymentSubscriberTable.kt` | 223 |
| `InAppPaymentTable.kt` | 534 |
| `IssueReporter.kt` | 272 |
| `KyberPreKeyTable.kt` | 239 |
| `LastResortKeyTupleTable.kt` | 80 |
| `LogDatabase.kt` | 698 |
| `MediaTable.kt` | 732 |
| `MentionTable.kt` | 199 |
| `MentionUtil.java` | 166 |
| `MessageSendLogTables.kt` | 449 |
| `MessageTable.kt` | 7676 |
| `MessageType.kt` | 52 |
| `MessageTypes.java` | 379 |
| `NameCollisionTables.kt` | 585 |
| `NoSuchMessageException.java` | 6 |
| `NotificationProfileTables.kt` | 651 |
| `OneTimePreKeyTable.kt` | 138 |
| `PartFileProtector.java` | 47 |
| `PaymentMetaDataUtil.java` | 94 |
| `PaymentTable.java` | 890 |
| `PendingPniSignatureMessageTable.kt` | 148 |
| `PendingRetryReceiptTable.java` | 123 |
| `PnpOperations.kt` | 214 |
| `PollTables.kt` | 816 |
| `QueryMonitor.kt` | 10 |
| `ReactionTable.kt` | 206 |
| `RecipientIdDatabaseReference.java` | 18 |
| `RecipientIdentifiers.kt` | 86 |
| `RecipientTable.kt` | 5805 |
| `RecipientTableCursorUtil.kt` | 242 |
| `RemappedRecordTables.kt` | 179 |
| `RemappedRecords.java` | 146 |
| `RemoteMegaphoneTable.kt` | 265 |
| `SQLiteDatabase.java` | 602 |
| `SearchTable.kt` | 421 |
| `SenderKeySharedTable.kt` | 150 |
| `SenderKeyTable.kt` | 149 |
| `SentStorySyncManifest.kt` | 104 |
| `SessionTable.kt` | 245 |
| `SignalDatabase.kt` | 578 |
| `SignedPreKeyTable.kt` | 127 |
| `SqlCipherDeletingErrorHandler.java` | 62 |
| `StickerTables.kt` | 1815 |
| `StorySendTable.kt` | 386 |
| `ThreadBodyUtil.java` | 258 |
| `ThreadIdDatabaseReference.java` | 10 |
| `ThreadTable.kt` | 2833 |
| `UnknownStorageIdTable.java` | 141 |
| `documents/Document.java` | 8 |
| `documents/IdentityKeyMismatch.java` | 105 |
| `documents/IdentityKeyMismatchSet.java` | 33 |
| `documents/NetworkFailure.java` | 59 |
| `documents/NetworkFailureSet.java` | 33 |
| `helpers/SignalDatabaseMigrations.kt` | 454 |
| `model/AvatarPickerDatabase.kt` | 185 |
| `model/BodyRangeListSerializer.kt` | 14 |
| `model/DisplayRecord.java` | 271 |
| `model/DistributionListId.java` | 103 |
| `model/DistributionListPrivacyData.kt` | 9 |
| `model/DistributionListPrivacyMode.kt` | 35 |
| `model/DistributionListRecord.kt` | 26 |
| `model/EmojiSearchData.java` | 46 |
| `model/GroupCallUpdateDetailsUtil.java` | 93 |
| `model/GroupCallUpdateMessageFactory.java` | 141 |
| `model/GroupRecord.kt` | 249 |
| `model/GroupSendEndorsementRecords.kt` | 23 |
| `model/GroupsV2UpdateMessageConverter.kt` | 728 |
| `model/GroupsV2UpdateMessageProducer.java` | 1718 |
| `model/IdentityRecord.kt` | 16 |
| `model/IdentityStoreRecord.kt` | 25 |
| `model/InAppPaymentReceiptRecord.kt` | 62 |
| `model/InAppPaymentSubscriberRecord.kt` | 42 |
| `model/IncomingSticker.kt` | 13 |
| `model/IssueEntry.kt` | 11 |
| `model/IssuePriority.kt` | 17 |
| `model/KeyTransparencyStore.kt` | 34 |
| `model/LogEntry.kt` | 7 |
| `model/Mention.java` | 89 |
| `model/MessageExportStatus.kt` | 32 |
| `model/MessageId.kt` | 46 |
| `model/MessageLogEntry.kt` | 22 |
| `model/MessageRecord.java` | 998 |
| `model/MmsMessageRecord.java` | 457 |
| `model/ParentStoryId.kt` | 47 |
| `model/PendingRetryReceiptModel.kt` | 13 |
| `model/ProfileAvatarFileDetails.kt` | 23 |
| `model/Quote.kt` | 36 |
| `model/ReactionRecord.kt` | 13 |
| `model/RecipientRecord.kt` | 145 |
| `model/RemoteMegaphoneRecord.kt` | 62 |
| `model/StatusUtil.java` | 30 |
| `model/Sticker.java` | 40 |
| `model/StickerPackRecord.kt` | 86 |
| `model/StoryResult.kt` | 10 |
| `model/StoryType.kt` | 70 |
| `model/StoryViewState.kt` | 64 |
| `model/ThreadRecord.kt` | 42 |
| `model/ThreadWithRecipient.java` | 446 |
| `model/UpdateDescription.java` | 242 |

### The migration chain: 189 files, 11,105 lines

Their whole `helpers/migration/` directory, V149 through V342, byte for byte. It is here because `SignalDatabase` extends their `SQLiteOpenHelper` with `SignalDatabaseMigrations.DATABASE_VERSION` and hands it `SignalDatabaseMigrations` for the upgrade path, and that object names every migration. Leaving any of them out would mean editing their code, which the rules do not allow.

## What was left out, and why

27 files, 3,014 lines. None of them is referenced by any file that is here, and none is referenced anywhere in the tree today except where noted.

| file | lines | why it stays out |
| --- | --- | --- |
| `BodyRangeUtil.kt` | 37 | string and range helper their message body code calls; no ported table calls it |
| `CursorRecyclerViewAdapter.java` | 301 | RecyclerView adapter base for cursors, a UI class; no table uses it |
| `DatabaseObserverExt.kt` | 40 | coroutine extension sugar over DatabaseObserver; nothing ported calls it |
| `JobDatabase.kt` | 535 | their job manager's own database. dependencies-port references it, so it comes with the job layer, not with the tables |
| `LocalMetricsDatabase.kt` | 267 | their local metrics store, a separate database; no ported table reads it |
| `MegaphoneDatabase.kt` | 238 | their megaphone store, a separate database; RemoteMegaphoneTable, the table this package needs, is here |
| `NotInDirectoryException.java` | 4 | thrown only by their contacts directory code |
| `ObservableContent.java` | 12 | small interface their settings and observer UI implements |
| `PendingRetryReceiptCache.kt` | 90 | in-memory cache their job and notification path holds. dependencies-port references it, so it comes with the job layer |
| `RxDatabaseObserver.kt` | 93 | Rx wrapper over DatabaseObserver; nothing ported calls it |
| `TransformPropertiesUtil.kt` | 47 | media transform helper their editor calls, not a table |
| `XmlBackup.java` | 245 | their XML export and restore of SMS and MMS; no ported table references it |
| `identity/IdentityRecordList.java` | 161 | a list wrapper over IdentityTable rows for their UI |
| `loaders/GroupedThreadMediaLoader.java` | 319 | media loader for their gallery UI |
| `loaders/MediaLoader.java` | 20 | media loader base for their gallery UI |
| `loaders/RecentPhotosLoader.java` | 53 | recent photos loader for their picker UI |
| `loaders/RecipientMediaLoader.java` | 43 | recipient media loader for their gallery UI |
| `loaders/ThreadMediaLoader.java` | 50 | thread media loader for their gallery UI |
| `model/DatabaseProtosUtil.kt` | 78 | proto helpers their export and backup path calls |
| `model/DistributionListPartialRecord.kt` | 12 | partial record their distribution list screen builds |
| `model/InMemoryMessageRecord.java` | 149 | an in-memory MessageRecord their UI builds; no table produces one |
| `model/LiveUpdateMessage.java` | 88 | live update model for their conversation UI |
| `model/LocalMetricsEvent.kt` | 29 | type for LocalMetricsDatabase |
| `model/LocalMetricsSplit.kt` | 25 | type for LocalMetricsDatabase |
| `model/MegaphoneRecord.kt` | 12 | type for MegaphoneDatabase |
| `model/MessageRecordExtensions.kt` | 50 | Kotlin extensions their conversation UI calls |
| `model/ServiceMessageId.kt` | 16 | id wrapper their message detail UI uses |

Two of them are worth a second look at merge time: `JobDatabase.kt` and `PendingRetryReceiptCache.kt` are named by `dependencies-port`. They are the job layer's storage, not the tables', so they belong with the job layer, but if that port lands first, add these two here.

## Declared edits

Twelve lines in eight files. Every other file in this directory is byte identical to their source, copyright headers included, as every earlier port here keeps them.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `DraftTable.kt` | 17 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `IssueReporter.kt` | 18 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `IssueReporter.kt` | 19 | `import org.thoughtcrime.securesms.R` | `import com.devicehealth.app.R` |
| `RemoteMegaphoneTable.kt` | 20 | `import org.thoughtcrime.securesms.BuildConfig` | `import com.devicehealth.app.BuildConfig` |
| `ThreadBodyUtil.java` | 12 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `model/GroupCallUpdateMessageFactory.java` | 10 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `model/GroupsV2UpdateMessageProducer.java` | 68 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `model/MessageRecord.java` | 46 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `model/MessageRecord.java` | 245 | `R.string.MessageRecord_s_joined_signal` | `R.string.MessageRecord_s_joined` |
| `model/MessageRecord.java` | 268 | `R.string.MessageRecord_like_this_new_feature_help_support_signal_with_a_one_time_donation` | `R.string.MessageRecord_like_this_new_feature_help_support_with_a_one_time_donation` |
| `model/MessageRecord.java` | 303 | `R.string.MessageRecord__you_can_no_longer_send_sms_messages_in_signal` | `R.string.MessageRecord__you_can_no_longer_send_sms_messages` |
| `model/MmsMessageRecord.java` | 19 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |

The first eight lines are the app name: this app has one `R` and one `BuildConfig`, at `com.devicehealth.app`, so their `org.thoughtcrime.securesms.R` and `org.thoughtcrime.securesms.BuildConfig` imports point there. The last four lines are the brand rule: three resource keys carried their brand in the name, so they are renamed here, and the res stage has to declare them under the new names.

| their key | here | what their string says |
| --- | --- | --- |
| `MessageRecord_s_joined_signal` | `MessageRecord_s_joined` | "%s is on Signal!" |
| `MessageRecord_like_this_new_feature_help_support_signal_with_a_one_time_donation` | `MessageRecord_like_this_new_feature_help_support_with_a_one_time_donation` | "Like this new feature? Help support Signal with a one-time donation." |
| `MessageRecord__you_can_no_longer_send_sms_messages_in_signal` | `MessageRecord__you_can_no_longer_send_sms_messages` | "You can no longer send SMS messages in Signal. Invite %1$s to Signal to keep the conversation here." |

Those three strings are user facing and still say Signal in their bodies. The bodies live in `res`, outside this package, so the res stage owns them and must not carry the brand across. The keys are renamed here so nothing brand bearing is left in this package.

### Brand left alone on purpose

These are internal names, not user facing strings and not resource names, so they stay as theirs, the same call `dependencies-port` made for their thread names:

- `SignalDatabase.DATABASE_NAME = "signal.db"`, the SQLite file name on disk.
- `RecipientTable.SEARCH_PROFILE_NAME = "search_signal_profile"`, a query alias.
- their schema column names (`signal_profile_name`, `signal_profile_avatar`), which the tables and migrations are built on.
- `V340_ProfileAvatarFullUrl.kt` builds their CDN URL, `https://cdn.signal.org/`, inside a migration.
- `ThreadTable` reads `SignalStore.releaseChannel`, which is the app's own host object, not their brand surface.

## What it resolves against today

2,416 imports in all. 761 are platform (android, androidx, java, kotlin). 62 are third party libraries. 347 resolve to their code that is already somewhere in this tree: editor-port 149, store-port 69, store-port-next 69, dependencies-port 25, attachments-port 16, ui-port 9, viewer-port 7, avatar-port 2, audio-port 1.

## What is still missing

1,246 imports point at their code that is not in this tree yet: 395 classes across 118 packages.

| area | classes | packages | examples |
| --- | --- | --- | --- |
| `org.thoughtcrime.securesms` | 145 | 58 | ApplicationDependencyProvider, ArchivedMediaObject, AttachmentDownloadJob, AttachmentUploadJob, AvatarColor |
| `org.signal.core` | 93 | 15 | ACI, AttachmentSecret, Badge, BitmapDecodingException, Bitmask |
| `org.whispersystems.signalservice` | 49 | 13 | AccountRecord, ActiveSubscription, AttachmentCipherStreamUtil, CallEvent, ChatFolderRecord |
| `org.signal.archive` | 40 | 1 | BackupDebugInfo, GenericGroupUpdate, GroupAdminStatusUpdate, GroupAnnouncementOnlyChangeUpdate, GroupAttributesAccessLevelChangeUpdate |
| `org.signal.libsignal` | 24 | 10 | ECKeyPair, ECPrivateKey, ECPublicKey, ExpiringProfileKeyCredential, GroupMasterKey |
| `org.signal.storageservice` | 12 | 3 | AccessControl, AccessRequired, DecryptedApproveMember, DecryptedGroup, DecryptedGroupChange |
| `org.signal.storage` | 8 | 2 | DatabaseSecret, DatabaseSecretProvider, KeyValueDatabase, PlainTextKeyValueStore, SignalDatabaseOpenHelper |
| `org.signal.emoji` | 5 | 2 | EmojiParser, EmojiProvider, EmojiSource, EmojiStrings, JumboEmoji |
| `org.signal.ringrtc` | 4 | 3 | CallId, CallLinkRootKey, Restrictions, RingUpdate |
| `org.signal.network` | 2 | 2 | AttachmentUploadResult, Preconditions |
| `org.signal.remoteconfig` | 1 | 1 | RemoteConfig |
| `org.signal.donations` | 1 | 1 | InAppPaymentType |
| `org.signal.contacts` | 1 | 1 | SystemContactsRepository |

The first row is the largest and the most expected: 145 classes across 58 of their app packages (jobs, mms, notifications, groups, payments, recipients, storage, util, keyvalue). This package is the floor those stand on, so most of them are on other branches already, and the rest are the model and job stages. The libsignal and libsignal-service rows are the two libraries the app does not carry as modules yet, which `MERGE-NOTES.md` puts before this package in the wiring order.

`BuildConfig.CANONICAL_VERSION_CODE` is read by `RemoteMegaphoneTable.kt:119` and does not exist in this app's generated `BuildConfig`. Adding it is a change in `app/build.gradle`, outside this package, so it is reported, not made.

## Third party libraries it imports

This app already carries glide, jackson, okio and rxjava3. These are the ones it does not carry, plus what it reads from the Android SDK.

| package | classes |
| --- | --- |
| `com.fasterxml.jackson.annotation` | JsonIgnore, JsonProperty |
| `com.fasterxml.jackson.core` | JsonGenerator, JsonParser |
| `com.fasterxml.jackson.databind` | DeserializationContext, JsonDeserializer, JsonSerializer, SerializerProvider |
| `com.fasterxml.jackson.databind.annotation` | JsonDeserialize, JsonSerialize |
| `com.google.protobuf` | InvalidProtocolBufferException |
| `com.mobilecoin.lib` | KeyImage, Receipt, RistrettoPublic, Transaction |
| `com.mobilecoin.lib.exceptions` | SerializationException |
| `io.reactivex.rxjava3.core` | Observable |
| `io.reactivex.rxjava3.schedulers` | Schedulers |
| `net.zetetic.database` | DatabaseErrorHandler |
| `net.zetetic.database.sqlcipher` | SQLiteDatabase, SQLiteOpenHelper, SQLiteStatement, SQLiteTransactionListener |
| `okio` | ByteString, IOException |
| `okio.ByteString.Companion` | toByteString |
| `org.intellij.lang.annotations` | Language |
| `org.jetbrains.annotations` | NotNull |
| `org.jsoup.helper` | StringUtil |

## Resources it needs

The package makes 228 resource references: 214 strings, 10 plurals, 3 colours and 1 drawable. 226 of the 228 are not in this app's `res` yet. They are all listed in `RESOURCES.md` next to this file so the res stage can carry them, with the three renamed keys noted above.

## Duplicates to settle at merge

- `store-port/org/thoughtcrime/securesms/database/`: `AttachmentTable.kt`, `MessageTable.kt`, `ReactionTable.kt`, `ThreadTable.kt` are byte identical to the copies here. One set goes, and it should be the `store-port` set, because those four `.kt` files are not compiled there.
- `store-port-next/org/thoughtcrime/securesms/database/model/Mention.java` is byte identical to `model/Mention.java` here. Same call.

## Deployer steps

1. Add `../database-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in the same step as the database package's dependency set (core/util, then network, then libsignal-service, then app util and this package, per `MERGE-NOTES.md`).
2. Delete the four duplicate files in `store-port/org/thoughtcrime/securesms/database/` and `store-port-next/.../model/Mention.java`.
3. Add `CANONICAL_VERSION_CODE` to the app's `BuildConfig` fields.
4. Carry the 226 resources in `RESOURCES.md` into `res`, using the three renamed keys.

## It does not compile in this tree yet

It is the database layer without the layers it stands on, so it cannot: the tables call their job runner, their notification stack, their recipients model, their group and payment models and their two libraries. That is why it sits outside the source sets, which is the rule this repo already follows for every ported package.
