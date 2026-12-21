# PATCHES — bridge/store

Branch `bridge/store`, off `wire/stack` at `6b63262b`. Scope: the store layer the conversation screen
needs — the account values `SignalStore` builds, the database and recipient table behind the one
recipient, and the seed that puts one recipient row and one thread row in the store.

This branch adds files and moves one. Everything that has to change inside a file that other branches
also touch is a patch below, not an edit, because the build agent owns the merge.

---

## What this branch adds

| File | What it is |
|---|---|
| `android/store-port/org/thoughtcrime/securesms/lock/RegistrationLockReminders.java` | their file, verbatim from `signalapp/Signal-Android` at `c05596c` (8.40.2), 49 lines |
| `android/glue/org/thoughtcrime/securesms/bridge/BridgeChatTargets.kt` | OURS: the narrow seed interface and `BridgeChatSeeder` |
| `android/glue/org/thoughtcrime/securesms/bridge/SignalStoreChatTargets.kt` | OURS: the binding of that interface to `SignalDatabase` |
| `android/PATCHES-STORE.md` | this file |

### Why `RegistrationLockReminders.java` is here

`keyvalue-port/.../SignalStore.kt` line 41 builds `PinValues(store, context, RegistrationLockReminders.INITIAL_INTERVAL)`,
and the class was not anywhere in the tree, so `SignalStore` could not compile — that was the real
blocker on `SignalStore`, not `AccountValues` (see the next section). Two files name it:
`SignalStore.kt` (`INITIAL_INTERVAL`) and `bubble-port/.../lock/SignalPinReminderDialog.java` line 54
(`scheduleReminder(context, false)`), and both calls exist in the ported file. It resolves against
`SignalStore.pin()` alone: the four members it calls
(`getLastSuccessfulEntryTime`, `getNextReminderInterval`, `setLastSuccessfulEntryTime`,
`setNextReminderInterval`) are the Java accessors of `PinValues`'s two `var`s
(`org/signal/storage/keyvalue/PinValues.kt`, `lastSuccessfulEntryTime`, `nextReminderInterval`), which
is byte identical to upstream. No resource, no brand string, so no declared edit.

It sits in `store-port` because `store-port` is the store layer's directory and is already in both
source sets. If the build agent would rather have the `lock` package in one place, the file can move
to `bubble-port/org/thoughtcrime/securesms/lock/` next to `SignalPinReminders.java` — the package is
what compiles, not the directory.

---

## What was already in the tree, and was therefore not ported again

All four classes the store needs are in this tree already, byte identical to their source:

| Class | Where it is | Lines | Verbatim? |
|---|---|---|---|
| `org.thoughtcrime.securesms.keyvalue.AccountValues` | `bubble-port/org/thoughtcrime/securesms/keyvalue/AccountValues.kt` | 812 | byte identical to `c05596c` |
| `org.thoughtcrime.securesms.database.SignalDatabase` | `database-port/org/thoughtcrime/securesms/database/SignalDatabase.kt` | 578 | byte identical to `c05596c` |
| `org.thoughtcrime.securesms.database.RecipientTable` | `database-port/org/thoughtcrime/securesms/database/RecipientTable.kt` | 5,805 | byte identical to `c05596c` |
| `org.thoughtcrime.securesms.recipients.Recipient` | `recipients-port/recipients/Recipient.kt` | 1,193 | two declared edits (see below) |

`bubble-port`, `database-port` and `recipients-port` are all in `java.srcDirs` and `kotlin.srcDirs` on
`wire/stack` (`android/app/build.gradle` lines 41-42). A second copy of any of them in `store-port` or
`keyvalue-port` would be a redeclaration of the same class in two source roots, which is a compile
error, so this branch does not make one. `store-port` holds only the four tables `database-port` does
not carry (`ThreadTable`, `MessageTable`, `AttachmentTable`, `ReactionTable`) plus the SQLCipher
helpers; that is why `SignalDatabase` looks absent from it and is not.

`Recipient.kt` sits at a short path (`recipients-port/recipients/...` instead of
`recipients-port/org/thoughtcrime/securesms/recipients/...`), which is why a directory listing reads as
"no Recipient class". Kotlin compiles by package declaration, so it resolves; only a file-by-path
search misses it. Its two edits are the ones the brand policy already declares: `R` forwarded to
`com.devicehealth.app.R`, and `R.string.Recipient_signal_call` → `R.string.Recipient_call`.

Dependency check on the four, by import against every path in the tree: nothing structural is missing.
What is left unresolved in their imports are top-level functions (resolved through another file in the
same package), generated protos (`databaseprotos`, `storage.protos`, from the proto build), nested
companion imports, and the short-path files above.

---

## The seed, step by step, and why it is idempotent

The peer's number is the key; ids are never the key. That matters because `recipient` is not empty on
a fresh install: `SignalDatabase.onCreateTablesIndexesAndTriggers` calls
`RecipientTable.insertDeletedContactAtCreationTime(db)`, so `_id` 1 is their deleted-contact row before
anything else exists. A seed that looked the recipient up by a hard-coded id would hand the thread to
that row, and the conversation would open on a contact that is not the peer.

First launch, fresh store:

1. `recipientIdFor("+201000000001")` → null (no row with that number).
2. `hasRealData(null)` → `message` count 0, `thread` count 0 → false, so the seed proceeds.
3. `insertRecipient` → `getOrInsertFromE164` → `_id` 2, the peer's row.
4. `insertThread("2")` → `getOrCreateThreadIdFor` → `thread._id` 1, referencing recipient 2.
5. Returns `BridgeChatTarget("2", 1)`.

Second launch, same store:

1. `recipientIdFor` → `"2"`; `threadIdFor("2")` → `1`.
2. `hasRealData(1)` → `message` count 0, `thread` count where `_id != 1` → 0 → false.
3. `knownRecipientId` and `knownThreadId` are both non-null, so neither `insert` is called and nothing
   is written.

Any launch after a real conversation exists: `hasRealData` sees a message row (or a thread that is
not ours) and returns `Outcome.Refused` before anything is written.

That walkthrough is read off the code and their table definitions. It has not been run: there is no
JDK, Android SDK, Gradle or emulator on this machine (see item 4 at the end).

---

## Re-checked after the sparse-checkout finding

An earlier reference checkout of their source was sparse, so "their file is not in the source" claims
made from a local `find` can be wrong. Nothing in this document rests on a local checkout, and the
three claims that could have been affected were re-run against the branch itself:

- **The byte-identity checks** were made against `raw.githubusercontent.com/signalapp/Signal-Android`
at `c05596c`, not against any local tree, so they are unaffected. The blob hashes on this branch are
`1bdf437e` (`AccountValues.kt`), `999d6d8c` (`SignalDatabase.kt`), `7d655432` (`RecipientTable.kt`),
`75c346ea` (`Recipient.kt`), `bbdceebe` (`RegistrationLockReminders.java`).
- **`RegistrationLockReminders` is still absent from this tree** — `git grep` over every path on
`bridge/store` returns only its two callers, the two documents, and the copy this branch adds.
- **Every import my dependency pass called unresolved resolves** to a top-level function, a generated
proto or a short-path file that is in the tree: `delete`, `select`, `update`, `updateAll`, `exists`,
`withinTransaction` in `store-port/.../core/database/SQLiteDatabaseExtensions.kt`; `readToList`,
`readToMap`, `readToSet`, `requireBlob`, `requireString`, `optionalString` in
`core-util-port/.../CursorExtensions.kt`; `nullIfBlank` in `core-util-jvm-port/.../StringExtensions.kt`;
`hasUnknownFields` in `core-util-jvm-port/.../ProtoExtensions.kt`; `booleanValue`/`stringValue`/
`longValue`/`integerValue`/`nullableBlobValue` in `keyvalue-port/.../SignalStoreValueDelegates.kt`.

---

## Patch 1 — `AccountValues.kt` moves to `keyvalue-port` (applied here)

The class is theirs and belongs to the key-value layer; it only ever lived in `bubble-port` because
that port was taken as a whole-tree snapshot. Moving it makes `keyvalue-port` the store layer the rest
of the wiring expects, and means a later trim of `bubble-port` cannot take `SignalStore`'s account API
with it.

Applied on this branch as a rename, not a copy, so there is exactly one `AccountValues` in the tree:

```diff
--- a/android/bubble-port/org/thoughtcrime/securesms/keyvalue/AccountValues.kt
+++ /dev/null
@@ -1,812 +0,0 @@
--- /dev/null
+++ b/android/keyvalue-port/org/thoughtcrime/securesms/keyvalue/AccountValues.kt
@@ -0,0 +1,812 @@
```

If the build agent would rather keep `bubble-port`'s set intact (`keyvalue-port/README.md` §"What is
not here" plans exactly that), revert this one commit and `bubble-port`'s copy is the live one again.
Do not keep both.

`keyvalue-port/README.md` and `android/MERGE-NOTES.md` still describe the old arrangement; neither is
corrected here, because both are the deployer's documents.

---

## Patch 2 — the seed, wired at startup (NOT applied)

`NativeConversationActivity` (branch `bridge/app-adapter`) asks for its target through
`targetProvider`. The seeder is the thing that answers it. In `ApplicationContext.onCreate`, next to
the other `setTargetProvider`-style calls:

```diff
--- a/android/bubble-port/org/thoughtcrime/securesms/ApplicationContext.java
+++ b/android/bubble-port/org/thoughtcrime/securesms/ApplicationContext.java
@@
+    NativeConversationActivity.setTargetProvider(context -> {
+      BridgeChatSeeder.Outcome outcome = BridgeChatSeeder.seed(
+        new SignalStoreChatTargets(),
+        BuildConfig.BRIDGE_RECIPIENT_ID,
+        BuildConfig.BRIDGE_THREAD_ID,
+        BuildConfig.BRIDGE_PEER_E164
+      );
+
+      if (outcome instanceof BridgeChatSeeder.Outcome.Ready) {
+        BridgeChatTarget target = ((BridgeChatSeeder.Outcome.Ready) outcome).getTarget();
+        return new NativeConversationActivity.ChatTarget(target.getRecipientId(), target.getThreadId());
+      }
+
+      return null;
+    });
```

Two notes for whoever applies it:

* `BridgeChatTarget` and `NativeConversationActivity.ChatTarget` are the same pair with different
  names, on two branches. One of them should go; the mapping above is what the merge needs either way.
* The seed runs on the launch path. `getOrInsertFromE164` and `getOrCreateThreadIdFor` are both
  idempotent, and `hasRealData` refuses before either is called, so a second launch writes nothing.

---

## Patch 3 — the three constants (NOT applied)

```diff
--- a/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
+++ b/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
@@
     const val BRIDGE_E164 = "+201005613464"
+
+    /** The one conversation this build opens: the peer's number, and the two ids the seed asks for. */
+    const val BRIDGE_PEER_E164 = ""
+    const val BRIDGE_RECIPIENT_ID = "1"
+    const val BRIDGE_THREAD_ID = 1L
```

`BRIDGE_PEER_E164` is empty on purpose: **the peer's number is not in this repo, in the design notes,
or anywhere else this branch can read, and inventing one would seed a conversation with a number
nobody owns.** It is the one decision left before the screen can open. The two ids are what a fresh
store assigns (`recipient._id` starts at 1, `thread._id` starts at 1); the seed logs and returns the
store's own ids if it disagrees.

---

## What is still missing for the conversation screen to open on one recipient

1. **The peer's number — Mazen's decision, not a build step.** The bridge design names a second
   account (`android/BRIDGE-DESIGN.md` §5 step 4, "A second account seeded the same way"; the doc lives
   on `bridge/design` and `bridge/worker`, 843 lines, identical on both) but gives no number for it,
   and no branch in this repo carries one: a grep for `+20` numbers over every path on every branch
   returns the app's own `+201005613464` and demo data in `src/demo.js`. The build runs on the
   placeholder `+201000000001` until he names the real peer; the seed itself is correct either way,
   because the number is one constant and nothing else in the tree reads it.
2. **The account seed's binding.** `SignalStoreAccountSeedTarget` (patch 6 of `bridge/app-adapter`)
   needs `AccountValues`, which is in the tree — so that patch can be applied as written once both
   branches are merged. Its setter names should be checked against `AccountValues`; they are
   `setAci/setPni/setE164/setServicePassword/setDeviceId/setRegistered` there today.
3. **The launcher.** `NativeConversationActivity` plus its manifest line live on `bridge/app-adapter`,
   not here. This branch is what it was waiting on.
4. **A build.** There is no JDK, Android SDK or Gradle on this machine, so nothing here was compiled.
   What was checked is what a compiler would check first: every class named by the new files exists in
   the tree at the package path they import, and every method called on the ported tables exists with
   that name and shape (`getByE164`, `getOrInsertFromE164`, `getThreadIdIfExistsFor`,
   `getOrCreateThreadIdFor`, `readableDatabase.rawQuery`). The Kotlin error count in CI is the real
   measure, and this branch cannot produce it.
