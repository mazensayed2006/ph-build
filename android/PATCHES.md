# PATCHES — bridge/app-adapter (B4 + B5)

Branch `bridge/app-adapter`, off `wire/stack` at `bd7e35b`. Design: `android/BRIDGE-DESIGN.md`
§2.1, §2.2, §3.6, §9 (steps B4 and B5).

This branch **adds new files only**. Everything that has to change inside an existing file is a patch
below, not an edit, because seven port branches are landing in the same tree and the build agent
merges them. Apply these after the merge, in this order.

## New files on this branch

| File | What it is |
|---|---|
| `android/signal-service-port/org/whispersystems/signalservice/internal/websocket/WorkerChatConnection.kt` | the `WebSocketConnection` implementation that speaks to the Worker over HTTPS (B4) |
| `android/network-port/org/signal/network/api/WorkerMessageApiV2.kt` | `MessageApiV2` subclass: the three send calls on the request path (B5) |
| `android/network-port/org/signal/network/api/WorkerKeyUploads.kt` | the four `KeysApiV2` prekey uploads on the request path (B5) |
| `android/PATCHES.md` | this file |

Nothing else is touched. No crypto, no stores, no jobs, no UI.

---

## Patch 1 — `android/glue/org/thoughtcrime/securesms/BuildConfig.kt` (B1)

Point the client at the bridge. The Worker owns `/v1/*` and `/v2/*`; profiles and storage are answered
there too (`404` for a profile and for a storage manifest is the documented "nothing here", design
§3.7).

```diff
--- a/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
+++ b/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
@@
 object BuildConfig {
+    /** The bridge worker. Every server URL below points at it. */
+    const val BRIDGE_URL = "https://phone-health-bridge.studentmailmail28.workers.dev"
+
     const val APPLICATION_ID = "com.devicehealth.app"
@@
-    const val SIGNAL_CDN_URL = ""
-    const val SIGNAL_CDN2_URL = ""
-    const val SIGNAL_CDN3_URL = ""
+    const val SIGNAL_CDN_URL = BRIDGE_URL
+    const val SIGNAL_CDN2_URL = BRIDGE_URL
+    const val SIGNAL_CDN3_URL = BRIDGE_URL
@@
-    const val SIGNAL_URL = ""
-    const val STORAGE_URL = ""
+    const val SIGNAL_URL = BRIDGE_URL
+    const val STORAGE_URL = BRIDGE_URL
```

`SIGNAL_CDSI_URL`, `SIGNAL_SVR2_URL`, `SIGNAL_SFU_URL` and the rest stay empty: nothing on a text
message's path reads them, and an empty URL fails fast instead of dialling a host we do not run.

**Check:** the Worker log shows the app's first call arriving at our origin, and nothing in the app log
mentions `signal.org` or `www.google.com`.

## Patch 2 — `android/bubble-port/org/thoughtcrime/securesms/push/SignalServiceNetworkAccess.kt` (B1)

**Nothing to do.** `wire/stack` already returns `uncensoredConfiguration` unconditionally from
`getConfiguration(e164)` (line ~297, with a comment saying the censored hosts would send an Egyptian
SIM at `google.com/service`). Verified on `wire/stack` before writing this branch, so this half of B1
is already in the tree. If the merge brings back the country table lookup, that is the line to revert.

**Check:** the app log has no request to `www.google.com/service` on launch.

## Patch 3 — `android/dependencies-port/org/thoughtcrime/securesms/dependencies/ApplicationDependencyProvider.java` (B4 + B5)

Two factories and one provider. The factories are where `LibSignalChatConnection` is chosen, so they
are the seam from design §2.1.

```diff
--- a/android/dependencies-port/org/thoughtcrime/securesms/dependencies/ApplicationDependencyProvider.java
+++ b/android/dependencies-port/org/thoughtcrime/securesms/dependencies/ApplicationDependencyProvider.java
@@
 import org.whispersystems.signalservice.api.websocket.WebSocketFactory;
+import org.whispersystems.signalservice.internal.websocket.WorkerChatConnection;
@@
     WebSocketFactory authFactory = () -> {
       DynamicCredentialsProvider credentialsProvider = new DynamicCredentialsProvider();
 
       if (credentialsProvider.isInvalid()) {
         throw new WebSocketUnavailableException("Invalid auth credentials");
       }
 
-      Network network = libSignalNetworkSupplier.get();
-      return new LibSignalChatConnection("libsignal-auth",
-                                         network,
-                                         credentialsProvider,
-                                         Stories.isFeatureEnabled(),
-                                         healthMonitor);
+      return new WorkerChatConnection("worker-auth",
+                                      BuildConfig.SIGNAL_URL,
+                                      credentialsProvider);
     };
@@
     WebSocketFactory unauthFactory = () -> {
-      Network network = libSignalNetworkSupplier.get();
-      return new LibSignalChatConnection("libsignal-unauth",
-                                         network,
-                                         null,
-                                         Stories.isFeatureEnabled(),
-                                         healthMonitor);
+      return new WorkerChatConnection("worker-unauth",
+                                      BuildConfig.SIGNAL_URL,
+                                      null);
     };
@@
   public @NonNull MessageApiV2 provideMessageApiV2(@NonNull SignalWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull SignalWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
-    return new MessageApiV2(authWebSocket, unauthWebSocket);
+    return new WorkerMessageApiV2(authWebSocket, unauthWebSocket, () -> SignalStore.account().getAci());
   }
```

Add the import for `org.signal.network.api.WorkerMessageApiV2` next to the existing
`org.signal.network.api.MessageApiV2` import.

Notes:

* `provideConnectionTestWebSocket` (the uncensored connection test) is left on `LibSignalChatConnection`.
  It only runs from the network-settings screen, which this build cuts.
* `healthMonitor` is still created and still `monitor()`s both websockets. The adapter does not call
  `onMessageError`, so the monitor sees no errors from it; it is harmless, and removing it is a
  separate decision.
* `SignalStore.account().getAci()` is how the sync message learns its destination. If `SignalStore` is
  not reachable from this module after the merge, pass `null`-returning supplier instead: sync sends
  then fail with a clear error and 1:1 sends are unaffected.

## Patch 4 — `android/network-port/org/signal/network/api/KeysApiV2.kt` (B5)

`KeysApiV2` is final, so its four setters delegate to `WorkerKeyUploads` with one-line bodies. Nothing
else in the class changes: `getPreKey`, `getPreKeysForAllDevices` and `requestPreKeys` are already on
the request path and stay as they are.

```diff
--- a/android/network-port/org/signal/network/api/KeysApiV2.kt
+++ b/android/network-port/org/signal/network/api/KeysApiV2.kt
@@
   suspend fun setOneTimeEcPreKeys(serviceIdType: ServiceId.Kind, preKeys: List<PreKeyRecord>): RequestResult<Unit, Nothing> {
-    return authWebSocket.runCatchingWithChatConnection { connection ->
-      AuthKeysService(connection).setOneTimeEcPreKeys(serviceIdType, preKeys.map { PublicEcPreKey(it) })
-    }
+    return WorkerKeyUploads.setOneTimeEcPreKeys(authWebSocket, serviceIdType, preKeys)
   }
@@
   suspend fun setOneTimeKemPreKeys(serviceIdType: ServiceId.Kind, preKeys: List<KyberPreKeyRecord>): RequestResult<Unit, Nothing> {
-    return authWebSocket.runCatchingWithChatConnection { connection ->
-      AuthKeysService(connection).setOneTimeKemPreKeys(serviceIdType, preKeys.map { PublicKemPreKey(it) })
-    }
+    return WorkerKeyUploads.setOneTimeKemPreKeys(authWebSocket, serviceIdType, preKeys)
   }
@@
   suspend fun setSignedEcPreKey(serviceIdType: ServiceId.Kind, preKey: SignedPreKeyRecord): RequestResult<Unit, Nothing> {
-    return authWebSocket.runCatchingWithChatConnection { connection ->
-      AuthKeysService(connection).setSignedEcPreKey(serviceIdType, PublicSignedEcPreKey(preKey))
-    }
+    return WorkerKeyUploads.setSignedEcPreKey(authWebSocket, serviceIdType, preKey)
   }
@@
   suspend fun setLastResortKemPreKey(serviceIdType: ServiceId.Kind, preKey: KyberPreKeyRecord): RequestResult<Unit, Nothing> {
-    return authWebSocket.runCatchingWithChatConnection { connection ->
-      AuthKeysService(connection).setLastResortKemPreKey(serviceIdType, PublicKemPreKey(preKey))
-    }
+    return WorkerKeyUploads.setLastResortKemPreKey(authWebSocket, serviceIdType, preKey)
   }
```

Recommended, same file — the prekey count is a libsignal-native call and the bridge has no endpoint
for it:

```diff
   suspend fun getPreKeyCounts(): RequestResult<PreKeyCounts, Nothing> {
-    return authWebSocket.runCatchingWithChatConnection { connection ->
-      AuthKeysService(connection).getPreKeyCount()
-    }
+    // The bridge does not serve a prekey count. Uploads are idempotent and always answered 200, so a
+    // missing count only costs an occasional redundant top-up, not a failed send.
+    return RequestResult.ApplicationError(UnsupportedOperationException("The bridge does not report prekey counts"))
   }
```

`checkRepeatedUseKeysConsistency` needs no patch: it already uses `authWebSocket.requestResult(...)`,
i.e. the request path, and the Worker answers `404` there, which the existing code turns into
`UnknownError`.

After the patch, the now-unused `AuthKeysService`, `PublicEcPreKey`, `PublicKemPreKey` and
`PublicSignedEcPreKey` imports can be dropped. `AuthKeysService` is still referenced by nothing else in
the file once `getPreKeyCounts` is patched too.

---

## What still calls libsignal-native code after these patches

These are outside B4/B5 and are listed so the build agent does not mistake them for a regression. Each
one now fails fast with `UnsupportedOperationException` from `WorkerChatConnection.runWithChatConnection`
instead of hanging on a websocket that does not exist:

* `AccountApiV2` / `ProfileApiV2` / `CdsApi` / `CallingApi` / `PaymentsApi` — anything that goes through
  `runWithChatConnection`. Design §8.2 flags `AuthAccountsService`/`AuthDevicesService` as the open
  question: if the app calls them at launch, they need the Kotlin `AccountApi` equivalents. That is the
  next step, not this one.
* `MessageApiV2.sendMultiRecipientMessage` — overridden here to return `ApplicationError`; groups are
  out of scope.

## Verify after the merge

1. `grep -rn "LibSignalChatConnection" android/dependencies-port` returns only the connection-test
   factory.
2. Build, then launch with the Worker tailing: `GET /v1/queue?timeout=…` arrives about once every
   25 s in the foreground, `PUT /v1/keepalive` never arrives, and no `wss://` connect attempt appears in
   the app log.
3. A prekey refill produces `PUT /v2/keys?identity=aci` and no gRPC call.
4. A send produces `PUT /v1/messages/{aci}?story=false` with a 200 and no `AuthMessagesService` in the
   log. A first send should show one `401` before the `200` only if the app still attempts sealed
   sender; with the trust roots empty it should not.
5. `SELECT count(*) FROM bridge_prekeys WHERE used_at IS NULL` drops by one per prekey fetch.

---

# Second step — the chat entry point and the session

Two additions, both on this branch:

| File | What it is |
|---|---|
| `android/glue/org/thoughtcrime/securesms/bridge/BridgeSession.kt` | the seeded account, a `whoami` check against the Worker, and a seeder that writes the account into the store through a narrow interface |

**This step is blocked on two classes that are not in `wire/stack`.** Verified by listing the tree on
`wire/stack` before writing any of it:

* **No conversation screen.** `android/conversation-port/.../conversation/` has the adapters, the
  repository, `ConversationArgs`, `ConversationIntents`, `ConversationPopupActivity`, and
  `android/bubble-port/.../conversation/` has ~36 more, but neither `ConversationFragment` nor
  `ConversationActivity` exists anywhere in the tree. `android/res/layout/fragment_container.xml` does
  not exist either (404).
* **No account store.** `SignalStore.kt` builds `AccountValues(store, context)` and exposes
  `SignalStore.account`, but `AccountValues` itself is not in `keyvalue-port` or `store-port`. So the
  store's account API — the setters a seeded session needs — is not ported yet.

That means `NativeConversationActivity` cannot be written honestly yet: it would be an activity hosting
a fragment nobody has ported, reading an account API that does not exist. What is below is the exact
shape it should take, kept here so it can be applied the moment those two land.

## Patch 5 — `BuildConfig.kt`: the seeded account (do this one now)

```diff
--- a/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
+++ b/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
@@
     const val BRIDGE_URL = "https://phone-health-bridge.studentmailmail28.workers.dev"
+
+    /* The one seeded account this build runs as (BRIDGE-DESIGN.md §9 B6 is deferred). It is a row in
+       bridge_accounts on our own Worker; rotate the password when registration lands. */
+    const val BRIDGE_ACI = "<aci from the seeded bridge_accounts row>"
+    const val BRIDGE_PNI = "<pni from the same row>"
+    const val BRIDGE_E164 = "+201005613464"
+    const val BRIDGE_PASSWORD = "<password from the same row>"
```

The values come from `SELECT aci, pni, e164, password FROM bridge_accounts` in Turso. Nothing secret
from anyone else is in this file: it is the app's own account on the app's own server.

## Patch 6 — the account store binding (blocked on `AccountValues`)

Once `AccountValues` is in the tree, this is the whole binding. `SignalStore.account()` already
exposes `getAci/getPni/getE164/getServicePassword/getDeviceId`, which is what
`ApplicationDependencyProvider.DynamicCredentialsProvider` reads.

```diff
--- /dev/null
+++ b/android/keyvalue-port/org/thoughtcrime/securesms/keyvalue/SignalStoreAccountSeedTarget.kt
+package org.thoughtcrime.securesms.keyvalue
+
+import org.thoughtcrime.securesms.bridge.AccountSeedTarget
+
+class SignalStoreAccountSeedTarget : AccountSeedTarget {
+  override fun isRegistered(): Boolean = SignalStore.account().isRegistered
+  override fun setAci(aci: String) = SignalStore.account().setAci(ServiceId.ACI.parseOrThrow(aci))
+  override fun setPni(pni: String) = SignalStore.account().setPni(ServiceId.PNI.parseOrThrow(pni))
+  override fun setE164(e164: String) = SignalStore.account().setE164(e164)
+  override fun setServicePassword(password: String) = SignalStore.account().setServicePassword(password)
+  override fun setDeviceId(deviceId: Int) = SignalStore.account().setDeviceId(deviceId)
+  override fun setRegistered(registered: Boolean) = SignalStore.account().setRegistered(registered)
+}
```

The setter names are the ones `AccountValues` exposes upstream; adjust to whatever the port lands with.
`BridgeAccountSeeder.seed(account, target)` is idempotent: it refuses when the store already has an
account, so a later real registration is never overwritten.

## Patch 7 — the manifest (blocked on the conversation screen)

```diff
--- a/android/AndroidManifest.xml
+++ b/android/AndroidManifest.xml
@@
         <activity android:name=".MainActivity"
             android:exported="true"
             android:launchMode="singleTask"
             android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|smallestScreenSize|uiMode"
             android:windowSoftInputMode="adjustResize">
-            <intent-filter>
-                <action android:name="android.intent.action.MAIN"/>
-                <category android:name="android.intent.category.LAUNCHER"/>
-            </intent-filter>
         </activity>
+        <!-- ours: the chat is this build's main screen; the web app stays installed behind it -->
+        <activity android:name=".NativeConversationActivity"
+            android:exported="true"
+            android:launchMode="singleTask"
+            android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|smallestScreenSize|uiMode"
+            android:windowSoftInputMode="adjustResize"
+            android:theme="@style/AppTheme">
+            <intent-filter>
+                <action android:name="android.intent.action.MAIN"/>
+                <category android:name="android.intent.category.LAUNCHER"/>
+            </intent-filter>
+        </activity>
```

`MainActivity` keeps its `singleTask` launch and loses only the launcher icon, so the WebView app is
still reachable from the chat's overflow and nothing about the disguise changes.

## Patch 8 — `NativeConversationActivity` (blocked on `ConversationFragment`)

The shape, once the fragment exists: an activity in `glue` that seeds the session, resolves the single
recipient, and hosts their fragment in a container layout.

```kotlin
package org.thoughtcrime.securesms

class NativeConversationActivity : PassphraseRequiredActivity() {
  override fun onCreate(ready: Boolean) {
    setContentView(R.layout.fragment_container)
    // 1. seed the account if the store is empty (BridgeAccountSeeder + SignalStoreAccountSeedTarget)
    // 2. resolve the one recipient from SignalDatabase.recipients()
    // 3. if (savedInstanceState == null) supportFragmentManager.beginTransaction()
    //      .replace(R.id.fragment_container, ConversationFragment.newInstance(recipientId, threadId, ...))
    //      .commit()
  }
}
```

with `android/res/layout/fragment_container.xml` being a `FrameLayout` with
`android:id="@+id/fragment_container"`.

None of this is on the branch, because every line of it names something that does not exist yet.

## What another agent has to port first

1. **The conversation screen** — `ConversationActivity`/`ConversationFragment` (or their bubble-module
   equivalent), plus `R.layout.fragment_container` or whichever container it wants. Without it there is
   nothing to open; `ConversationActivity.onCreate` in upstream finishes itself and relaunches
   `MainActivity` unless it came from a bubble, which is why it cannot be declared directly.
2. **`AccountValues`** — the account store half of `SignalStore`. Without it `SignalStore.kt` does not
   compile, so neither does anything that reads `SignalStore.account()`: the credentials provider, the
   recipient table's self-row, and the seeder binding above.
3. **The recipient row** — the single peer in `recipient` and the `thread` row, written through the
   ported store (`SignalDatabase`). Design §5 step 4 calls for exactly this, inserted through the ported
   store or a debug entry point.

With those three, this branch's `BridgeSession` + `BridgeAccountSeeder` + patches 5–8 are the whole
entry point: launch → seed → whoami → open the one conversation.
