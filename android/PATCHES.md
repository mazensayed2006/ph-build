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

Two additions on this branch:

| File | What it is |
|---|---|
| `android/glue/org/thoughtcrime/securesms/bridge/BridgeSession.kt` | the seeded account, a `whoami` check against the Worker, and a seeder that writes the account into the store through a narrow interface |
| `android/glue/org/thoughtcrime/securesms/NativeConversationActivity.kt` | the launcher: seeds the session, then hosts `ConversationFragment` in `R.layout.fragment_container` for the one conversation |

A correction to an earlier note in this file: `ConversationFragment.kt` and `ConversationActivity.kt`
**do** exist — they are under `conversation/v2/` (`bubble-port/.../conversation/v2/ConversationFragment.kt`,
`conversation-port/.../conversation/v2/ConversationActivity.kt`), and `R.layout.fragment_container` is
`android/ported-res/layout/fragment_container.xml`. A feature is not one directory.

`ConversationActivity` still cannot go in the manifest: `onCreate` relaunches `MainActivity` with
`ConversationIntents.ACTION` and finishes itself unless it came from a bubble
(`ConversationActivity.kt:76-92`). `NativeConversationActivity` does what that activity does after the
bubble check, with no bubble.

## The seeded account

Registered against the live Worker with `POST /v1/registration` (B6's endpoint, body from
`BRIDGE-DESIGN.md` §3.3), and checked with `GET /v1/accounts/whoami` (200 with these values, 401 with a
wrong password):

| Field | Value |
|---|---|
| e164 | `+201005613464` |
| aci | `847111c2-5775-4b7a-a442-89a92adea773` |
| pni | `475483a0-47b5-434a-922d-9f0d0427ce95` |
| password | **not in this repository.** It is in the vault as `phone-health-bridge/test-account-password`, and it reaches the build through `local.properties` (patch 5). |

The account was registered twice: the first password was written into this file by mistake, so the
account was re-registered with a fresh one (same ACI, `reregistration: true`, the old password now
answers 401). The password that works is only in the vault.

## Mandatory before §5: the app re-registers with its own keys

The seeding registration carried placeholder identity keys, because the phone generates its own on first
launch and the app has no registration path yet. The `bridge_devices` row for this account therefore
holds keys the phone does not have, and a peer fetching this account's prekey bundle gets a bundle it
cannot open a session with.

**The fix is the app re-registering, not a hand-written `UPDATE`.** B6 has to land: the app posts its own
`aciIdentityKey`, `pniIdentityKey`, signed prekeys and last-resort PQ prekeys to `POST /v1/registration`,
the Worker upserts the same `bridge_devices` row (same ACI, new password, real keys), and the password
that registration uses replaces the seeded one — at which point `local.properties` and the vault entry
above are dead and should be removed. Until that happens, the seeded account is good for proving the
queue and the transport, and not for proving a two-phone message.

## Patch 5 — the seeded account, without the password in the tree

`BuildConfig.kt` gets the three non-secret identifiers. The password comes from `local.properties`,
which is not committed, and is injected as a generated string resource so no source file ever holds it.

```diff
--- a/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
+++ b/android/glue/org/thoughtcrime/securesms/BuildConfig.kt
@@
     const val BRIDGE_URL = "https://phone-health-bridge.studentmailmail28.workers.dev"
+
+    /* The one seeded account this build runs as (BRIDGE-DESIGN.md §9 B6 is deferred). Identifiers
+       only: the password comes from local.properties as R.string.bridge_password, never from here. */
+    const val BRIDGE_ACI = "847111c2-5775-4b7a-a442-89a92adea773"
+    const val BRIDGE_PNI = "475483a0-47b5-434a-922d-9f0d0427ce95"
+    const val BRIDGE_E164 = "+201005613464"
```

```diff
--- a/android/app/build.gradle
+++ b/android/app/build.gradle
@@
     defaultConfig {
+        // The bridge test account's password. local.properties is not committed; without the property
+        // the resource is empty and BridgeSession.verify() reports 401 on first launch instead of the
+        // build holding a secret.
+        resValue "string", "bridge_password", (project.findProperty("phoneHealth.bridgePassword") ?: "")
     }
```

`android/local.properties` (git-ignored, never committed):

```
phoneHealth.bridgePassword=<the password from the vault entry phone-health-bridge/test-account-password>
```

`NativeConversationActivity.seededAccount()` reads it with `getString(R.string.bridge_password)`.

## Patch 6 — the account store binding (applied on this branch)

`AccountValues` is in the tree after all: `bubble-port/org/thoughtcrime/securesms/keyvalue/AccountValues.kt`,
byte identical to 8.40.2. `bridge/store` moves it to `keyvalue-port`, same package, so no import changes.
Its API is exactly what the seed needs, so the binding is a real file on this branch instead of a patch:

`android/glue/org/thoughtcrime/securesms/bridge/SignalStoreAccountSeedTarget.kt`

| `AccountSeedTarget` | `AccountValues` |
|---|---|
| `isRegistered()` | `SignalStore.account().isRegistered` |
| `setAci(aci)` | `setAci(ServiceId.ACI.parseOrThrow(aci))` |
| `setPni(pni)` | `setPni(ServiceId.PNI.parseOrThrow(pni))` |
| `setE164(e164)` | `setE164(e164)` |
| `setServicePassword(password)` | `setServicePassword(password)` |
| `setDeviceId(deviceId)` | `account().deviceId = deviceId` (a `var`, not a setter) |
| `setRegistered(registered)` | `setRegistered(registered)` |

`BridgeAccountSeeder.seed` refuses when `isRegistered` is already true, so a real registration is never
overwritten by the seed.

## Patch 7 — the manifest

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
+        <!-- ours: number, code, done. Runs BridgeRegistration, which writes the account and its keys. -->
+        <activity android:name=".NativeRegistrationActivity"
+            android:exported="false"
+            android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|smallestScreenSize|uiMode"
+            android:windowSoftInputMode="adjustResize"
+            android:theme="@style/AppTheme"/>
```

`MainActivity` keeps its `singleTask` launch and loses only the launcher icon, so the WebView app is
still reachable and nothing about the disguise changes.

## Patch 8 — wiring the activity (the other half is `bridge/store`)

The recipient half is branch `bridge/store`: it adds `BridgeChatTargets.kt` (a narrow seed interface plus
`BridgeChatSeeder`) and `SignalStoreChatTargets.kt` (its binding to `SignalDatabase`), and its
`PATCHES-STORE.md` patch 2 wires `NativeConversationActivity.setTargetProvider`. Apply that patch as
written. The only thing to reconcile is a name: their `BridgeChatTarget` and this branch's
`NativeConversationActivity.ChatTarget` are the same pair, and their patch maps one to the other.

The hooks then read:

```java
NativeConversationActivity.setSeedTarget(new SignalStoreAccountSeedTarget());
NativeConversationActivity.setTargetProvider(context -> { … BridgeChatSeeder.seed(…) … });
// registrationStarter stays null until the registration entry point exists (see below)
```

Their patch 3 adds `BRIDGE_PEER_E164`, `BRIDGE_RECIPIENT_ID` and `BRIDGE_THREAD_ID` to `BuildConfig`. The
peer number for testing is `+201000000001`; the real one is Mazen's decision and is not in this repo.

## What still has to land, in order

1. **Merge `bridge/store`** — it carries `RegistrationLockReminders` (the class that actually kept
   `SignalStore` from compiling), the `AccountValues` move, and the recipient seed this branch's
   `targetProvider` expects.
2. **The registration entry point** — the ported package has the data layer, but its screen is a Gradle
   module that is neither published nor ported (next section).
3. **A build.** Nothing on this branch has been compiled: there is no JDK, Android SDK or Gradle on this
   machine. What was checked is what a compiler checks first: every class named by the new files exists
   at the package path it imports, and every method called on the ported classes exists with that name
   and shape.

## Registration: the Worker is ready, the app's screen is not in the tree

**The Worker's §3.2 flow is live and correct.** Exercised against
`https://phone-health-bridge.studentmailmail28.workers.dev` with the seeded number:

| Call | Answer |
|---|---|
| `POST /v1/verification/session {"number":"+201005613464"}` | `200` + `{id, nextSms:0, nextCall:0, nextVerificationAttempt:0, allowedToRequestCode:true, requestedInformation:[], verified:false}` |
| `GET /v1/verification/session/{id}` | `200`, same metadata |
| `POST /v1/verification/session/{id}/code {"transport":"sms","client":"android"}` | `200`, same metadata |
| `PUT /v1/verification/session/{id}/code {"verificationCode":"123456"}` | `200` with `verified:true` |
| the same `PUT` with a wrong code on a fresh session | `409` |

**What is missing is the app's registration screen.** `android/registration-port` is in `srcDirs`
(`android/app/build.gradle:41-42`), but it holds the data layer (`RegistrationRepository`,
`QuickRegistrationRepository`, `RegistrationData`, the `v2/` controllers) plus `ui/RegistrationIntents`,
`ui/RegistrationViewModel` and `ui/RegistrationState`. Its entry point,
`org.signal.registration.RegistrationActivity`, is not a published artifact: `org/signal/registration` is
404 on Maven Central, 404 on `build-artifacts.signal.org`, and upstream it is the Gradle module
`feature/registration` (`namespace = "org.signal.registration"`, 305 files in `src/main`, 197 Kotlin,
~1.15 MB, Compose throughout). Porting that module is a branch of its own.

## Headless registration is implemented on this branch

`android/glue/org/thoughtcrime/securesms/bridge/BridgeRegistration.kt` drives the whole flow with no
screen, on the ported data layer:

| Step | Call |
|---|---|
| 1 | `RegistrationRepository.createSession(context, e164, password, mcc, mnc)` → `POST /v1/verification/session` |
| 2 | `RegistrationRepository.requestSmsCode(…, E164VerificationMode.SMS_WITHOUT_LISTENER)` → `POST …/{id}/code` |
| 3 | `RegistrationRepository.submitVerificationCode(context, sessionId, registrationData)` → `PUT …/{id}/code` |
| 4 | `RegistrationRepository.registerAccount(context, sessionId, registrationData)` → `POST /v1/registration` |
| 5 | `LocalRegistrationMetadataUtil.createLocalRegistrationMetadata(…)` then `RegistrationRepository.registerAccountLocally(context, metadata)` → the store write |

Step 5 is what makes this the real fix rather than a workaround: `registerAccountLocally` stores the
build's own identity keys and prekeys, the self recipient row, the e164, the service password and
`registered = true` — the exact state `DynamicCredentialsProvider` reads. After one run of
`BridgeRegistration.start` + `submitCode`, the seeded account row, its vault password and the
`local.properties` entry are all dead and should be removed.

The screen that calls it is on this branch too: `NativeRegistrationActivity` plus
`android/res/layout/bridge_registration.xml` — a number field, a "send code" button, a code field, a
"confirm" button, a spinner and an error line, nothing else. `NativeConversationActivity` hands off to it
when the store has no registered account (`registrationStarter` still overrides the handoff for tests).

Until that entry point exists, the seeded account is the fallback that lets the transport, the queue and
the prekey upload be exercised — and the identity-key mismatch above stands, so §5's two-phone proof
cannot use it.

## Re-checked after the sparse-checkout fix

The reference checkout behind this port was sparse, and the tree has since grown from 2,753 to 4,528
Kotlin files. Every "not in the tree" claim this branch relies on was re-checked against the current
`wire/stack`, and none of them changed:

| Class | Checked | Result |
|---|---|---|
| `org.signal.registration.RegistrationActivity` / `RegistrationRoute` | `registration-port/org/signal/registration/` on the current `wire/stack` | still absent — that directory holds only `screens/remotebackuprestore`, so the headless `BridgeRegistration` path stands |
| `org.signal.network.websocket.WebSocketRequestMessage` / `WebSocketResponseMessage` | not source files at all — **generated at build time** from `android/protowire/network/WebSocketResources.proto` (`java_package = org.signal.network.websocket`) | fine, and now checked against the proto: `WebSocketRequestMessage {verb, path, body, headers, id}` and `WebSocketResponseMessage {id, status, message, headers, body}` — the exact names and types `WorkerChatConnection` and `SignalWebSocket` use (`verb/path/headers/body/id` named arguments, `newBuilder()`, `id`/`status`) |
| `org.signal.core.util.Base64` | `core-util-port/…/core/util/` and `core-util-jvm-port/…/core/util/` | not at either path; `WorkerChatConnection` calls `Base64.encodeWithPadding` and `Base64.decode`, the same object `PreKeyEntity` uses for `encodeWithoutPadding`/`decode`. If the port lands it under another package, that is a one-line import change |

Two of the three are the only unverified assumptions left in the adapter, and both are named above so the
first build reports them as errors rather than as behaviour.
