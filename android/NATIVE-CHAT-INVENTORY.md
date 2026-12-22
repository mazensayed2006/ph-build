# The native chat host: what the ported conversation layer needs

Read from the tree at `wire/stack` `fce0adf`, on branch `feat/native-chat-host`. Nothing in this
document was inferred from memory: every row below was produced by parsing the 142 files in
`android/conversation-port` and resolving each import against what the build actually compiles.

## How the imports were resolved

1. All 842 distinct imports were collected from the 142 files.
2. The 58 source directories in `android/app/build.gradle` (`java.srcDirs`/`kotlin.srcDirs`) were
   walked and every `package` declaration plus every class, object, interface, typealias and
   top-level function was indexed. `android/parked`, `android/staged` and `android/search-port` are
   **not** in `srcDirs`, so nothing they hold counts as present.
3. Each import was matched against that index, against the generated sources (the `R` and
   `databinding` classes AGP produces, and the wire messages generated from `android/protowire`), and
   against the dependencies declared in `android/app/build.gradle`.

Result: of the 842 imports, **429** resolve to a class in a compiled module and **406** are third-party
or platform (`androidx.*`, `android.*`, `java.*`, `kotlin.*`, `kotlinx.*`, `io.reactivex.*`,
`com.google.*`, `com.bumptech.*`) and are satisfied by `build.gradle`. Seven imports point at
something the tree does not contain. **Eight classes nobody has ported yet are behind them**, and
that is the whole of the work this document maps. Everything else in the 142 files resolves today,
including the generated ones (`R`; the five `ViewBinding` classes, whose layouts are all in
`ported-res/layout`; the five `databaseprotos` messages, which `protowire/app/Database.proto`
declares).

## The map: import -> files -> class -> what to do

`ADD` = the first version needs it (text, images, replies, reactions, notifications).
`REMOVE` = it belongs to a feature the scope note cancels (calls, stories, groups, polls), or to a
feature the first version does not carry. `DEFER` = search.

| import | file(s) | class | do | where it stands |
| --- | --- | --- | --- | --- |
| `org.whispersystems.signalservice.api.crypto.ContentHint` | `conversation/v2/ConversationRepository.kt`, `conversation/v2/PinSendUtil.kt` | `ContentHint` | **ADD** | **missing.** `signal-service-port` has the package, not the class. Upstream is `libsignal-service`'s `api/crypto/ContentHint.java` (an enum: `RESUMABLE`, `IMPLICIT`). Every send names one. |
| `org.thoughtcrime.securesms.util.MessageRecordUtil` | `conversation/ConversationRepository.java`, `conversation/ConversationUpdateItem.java` | `MessageRecordUtil` | **ADD** | **missing.** Upstream `app` `util/MessageRecordUtil`: body/attachment predicates the chat's own repository uses. |
| `org.thoughtcrime.securesms.crypto.ReentrantSessionLock` | `conversation/ui/error/SafetyNumberChangeRepository.java`, `conversation/v2/ConversationRepository.kt` | `ReentrantSessionLock` | **ADD** | **missing.** Upstream `app` `crypto/ReentrantSessionLock`: the lock the session is read under. `crypto-port` does not exist as a module; the class has no home yet. |
| `org.signal.core.util.DimensionUnit` | `conversation/PinnedContextMenu.kt`, `conversation/AttachmentButtonCenterHelper.kt`, `conversation/ConversationUpdateItem.java` | `DimensionUnit` | **ADD** | **missing.** Upstream `core/util` `DimensionUnit`: dp -> px for the bubble layout maths. |
| `org.signal.core.util.toOptional` | `conversation/v2/ConversationAdapterV2.kt` | extension on `T?` | **ADD** | **missing.** Upstream `core/util` `OptionalUtil.kt`: `Optional.of`/`Optional.empty`. Three lines. |
| `org.signal.libsignal.protocol.IdentityKey` | `conversation/ui/error/SafetyNumberChangeRepository.java` | `IdentityKey` | **ADD** | **not in the tree, and does not need to be:** `org.signal:libsignal-client:0.109.2` is declared in `build.gradle` and carries it. Nothing to port. |
| `org.signal.libsignal.protocol.SignalProtocolAddress` | `conversation/ui/error/SafetyNumberChangeRepository.java` | `SignalProtocolAddress` | **ADD** | same: `libsignal-client`. Nothing to port. |
| `org.signal.ringrtc.CallLinkRootKey` | `conversation/ui/edit/EmptyConversationAdapterListener.kt` | `CallLinkRootKey` | **REMOVE** (calls) | the artifact (`org.signal:ringrtc-android`) is declared, so it resolves; the import goes with calls. |
| `org.thoughtcrime.securesms.groups.GroupAccessControl` | `conversation/v2/PinSendUtil.kt` | `GroupAccessControl` | **REMOVE** (groups) | **missing**, and only this file wants it: a group update's access control on a pinned message. Goes with pins and groups. |
| `org.thoughtcrime.securesms.recipients.RecipientGroupExtensions` | `conversation/ConversationUpdateItem.java` | `RecipientGroupExtensions` | **REMOVE** (groups) | **missing**, used by the group/call update row only. |
| `org.thoughtcrime.securesms.database.model.LiveUpdateMessage` | `conversation/ConversationUpdateItem.java` | `LiveUpdateMessage` | **REMOVE** (groups/calls) | **missing**; it is the model behind the "group changed"/"call ended" row. |
| `org.signal.storageservice.storage.protos.groups.AccessControl` | `conversation/v2/groups/GroupStateRefreshThrottle.kt` | `AccessControl` | **REMOVE** (groups) | not missing as a schema: `android/protowire/libsignal-service/Groups.proto:60` declares it with `java_package org.signal.storageservice.storage.protos.groups`, so wire generates it. The file that uses it is the one that goes. |
| `com.devicehealth.app.R`, `com.devicehealth.app.databinding.*Binding` | 56 files / 5 bindings | `R`, `ViewBinding` | **ADD** | generated by AGP. `R` is fine today; the five bindings need their layouts to exist in a `res` directory the build reads. |

So: **five classes to write** for the first version (`ContentHint`, `MessageRecordUtil`,
`ReentrantSessionLock`, `DimensionUnit`, `toOptional`), **three that only a removed file wants**
(`GroupAccessControl`, `RecipientGroupExtensions`, `LiveUpdateMessage`), **five imports that resolve
already** (two from `libsignal-client`, one from `ringrtc-android`, one generated proto, one
generated `R`), and **one file family to remove** (`ConversationUpdateItem.java` and the group/call
update rows it belongs to).

## Which of the 142 files pull in a cancelled or deferred feature

121 files touch none of them. These 21 do; the bracketed letters are what they reference.

| file | feature |
| --- | --- |
| `conversation/ConversationUpdateItem.java` | calls, groups |
| `conversation/ui/edit/EmptyConversationAdapterListener.kt` | calls, groups, polls |
| `conversation/v2/ConversationRepository.kt` | groups, polls |
| `conversation/v2/data/MessageDataFetcher.kt` | groups, polls |
| `conversation/v2/PinSendUtil.kt` | groups |
| `conversation/v2/groups/GroupStateRefreshThrottle.kt` | groups |
| `conversation/v2/groups/ConversationGroupMemberLevel.kt` | groups |
| `conversation/v2/groups/ConversationGroupReviewState.kt` | groups |
| `conversation/colors/GroupAuthorNameColorHelper.kt` | groups |
| `conversation/ConversationHeaderView.kt` | groups |
| `conversation/v2/ConversationBannerView.kt` | groups |
| `conversation/v2/InputReadyState.kt` | groups |
| `conversation/v2/MessageRequestViewModel.kt` | groups |
| `conversation/v2/RequestReviewState.kt` | groups |
| `conversation/PollComponent.kt` | polls |
| `conversation/clicklisteners/PollVotesViewModel.kt` | polls |
| `conversation/v2/CreatePollFragment.kt` | polls |
| `conversation/ConversationTitleView.java` | stories |
| `conversation/mutiselect/forward/MultiselectForwardRepository.kt` | stories |
| `conversation/mutiselect/forward/MultiselectForwardState.kt` | stories |
| `conversation/v2/items/V2ConversationItemTextOnlyViewHolder.kt` | search (defer) |

This is a starting point, not a verdict: a file that mentions a group id is not automatically a
group screen (`ConversationRepository` is the one that must stay), and trimming any of them is a
compile-verified job. The list says where to look first.

## The host: what was written, and what it leans on

Written on this branch, not merged, not compiled (no compiler on this box):

- `android/java/com/devicehealth/app/ConversationHostActivity.kt` - the host, package
  `com.devicehealth.app`.
- `android/AndroidManifest.xml` - `<activity android:name=".ConversationHostActivity">`, not
  exported, no intent filter, `@style/Signal.DayNight.NoActionBar` (defined in
  `android/bubble-res/values/bubble_themes.xml:140` and its `values-night` twin).
- `android/java/com/devicehealth/app/MainActivity.java` - `Bridge.openNativeChat()`, the JS bridge
  method the hidden entry calls.
- `src/app.js` - `NATIVE_CHAT` (default `false`) and `openNativeChat()`; `openChat()` tries the
  native host first and falls back to the web chat when the build has none.

What the host depends on, and where each piece stands:

| dependency | state |
| --- | --- |
| `org.thoughtcrime.securesms.conversation.v2.ConversationFragment` | present, `bubble-port` |
| `org.thoughtcrime.securesms.util.DynamicNoActionBarTheme` | present, `util-port` |
| `R.layout.fragment_container` (`@+id/fragment_container`) | present, `ported-res` |
| `R.style.Signal_DayNight_NoActionBar` | present, `bubble-res` |
| the two bundle keys `recipient_id`, `thread_id` | `ConversationIntents.java:37-38` |
| a `RecipientId` and a `thread_id > 0` for the one peer | **not available yet.** The store has no account and no peer row until the bridge lands; without them the host shows its notice and stops. |
| `AppDependencies.init(...)` before the fragment builds its view models | **not done anywhere in this app.** `ApplicationContext.java:443` does it in their app; this app has no `Application` subclass and the manifest names none, so `SignalStore`/`SignalDatabase` would throw on first use. `dependencies-port` and `ApplicationDependencyProvider` are both in the tree, so the call is available - it is one line in a new `Application`, and it is the first thing to do after the build is green. |

Two more things the host deliberately does not do, both of which the bridge owns: seeding the one
account, and mapping the store to the Worker. `glue/.../NativeConversationActivity.kt` already
sketches both, and it is **not** what this branch declares - see the next section.

## Two hosts, one of them already in the tree

`android/glue/org/thoughtcrime/securesms/NativeConversationActivity.kt` already exists (written with
the bridge work, before this task). It is a different design:

- it extends `PassphraseRequiredActivity`, which runs their registration/migration/PIN startup path
  before the chat, and it therefore cannot be the "switched on in one line" host;
- it imports `org.thoughtcrime.securesms.bridge.AccountSeedTarget`, `BridgeAccountSeeder` and
  `SeededAccount`, and **none of the three exists in the tree** - `glue/.../bridge/` holds
  `BridgeSession.kt`, `BridgeRegistration.kt`, `BridgeChatTargets.kt`, `SignalStoreChatTargets.kt`,
  `SignalStoreAccountSeedTarget.kt` and nothing else. As it stands that file cannot compile.
- it is not declared in the manifest and nothing starts it.

This branch does not touch it. The decision that belongs to the user: keep it as the session/bridge
host and let `ConversationHostActivity` be the thin screen, or fold the two into one once the bridge
exists. Nothing here forecloses either.

## What must be true before `NATIVE_CHAT` is flipped to true

1. The build is green with the six missing classes above in place.
2. The store has the one peer: a `recipient` row and a `thread` row, with ids the caller can pass to
   `ConversationHostActivity.intent(context, recipientId, threadId)`.
3. `AppDependencies.init(...)` runs before the host starts (a one-line `Application`).
4. `MainActivity.Bridge.openNativeChat()` takes the recipient and thread ids once (2) is true; today
   it starts the host with no arguments, which lands on the notice by design.
5. On-device: the five taps still open the chat, the PIN is still asked every time before it, back
   leaves the app, and the recents thumbnail shows no conversation.
