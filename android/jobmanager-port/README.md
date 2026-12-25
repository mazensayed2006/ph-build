# Their `jobmanager` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their
`org.thoughtcrime.securesms.jobmanager` package: **65 of its 65 files, 5,450 of its 5,450 lines**.
Nothing here is drawn, rewritten or approximated.

## Where it sits

`android/jobmanager-port/org/thoughtcrime/securesms/jobmanager/`, their own package path, following
the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/`
directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles.
No file outside this directory is touched.

This is the package `android/jobs-port` stands on: 203 of its 207 files import it, and its README
names it as the largest single thing that port needs. `jobs-port` is in `main` now; this directory
is the other half of that pair.

## What it is

Their job runner. `JobManager` and its `Configuration`, `Job` and `Job.Parameters`, `JsonJobData`,
`JobController`, `JobRunner`, `JobTracker`, `JobInstantiator`, `JobUpdater`, `JobLogger`,
`JobMigrator` and the migration list. The schedulers: `InAppScheduler`, `CompositeScheduler`,
`JobSchedulerScheduler` with its `SystemService`, `AlarmManagerScheduler` with its `RetryReceiver`,
`KeepAliveService` and `BootReceiver`. The constraint system: `Constraint`, `ConstraintObserver`,
`ConstraintInstantiator`, `ExecutorFactory`, and the 28 constraints and observers in `impl/`. The
storage interfaces in `persistence/`: `JobStorage`, `JobSpec`, `FullSpec`, `ConstraintSpec`,
`DependencySpec`. And the eight job migrations in `migrations/`.

## The files

| area | files | lines |
| --- | --- | --- |
| the package root (JobManager, Job, the schedulers, the runner) | 24 | 3,684 |
| `impl/` (the constraints and their observers) | 28 | 1,210 |
| `migrations/` | 8 | 358 |
| `persistence/` | 5 | 199 |
| **total** | **65** | **5,450** |

### Every file that is here

| file | lines |
| --- | --- |
| `AlarmManagerScheduler.java` | 67 |
| `BootReceiver.java` | 17 |
| `CompositeScheduler.java` | 22 |
| `Constraint.java` | 30 |
| `ConstraintInstantiator.java` | 23 |
| `ConstraintObserver.java` | 12 |
| `CoroutineJob.kt` | 61 |
| `ExecutorFactory.java` | 9 |
| `impl/AutoDownloadEmojiConstraint.java` | 84 |
| `impl/BackoffUtil.java` | 25 |
| `impl/BackupMessagesConstraint.kt` | 43 |
| `impl/BackupMessagesConstraintObserver.kt` | 27 |
| `impl/BatteryNotLowConstraint.kt` | 39 |
| `impl/ChangeNumberConstraint.kt` | 27 |
| `impl/ChangeNumberConstraintObserver.kt` | 25 |
| `impl/ChargingAndBatteryIsNotLowConstraintObserver.java` | 85 |
| `impl/ChargingConstraint.java` | 48 |
| `impl/DataRestoreConstraint.kt` | 35 |
| `impl/DataRestoreConstraintObserver.kt` | 27 |
| `impl/DecryptionsDrainedConstraint.java` | 44 |
| `impl/DecryptionsDrainedConstraintObserver.java` | 23 |
| `impl/DefaultExecutorFactory.java` | 23 |
| `impl/DeletionNotAwaitingMediaDownloadConstraint.kt` | 50 |
| `impl/DiskSpaceNotLowConstraint.kt` | 51 |
| `impl/FactoryJobPredicate.java` | 24 |
| `impl/NetworkConstraint.java` | 64 |
| `impl/NetworkConstraintObserver.java` | 38 |
| `impl/NoRemoteArchiveGarbageCollectionPendingConstraint.kt` | 61 |
| `impl/NotInCallConstraint.java` | 43 |
| `impl/NotInCallConstraintObserver.java` | 25 |
| `impl/RegisteredConstraint.kt` | 47 |
| `impl/RestoreAttachmentConstraint.kt` | 43 |
| `impl/RestoreAttachmentConstraintObserver.kt` | 28 |
| `impl/SealedSenderConstraint.kt` | 91 |
| `impl/StickersNotDownloadingConstraint.kt` | 49 |
| `impl/WifiConstraint.kt` | 40 |
| `InAppScheduler.java` | 50 |
| `Job.java` | 600 |
| `JobController.java` | 761 |
| `JobInstantiator.java` | 31 |
| `JobLogger.kt` | 24 |
| `JobManager.java` | 806 |
| `JobManagerExtensions.kt` | 74 |
| `JobMigration.kt` | 68 |
| `JobMigrator.java` | 83 |
| `JobRunner.java` | 161 |
| `JobSchedulerScheduler.java` | 93 |
| `JobTracker.java` | 171 |
| `JobUpdater.java` | 16 |
| `JsonJobData.java` | 471 |
| `KeepAliveService.java` | 25 |
| `migrations/DeprecatedJobMigration.kt` | 15 |
| `migrations/DonationReceiptRedemptionJobMigration.kt` | 19 |
| `migrations/GroupCallPeekJobDataMigration.kt` | 40 |
| `migrations/PushDecryptMessageJobEnvelopeMigration.java` | 24 |
| `migrations/PushProcessMessageJobMigration.kt` | 97 |
| `migrations/RetrieveProfileJobMigration.java` | 42 |
| `migrations/SenderKeyDistributionSendJobRecipientMigration.java` | 67 |
| `migrations/SendReadReceiptsJobMigration.java` | 54 |
| `persistence/ConstraintSpec.kt` | 11 |
| `persistence/DependencySpec.kt` | 13 |
| `persistence/FullSpec.kt` | 10 |
| `persistence/JobSpec.kt` | 83 |
| `persistence/JobStorage.kt` | 82 |
| `Scheduler.java` | 9 |

`impl/FactoryJobPredicate.java` carries no trailing newline in their tree and is kept that way, which
is why a per-file count sums to 5,451 while `wc -l` says 5,450.

## Declared edits

One line in one file. Every other file in this directory is byte identical to their source,
copyright headers included, as every earlier port here keeps them.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `AlarmManagerScheduler.java` | 14 | `import org.thoughtcrime.securesms.BuildConfig;` | `import com.devicehealth.app.BuildConfig;` |

That is the app name. `AlarmManagerScheduler.java:53` is the only place in the package that reads the
app's own build config (`BuildConfig.APPLICATION_ID`), and this app has one `BuildConfig`, at
`com.devicehealth.app`. Nothing else needed an edit: the package has no `R`, no resource reference,
no `getString`, no notification and no drawable in its 65 files, so there is no `RESOURCES.md` next
to this file.

## Brand

Nothing user-facing. The package has no strings, no resources and no screens, so the rule has
nothing to reach.

Their brand survives only in internal names, the same call `database-port`, `dependencies-port` and
`jobs-port` made: `SignalStore`, `SignalDatabase`, `SignalExecutors`, the `signal-JobManager` thread
name (`JobManager.java:65`), the `Instr: org.thoughtcrime.securesms.testing.SignalTestRunner` thread
check beside it (`JobManager.java:66`), and the copyright headers.

## What it resolves against today

378 import lines in the 65 files, 132 distinct classes.

| where it lands | classes | import lines |
| --- | --- | --- |
| platform (android, androidx, java, javax, kotlin, kotlinx) | 75 | 229 |
| inside this package | 13 | 57 |
| their code already somewhere in this tree | 34 | 82 |
| generated from a proto already in this tree | 5 | 5 |
| third party libraries | 2 | 2 |
| this app's generated `BuildConfig` | 1 | 1 |
| their code that is not in this tree yet | 2 | 2 |

The 34 that resolve in the tree: `Log` (18 lines), `AppDependencies` (10), `SignalStore` (9),
`MinimalJobSpec` (5), `ThreadUtil` (3), `NetworkUtil` (3), `Base64`, `Debouncer`, `SignalExecutors`,
`EventBus`, `WebRtcViewModel`, `FailingJob` (2 each), and one line each from `ServiceId`,
`RecipientId`, `DiskUtil`, `JsonUtils`, `LRUCache`, `PendingIntentFlags`, `Util`, `FilteredExecutor`,
`mebiBytes`, `ThreadMode`, `DeletionState`, `GroupTable`, `MessageTable`, `SignalDatabase`,
`GroupRecord`, `GroupId`, `PushProcessMessageErrorJob`, `RotateCertificateJob`, `StickerDownloadJob`,
`StickerPackDownloadJob`, `MessageState`, `WakeLockUtil`.

The 5 generated ones come from protos this tree already carries:
`org.thoughtcrime.securesms.jobs.protos.GroupCallPeekJobData` from `android/protowire/app/JobData.proto`,
`org.whispersystems.signalservice.api.crypto.protos.EnvelopeMetadata` and `CompleteMessage` from
`android/protowire/libsignal-service/MessageProcessing.proto`,
`org.whispersystems.signalservice.internal.push.Envelope` from `SignalService.proto`, and
`org.whispersystems.signalservice.internal.serialize.protos.SignalServiceContentProto` from
`InternalSerialization.proto`.

## What is still missing

Two imports, one line each:

| class | where it lives |
| --- | --- |
| `org.signal.libsignal.metadata.certificate.SenderCertificate` | libsignal-client, a dependency jar, not source in this tree |
| `org.signal.remoteconfig.RemoteConfig` | their `core/remoteconfig` module, not ported; `jobs-port`'s `RemoteConfigRefreshJob` imports it too |

### The gap that is not an import

`SignalStore` resolves to `android/editor-port/appsrc/org/thoughtcrime/securesms/keyvalue/SignalStore.kt`,
our editor HUD's stand-in and the only `SignalStore` object in the tree: it answers `imageEditor` and
nothing else. This package reads six other accessors from it, in 18 call sites across `JobManager`
and eight of the constraints:

| accessor | members this package reads |
| --- | --- |
| `account` | `isRegistered`, `aci` |
| `backup` | `areBackupsEnabled`, `backsUpMedia`, `restoreWithCellular`, `backupWithCellular`, `remoteStorageGarbageCollectionPending`, `deletionState` |
| `certificate` | `getUnidentifiedAccessCertificate(certificateType)` |
| `misc` | `setJobManagerVersion()`, `lastKnownServerTimeOffset`, `isChangeNumberLocked` |
| `settings` | `getWifiMediaDownloadAllowed()`, `getMobileMediaDownloadAllowed()`, `getRoamingMediaDownloadAllowed()` |
| `phoneNumberPrivacy` | `requiredCertificateTypes` |

This is not a gap this port opens. 494 files in this tree import `keyvalue.SignalStore`, and
`bubble-port` carries only four of its value classes (`AccountValues`, `BackupValues`,
`SettingsValues`, `StorySend`), not the store itself. Whoever closes it owns a decision, not a copy:
either their real `SignalStore` arrives with the key-value layer, or a stand-in is written for
exactly these members.

## Duplicates

**52 of these 65 files already exist in `main`, byte for byte, inside
`android/bubble-port/org/thoughtcrime/securesms/jobmanager/`.** The bubble port pulled the jobmanager
closure in and its README never mentions it. 50 of the 52 are identical to this port; two are not:

| file | what differs |
| --- | --- |
| `JobManager.java` | `bubble-port`'s copy is 19 lines shorter: it has no `addFactoryEmptyListener` and no `FactoryEmptyListener` interface, both of which 8.40.2 has (`JobManager.java:146-160` and `:551-553` here). This copy is the complete one. |
| `JobTracker.java` | `bubble-port` marks one method `@AnyThread`; 8.40.2 marks it `@WorkerThread`, and imports that annotation instead (`JobTracker.java:3` and `:115`). |

The other 13 files are only here: `AlarmManagerScheduler`, `BootReceiver`, `CompositeScheduler`,
`ConstraintInstantiator`, `InAppScheduler`, `JobController`, `JobInstantiator`,
`JobManagerExtensions`, `JobRunner`, `JobSchedulerScheduler`, `JobUpdater`, `KeepAliveService`,
`Scheduler`.

Nothing to do about it in this branch: `bubble-port` is outside this port's package and not in
`srcDirs`. At wiring, delete `android/bubble-port/org/thoughtcrime/securesms/jobmanager/` and keep
this directory, or the two copies collide as duplicate classes the day `bubble-port` is wired.

No file here has a byte-identical copy anywhere else in the tree.

One filename collision, not a duplicate: our `android/java/com/devicehealth/app/BootReceiver.java`
puts the monitoring service back after a reboot. Theirs is
`org.thoughtcrime.securesms.jobmanager.BootReceiver`, a different class in a different package that
logs one line and returns. Both can live in the APK, and both can be registered for `BOOT_COMPLETED`,
but the deployer is adding a second boot receiver and should know it.

## Manifest and resources the deployer must add

From their `app/src/main/AndroidManifest.xml` at `c05596c` (lines 1399-1414 and 1607-1614):

```xml
<service
    android:name="org.thoughtcrime.securesms.jobmanager.JobSchedulerScheduler$SystemService"
    android:enabled="@bool/enable_job_service"
    android:exported="false"
    android:permission="android.permission.BIND_JOB_SERVICE"
    tools:targetApi="26" />

<service
    android:name="org.thoughtcrime.securesms.jobmanager.KeepAliveService"
    android:enabled="@bool/enable_alarm_manager"
    android:exported="false" />

<receiver
    android:name="org.thoughtcrime.securesms.jobmanager.AlarmManagerScheduler$RetryReceiver"
    android:enabled="@bool/enable_alarm_manager"
    android:exported="false" />

<receiver
    android:name="org.thoughtcrime.securesms.jobmanager.BootReceiver"
    android:enabled="true"
    android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.BOOT_COMPLETED" />
    </intent-filter>
</receiver>
```

The two bools are theirs, in `res/values/values.xml` and `res/values-v26/values.xml`:

| bool | `values/` | `values-v26/` |
| --- | --- | --- |
| `enable_alarm_manager` | `true` | `false` |
| `enable_job_service` | `false` | `true` |

Our `minSdk` is 26, so only the `values-v26` pair can ever apply: `JobSchedulerScheduler` and
`BootReceiver` on, `AlarmManagerScheduler` and `KeepAliveService` off. Those last two are their
pre-API-26 path and are dead code in this app; the deployer can leave them disabled rather than
adding a second bool.

## Deployer steps

1. Add `../jobmanager-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in
   the same step as its dependency set, per the wiring order in `MERGE-NOTES.md`. It has to come
   before `../jobs-port`: nothing in that package compiles without this one.
2. Add the four components above to `android/AndroidManifest.xml`.
3. Add the two bools, or skip them and hard-code `android:enabled="true"` on `SystemService` and
   `BootReceiver` and `android:enabled="false"` on the two pre-26 components.
4. Delete `android/bubble-port/org/thoughtcrime/securesms/jobmanager/` in the same commit, so the
   package exists once.

## It does not compile in this tree yet

It is this layer without the layers it stands on, so it cannot compile. That is why it sits outside
the source sets, the rule this repo already follows for every ported package. Everything in their
package is here: all 65 files, none left out, no behaviour written or approximated.
