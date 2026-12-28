# Startup wiring: what their `ApplicationContext` did and this app has to do itself

Their `bubble-port/.../ApplicationContext.java` (`onCreate`, ~line 168) is the only place their whole
graph starts. This app does not use that class: it has `PhoneHealthApp` and `StoreInit`. Every step in
their startup list is therefore a call somebody has to remember to write here, and forgetting one is
silent - the class exists, the method exists, nothing throws, and the symptom shows up later and
somewhere else. That has now happened six times.

The audit behind this note compared every blocking step of their `onCreate` against what this app
runs, then swept the compiled tree for `init`/`initialize`/`install`/`register`/`setup`/`bootstrap`
functions with no caller.

## Missing, and fixed

| step | what breaks without it |
| --- | --- |
| `AppDependencies.blobs.initialize(...)` | every draft, voice note and picked picture is written through the blob store, and every entry point waits on `initialized` with no timeout: the voice recorder stopped before its first byte |
| `SignalGlideModule.registerGlideComponents` | a sticker, thumbnail or avatar that comes out of the store as ciphertext never draws |
| `AppForegroundObserver.begin()` | `isForegrounded()` answers false for the life of the process and no listener is ever notified; `ApplicationDependencyProvider` branches on it and the message loop subscribes to it |
| `AppDependencies.jobManager.beginJobLoop()` | the job runners never start: every enqueued job (attachment upload, retries, scheduled work) is written to the table and nothing runs it |
| `RegistrationUtil.maybeMarkRegistrationComplete()` | a registration that finished without its flag set stays "incomplete" forever |
| `SignalStore` accessors (`instance!!`) | any read before `StoreInit` finishes was an NPE; now a bounded wait (5s background, 2s main) and an error that names the state |
| `DeviceTransferBlockingInterceptor` static init | read the store at class load, NPE inside `<clinit>`, and the JVM never retries: the process lost the network access for good |

`android/check-startup-wiring.py` and `android/check-static-init-store.py` refuse the first six and the
last one from coming back.

## Present and correct, checked and left alone

`SqlCipherLibraryLoader.load`, `SignalDatabase.init`, `SignalStore.init`, `SignalStore.onFirstEverAppLaunch`
(guarded on `firstInstallVersion == -1`), `RemoteConfig.initDependencies`, `RemoteConfig.init`,
`PartAuthorityUris.init`, `AppDependencies.init`, and the security providers.

## Registered elsewhere, not a gap

The job constraints (`SealedSenderConstraint`, `RegisteredConstraint`, `StickersNotDownloadingConstraint`,
`BackupMessagesConstraintObserver`, `ChangeNumberConstraintObserver`, `DataRestoreConstraintObserver`,
`RestoreAttachmentConstraintObserver`, `DeletionNotAwaitingMediaDownloadConstraint`) each have a
`register(...)` that nothing calls *statically* - because `JobManager` calls it: its configuration
carries `JobManagerFactories.getConstraintObservers(context)`, which lists all thirteen observers, and
`JobManager.java:115` registers each one. A name-based sweep reports these as uncalled; they are not.

`IncomingMessageObserver` is the same kind of false positive. Nothing in this app constructs it,
because the chat does not pull through Signal's websocket: `com.devicehealth.app.chat.ChatSync.loop`
polls the bridge worker and is started from `ConversationHostActivity`, with `syncNow` from
`WatchService`, `MediaSendBridge` and `FcmFetchManager`. The phone's diag shows `sync ok in=...`
repeating, which is that loop. The observer is dead glue in this tree, like `BridgeRegistration.start`.

## Still uncalled, and what it costs

- `DatabaseMonitor.initialize` - database lock/size monitoring, diagnostics only.
- `TypefaceCache.warm` - the first font render does the work on whichever thread asks.
- `EmojiPageCache.load` - emoji pages load per use (latency, not breakage).
- `SignalLocalMetrics.start` / `LocalMetrics.start` - cold-start metrics only.
- `FcmFetchManager.startBackgroundService` - the push path never starts the fetch service.

## Cold start, second launch, killed mid-sync

- No network at cold start: nothing on the startup path waits on a socket (SQLCipher, database,
  key/value store, blobs, emoji are local), so the health page and the chat open; only send and
  receive fail.
- Second launch: the first-launch seeding is guarded on `firstInstallVersion == -1`, and `StoreInit`
  re-runs the same order in every process. Nothing carried across launches can wedge it.
- Killed mid-sync: startup reads no sync state, so a killed process cannot stop the chat opening. The
  exposure is inside the sync path (half-written rows), not in startup.

## Where the chat's open time goes

`ConversationHostActivity` -> `BridgeIdentityFlow.resolve` used to wait for the whole store and only
then ask the server. The two have nothing to do with each other, so the wait now runs on its own
thread and is collected in the branches that actually read the store (`NotLinked`, `Linked`); the
round trip and the database open overlap instead of queueing.

`StoreInit` does its work in one thread, in this order, and each step has a `Trace` mark:
`store.init`, `blob.init`, `emoji.warm`, `jobs.begin`. The diagnostics export says which step costs
the seconds on a given phone - read that before changing the order.
