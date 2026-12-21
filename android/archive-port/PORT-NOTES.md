# archive-port — their backup and archive layer, ported verbatim

Source: `signalapp/Signal-Android` at `c05596c` (8.40.2),
`lib/archive/src/main/java/org/signal/archive/`.
**14 Kotlin files, 1,013 lines**, copied byte for byte. `diff -r` against the tarball at that commit
reports no difference, in content or in file set.

The module's own source at that commit is exactly these 14 files. It has no test source set, no
resources, no manifest and no assets, so there is nothing else in it to measure.

| package | files | lines |
|---|---|---|
| `org.signal.archive` | 2 | 69 |
| `org.signal.archive.local` | 2 | 78 |
| `org.signal.archive.stream` | 10 | 866 |
| **total** | **14** | **1,013** |

### Every file that is here

| file | lines |
|---|---|
| `LocalBackupMetadata.kt` | 16 |
| `LocalBackupRestoreProgress.kt` | 53 |
| `local/ArchivedFilesReader.kt` | 50 |
| `local/ArchivedFilesWriter.kt` | 28 |
| `stream/BackupExportWriter.kt` | 14 |
| `stream/BackupFrameEmitter.kt` | 15 |
| `stream/BackupImportReader.kt` | 15 |
| `stream/BackupImportStream.kt` | 12 |
| `stream/EncryptedBackupReader.kt` | 276 |
| `stream/EncryptedBackupWriter.kt` | 198 |
| `stream/JsonBackupWriter.kt` | 32 |
| `stream/PaddedGzipOutputStream.kt` | 191 |
| `stream/PlainTextBackupReader.kt` | 75 |
| `stream/PlainTextBackupWriter.kt` | 38 |

## Where it sits

`android/archive-port/org/signal/archive/`, their own package path, following the rule in
`android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is
**not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this
directory is touched.

## The protos: already carried, nothing added here

The module's `src/main/protowire/` holds three schemas, 1,570 lines in total: `Backup.proto` (1,529),
`BackupDebugInfo.proto` (17), `LocalArchive.proto` (24). **All three are already in
`android/protowire/archive/` and are byte-identical to `c05596c`.** This port adds no copy of them.

Their generated classes are what the readers and writers decode with, and our build already
produces them: `app/build.gradle` runs wire 6.4.5 with `javaInterop = true` and lists
`../protowire/archive` in its `sourcePath`, which is where the `BackupInfo.ADAPTER`,
`Frame.ADAPTER` and `FilesFrame.ADAPTER` calls come from. `Backup.proto` declares
`java_package = "org.signal.archive.proto"` and `LocalArchive.proto` declares
`java_package = "org.signal.archive.local.proto"`, so the imports resolve as written.

## Declared edits

**None.** No package path is rewritten, no import is changed, no file is trimmed. The package keeps
its own name, the way every port in this tree does. Nothing inside it refers to
`org.thoughtcrime.securesms`, reads a resource through `R`, takes a `Context`, or imports anything
from `android.*` beyond `androidx.annotation.VisibleForTesting`.

## Brand check

No user-facing string exists in the package, so nothing of their brand survives in one. The only
literals in all 14 files are the JCA algorithm names (`AES`, `AES/CBC/PKCS5Padding`, `HmacSHA256`),
`SBACKUP` (the magic number at the head of an encrypted backup file), and six internal exception
messages that describe a malformed stream: a bad forward secrecy metadata length, `Invalid MAC!`,
an over-long header, an over-long frame, exhausted frame-read attempts, and a frame decode failure.
All are theirs and all stay as they are. The copyright and SPDX headers in each file are kept.

## Not ported, on purpose

- `lib/archive/build.gradle.kts` (the `signal-library` plugin, the wire block, and its two
  dependencies). Build configuration, not source. Our app already generates these same protos, and
  the dependencies it asks for are listed below as what the deployer has to add.
- There is no `src/test` or `src/testFixtures` in the module at this commit, so no test is left out.

## What it needs, and what of that we already have

Nothing in this directory compiles yet. Every missing piece is outside it, so it is reported here
rather than added.

| what it imports | where theirs defines it | in our tree? |
|---|---|---|
| `org.signal.core.util.readVarInt32`, `readNBytesOrThrow`, `readFully`, `skipNBytesOrThrow` | `core/util-jvm/.../util/InputStreamExtensions.kt` | no |
| `org.signal.core.util.writeVarInt32`, `writeZeros` | `core/util-jvm/.../util/OutputStreamExtensions.kt` | no |
| `org.signal.core.util.toJson` | `core/util-jvm/.../util/WireProtoJson.kt` | no |
| `org.signal.core.util.stream.MacInputStream`, `MacOutputStream`, `LimitedInputStream` | `core/util-jvm/.../util/stream/` | no |
| `org.signal.core.util.Util` | `core/util/.../util/Util.java` | yes, `android/editor-port/.../util/Util.java` (`getSecretBytes`) |
| `org.signal.core.util.logging.Log` | `core/util-jvm/.../util/logging/Log.kt` | yes, `android/editor-port/.../logging/Log.kt` |
| `org.signal.core.models.AccountEntropyPool`, `org.signal.core.models.ServiceId.ACI`, `org.signal.core.models.backup.BackupId`, `org.signal.core.models.backup.MessageBackupKey` | `core/util-jvm/.../models/` | no |
| `org.signal.libsignal.protocol.IdentityKeyPair`, `zkgroup.profiles.ProfileKey`, `messagebackup.BackupForwardSecrecyToken`, `messagebackup.MessageBackupSizing` | the `org.signal:libsignal-android` artifact | no, not declared in `app/build.gradle` |
| `com.google.common.io.CountingInputStream` | guava | no, not declared in `app/build.gradle` |
| `androidx.annotation.VisibleForTesting` | androidx | yes |

The five rows marked no for `core/util-jvm` are all the same gap, and it is already closed on a
branch: **`port/core-util-jvm`** carries `android/core-util-jvm-port/`, and every one of those files
is there (InputStreamExtensions, OutputStreamExtensions, WireProtoJson, stream/MacInputStream,
stream/MacOutputStream, stream/LimitedInputStream, models/AccountEntropyPool, models/ServiceId,
models/backup/BackupId, models/backup/MessageBackupKey). It is not in main yet, so this package
still does not compile against main today. What is parked in main as `core-util-port` is their
`core/util` Android module only, which is why the `Util` and `Log` rows are already satisfied.

Two files carry the weight: `EncryptedBackupReader.kt`
and `EncryptedBackupWriter.kt` between them import all of the util extensions, all three stream
helpers, `Util`, `AccountEntropyPool`, `ServiceId.ACI`, `BackupId`, `MessageBackupKey` and both
messagebackup classes. The three plain files (`LocalBackupMetadata`, `BackupExportWriter`,
`BackupFrameEmitter`) need only the generated protos.

## Deployer

- Add `../archive-port` to `java.srcDirs` and `kotlin.srcDirs` in `app/build.gradle`, in the same
  commit that lands `../core-util-jvm-port` (branch `port/core-util-jvm`), never before.
- Add `implementation 'com.google.guava:guava:33.6.0-android'` (their `google-guava-android` pin
  in `libs.versions.toml` at `c05596c`) and `implementation 'org.signal:libsignal-android:0.109.2'`
  (their `libsignal-android` pin, `version.ref = "libsignal-client"`). libsignal is not on Maven
  Central and needs their repository in `settings.gradle`, as
  `android/signal-service-port/PORT-NOTES.md` already records for the same artifact.
- The wire block needs nothing: `../protowire/archive` is already in it.
- Kotlin: the package uses `fun interface`, `sealed interface` and `data object`, so it needs the
  same Kotlin level the rest of the tree already compiles at.
