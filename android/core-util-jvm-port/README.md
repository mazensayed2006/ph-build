# core-util-jvm-port — their `core/util-jvm` module, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), module `core/util-jvm`, package
`org/signal/core/util/`. Their main source set is 85 files and 7,552 lines. This branch carries 64
of those files, 3,831 lines. The other 21 are already in this tree and are not duplicated; they are
named below with the path that already provides each one. Nothing here is drawn, rewritten or
approximated: every file is byte-identical to their source.

The same module also carries `org/signal/core/models`: 18 files, 982 lines. This branch carries 16
of those, 947 lines, as stage 2 below; the other 2 are already in this tree.

## Stage 1: their `core/util` package, what is here

| area | files | lines |
| --- | --- | --- |
| package root, 38 files: `Bitmask`, `BucketingUtil`, `ByteArrayExtensions`, `ByteArrayUtil`, `CloseableExtensions`, `CryptoUtil`, `DelimiterUtil`, `DurationExtensions`, `E164Util`, `EllapsedTimeFormatter`, `EnumUtils`, `ExpiringProfileCredentialUtil`, `FloatExtensions`, `Hex`, `IOFunction`, `InputStreamExtensions`, `IntExtensions`, `KbsData`, `Linkifier`, `LongExtensions`, `OptionalExtensions`, `OutputStreamExtensions`, `PinHashUtil`, `PinString`, `ProtoExtensions`, `RandomUtil`, `ResettableLazy`, `SemanticVersion`, `ShortCodeUtil`, `SleepTimer`, `StreamUtil`, `StringExtensions`, `Uint64RangeException`, `Uint64Util`, `UptimeSleepTimer`, `UsernameUtil`, `UuidExtensions`, `WireProtoJson` | 38 | 2,596 |
| `concurrent/` (`FilteredExecutor`, `JvmRxExtensions`, `SerialExecutor`, `SignalDispatchers`) | 4 | 142 |
| `crypto/` (`DeviceNameCipher`, `HmacSIV`, `InvalidCiphertextException`) | 3 | 186 |
| `groups/` (their nine group-change exceptions: `GroupAlreadyExists`, `GroupChangeBusy`, `GroupChange`, `GroupChangeFailed`, `GroupDoesNotExist`, `GroupInsufficientRights`, `GroupJoinAlreadyAMember`, `GroupNotAMember`, `MembershipNotSuitableForV2`) | 9 | 47 |
| `logging/` (`Scrubber`) | 1 | 287 |
| `stream/` (`Crc32OutputStream`, `LimitedInputStream`, `MacInputStream`, `MacOutputStream`, `NonClosingOutputStream`, `NullOutputStream`, `TailerInputStream`, `TrimmingInputStream`) | 8 | 543 |
| `test/` (`TestUtils`) | 1 | 30 |
| **total** | **64** | **3,831** |

The six classes `core-util-port` reported as its blockers are all here: `IOFunction` (15 lines),
`StreamUtil` (124), `StringExtensions` (129, which carries the `censor` extension), `Linkifier`
(401), `logging/Scrubber` (287) and `stream/LimitedInputStream` (158). The files that import them
today are `ExceptionUtil.java`, `LinkifierSpannableExtensions.kt`, `contentproviders/BlobProvider.java`
and `crypto/ClassicDecryptingPartInputStream.java` in `../core-util-port`.

## The 21 files already in this tree, not duplicated

| their file | already provided by |
| --- | --- |
| `Base64.kt` | `android/editor-port/org/signal/core/util/Base64.kt` |
| `Base64Tools.java` | `android/editor-port/org/signal/core/util/Base64Tools.java` |
| `BidiUtil.kt` | `android/editor-port/org/signal/core/util/BidiUtil.kt` |
| `ByteExtensions.kt` | `android/editor-port/org/signal/core/util/ByteExtensions.kt` |
| `ByteUnit.java` | `android/editor-port/org/signal/core/util/ByteUnit.java` |
| `DoubleExtensions.kt` | `android/editor-port/org/signal/core/util/DoubleExtensions.kt` |
| `FlowExtensions.kt` | `android/editor-port/org/signal/core/util/FlowExtensions.kt` |
| `JavaTimeExtensions.kt` | `android/editor-port/org/signal/core/util/JavaTimeExtensions.kt` |
| `LRUCache.java` | `android/editor-port/org/signal/core/util/LRUCache.java` |
| `NoExternalStorageException.java` | `android/editor-port/org/signal/core/util/NoExternalStorageException.java` |
| `Serializer.kt` | `android/store-port-next/org/signal/core/util/Serializer.kt` |
| `SetUtil.java` | `android/editor-port/org/signal/core/util/SetUtil.java` |
| `Stopwatch.kt` | `android/editor-port/org/signal/core/util/Stopwatch.kt` |
| `UuidUtil.kt` | `android/store-port-next/org/signal/core/util/UuidUtil.kt` |
| `concurrent/ListenableFuture.java` | `android/editor-port/org/signal/core/util/concurrent/ListenableFuture.java` |
| `concurrent/SettableFuture.java` | `android/editor-port/org/signal/core/util/concurrent/SettableFuture.java` |
| `logging/CompoundLogger.kt` | `android/editor-port/org/signal/core/util/logging/CompoundLogger.kt` |
| `logging/Log.kt` | `android/editor-port/org/signal/core/util/logging/Log.kt` |
| `logging/LoggingExtensions.kt` | `android/editor-port/org/signal/core/util/logging/LoggingExtensions.kt` |
| `logging/NoopLogger.kt` | `android/editor-port/org/signal/core/util/logging/NoopLogger.kt` |
| `stream/NonClosingInputStream.kt` | `android/editor-port/org/signal/core/util/stream/NonClosingInputStream.kt` |

All 21 compile today: `editor-port` and `store-port-next` are both in the app's `java.srcDirs` /
`kotlin.srcDirs`. No other branch of this repo carries any of the 64 files added here, so nothing
is duplicated against `port/core-util`, `port/bubbles` or the other port branches either.

## Edits inside their files

None. All 64 files are byte-identical to `c05596c`, copyright headers included, as every earlier
port in this tree keeps them. Every `package` line already matches the directory its file sits in
(`org.signal.core.util`, and `concurrent`, `crypto`, `groups`, `logging`, `stream`, `test` under
it), and the files refer to each other by the package name this tree keeps, so no package or import
path needed rewriting. No file here refers to `R`, to a resource, or to `BuildConfig`.

## Brand

No user-facing string in these 64 files names their brand, and no resource name is involved, so the
brand rule needed nothing changed. Three brand-bearing literals stay exactly as theirs because
renaming them would change behaviour:

- `UsernameUtil.kt`: `BASE_URL_SCHEMELESS = "signal.me/#eu/"` and the `BASE_URL` built from it. Both
  are unused at `c05596c` — nothing in the file builds or shows a username link — so no user ever
  sees this string. Pointing it at a domain of ours would invent a username-link destination this
  app does not have.
- `logging/Scrubber.kt`: the `(__signal_group__v2__!)` group-id marker and the `signal.org` host
  check. These are wire-format and redaction patterns; changing either would stop the redactor
  matching what it exists to redact.
- The copyright headers on every file.

Non-visible brand names that are left as theirs, the same way the earlier ports left theirs: the
object name `SignalDispatchers`, and the log tags and thread names inside `logging/Scrubber.kt`.

## Stage 2: their `models` package, same module

`org/signal/core/models` at `c05596c`: 18 files, 982 lines. 16 are here, 947 lines; 2 were already
in this tree.

| area | files | lines |
| --- | --- | --- |
| package root (`AccountEntropyPool`, `MasterKey`, `ProtocolAddressExtensions`, `ServiceId`) | 4 | 489 |
| `backup/` (`BackupId`, `BackupKey`, `MediaId`, `MediaName`, `MediaRootBackupKey`, `MessageBackupKey`) | 6 | 284 |
| `calls/` (`CallDataMode`) | 1 | 26 |
| `storage/` (`KeepMessagesDuration`) | 1 | 24 |
| `storageservice/` (`StorageCipherKey`, `StorageItemKey`, `StorageKey`, `StorageManifestKey`) | 4 | 124 |
| **total** | **16** | **947** |

Already in this tree, byte-identical to theirs, so not duplicated:

| their file | already provided by |
| --- | --- |
| `database/DatabaseId.kt` | `android/viewer-port/org/signal/core/models/database/DatabaseId.kt` |
| `media/SentMediaQuality.kt` | `android/editor-port/appsrc/org/signal/core/models/media/SentMediaQuality.kt` |

No edits: all 16 are byte-identical to `c05596c`, every package line matches its directory, and no
file uses `R`, a resource, `BuildConfig` or a user-facing string. Nothing in this package names
their brand.

`MasterKey` is the class `KbsData.kt` and `PinHashUtil.kt` in stage 1 import, so those two resolve
now. `MasterKey` itself imports `org.signal.core.util.Base64`, `CryptoUtil` and `Hex` plus
`storageservice.StorageKey`; `ServiceId` imports `org.signal.core.util.UuidUtil` and
`org.signal.core.util.logging.Log` and `okio`; `AccountEntropyPool`, `BackupKey`,
`MediaRootBackupKey` and `MessageBackupKey` refer to each other inside this package. Everything
except `org.signal.libsignal` resolves in this tree.

## What it needs that is not here

### Their `DeviceName` wire schema
`crypto/DeviceNameCipher.kt` constructs and parses their protobuf message `DeviceName`, generated
from `core/util-jvm/src/main/protowire/DeviceName.proto` (`java_package org.signal.core.util.crypto`).
The app's `wire { sourcePath { ... } }` block names six proto directories and not this one, so the
generated class does not exist yet and this file does not compile without it.

### libsignal-client
29 imports in 11 files come from `org.signal.libsignal` — `protocol`, `svr2`, `zkgroup` and
`messagebackup`. Stage 1: `crypto/DeviceNameCipher`, `Uint64Util`, `PinHashUtil`, `KbsData`,
`UsernameUtil`, `ExpiringProfileCredentialUtil`. Stage 2: `ProtocolAddressExtensions`, `ServiceId`,
`backup/BackupKey`, `backup/MediaRootBackupKey`, `backup/MessageBackupKey`. No dependency in
`android/app/build.gradle` provides it today; other ported packages already import it too, so it is
a tree-wide gap, not this package's.

### Libraries the ported files import
`com.squareup.wire` (9 imports in 2 files; the app already applies the wire plugin),
`com.google.i18n.phonenumbers` (8 in 2; `libphonenumber:8.13.55` is declared), `okio` (6 in 4;
`okio:3.17.0` declared), `kotlinx.serialization.json` (6 in 1; `kotlinx-serialization-json:1.9.0`
declared), `kotlinx.coroutines` (2 in 1; `kotlinx-coroutines-android:1.10.2` declared),
`io.reactivex.rxjava3` (1 in 1; `rxjava:3.1.10` declared), `org.jetbrains.annotations` (7 in 6;
ships with Kotlin). Everything else is the JDK, `javax.crypto`, and the Kotlin standard library.

### Inside this package
Nothing: every `org.signal.core.util` import in the 64 files resolves either in this directory or in
one of the 21 files already in the tree. `logging.Log` is the only cross-package one, and it is the
`editor-port` copy.

## Deployer

- Add `../core-util-jvm-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`.
- Nothing else in this package needs wiring: no resources, no `R`, no `BuildConfig`, no staged
  duplicate to delete.

## Not ported, and why

- Their module's `build.gradle.kts` and `.gitignore`: build files of their module, not source. This
  tree builds one app module.
- `src/main/protowire/DeviceName.proto`: needed by `crypto/DeviceNameCipher.kt`, but adding it means
  a `srcDir` line in `android/app/build.gradle`, which is outside this package. Reported above
  rather than done.
- The 29 files under `src/test/`: their unit tests (`LinkifierTest`, `ScrubberTest`,
  `LimitedInputStreamTest`, `E164UtilTest`, `UsernameUtilTest` and the rest). Tests are outside the
  85-file scope of this port and this tree has no test source set wired.

## Compilation

This sandbox has no Android SDK and no Gradle toolchain, so the package was not compiled. What was
checked: all 80 files are byte-identical to their source by SHA-256; every `package` line matches
the directory the file sits in; no file references `R`, a resource or `BuildConfig`; no file name
collides with a class already in this tree; and every import is accounted for above as either the
JDK/Kotlin, a declared library, this package, or one of the gaps named in this README.
