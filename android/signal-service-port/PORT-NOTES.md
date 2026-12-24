# signal-service-port — their `libsignal-service`, ported verbatim

Source: `signalapp/Signal-Android` at `c05596c` (8.40.2),
`lib/libsignal-service/src/main/java/org/whispersystems/signalservice/`.
367 files (209 Kotlin, 158 Java), 29,092 lines, copied byte for byte.

| package | files | lines |
|---|---|---|
| `api` | 18 | 4291 |
| `api/account` | 6 | 447 |
| `api/archive` | 5 | 86 |
| `api/cds` | 1 | 188 |
| `api/crypto` | 25 | 2405 |
| `api/donations` | 11 | 554 |
| `api/groupsv2` | 26 | 3909 |
| `api/keys` | 2 | 465 |
| `api/link` | 5 | 107 |
| `api/message` | 2 | 114 |
| `api/messages` | 20 | 2224 |
| `api/messages/calls` | 9 | 487 |
| `api/messages/multidevice` | 20 | 1403 |
| `api/messages/shared` | 1 | 606 |
| `api/payments` | 8 | 550 |
| `api/profiles` | 4 | 171 |
| `api/provisioning` | 3 | 323 |
| `api/push` | 6 | 293 |
| `api/push/exceptions` | 41 | 567 |
| `api/registration` | 2 | 186 |
| `api/services` | 2 | 645 |
| `api/storage` | 26 | 1140 |
| `api/subscriptions` | 7 | 382 |
| `api/svr` | 6 | 936 |
| `api/util` | 7 | 307 |
| `api/websocket` | 5 | 700 |
| `internal` | 3 | 274 |
| `internal/crypto` | 4 | 173 |
| `internal/push` | 55 | 2877 |
| `internal/push/exceptions` | 15 | 263 |
| `internal/push/http` | 11 | 472 |
| `internal/util` | 4 | 420 |
| `internal/websocket` | 7 | 1127 |
| **total** | **367** | **29,092** |

## Declared edits
None. No package or import rewrite: the package keeps its own name, the way every port in this tree
does, and nothing inside it refers to `org.thoughtcrime.securesms`. There is no `R` reference, no
resource, no manifest entry and no `android.*` import at all: upstream this module is plain JVM, so it
asks our app for nothing but the dependencies below.

## Brand check
Nothing user-facing survives, because there is nothing user-facing in the package. The only
brand-bearing literals are the wire-protocol header names the server requires (`X-Signal-Agent`,
`X-Signal-Timestamp`, `X-Signal-Forbidden-Reason`, `X-Signal-ZK-Auth`, `X-Signal-ZK-Auth-Signature`),
the copyright and SPDX header in each file, and two internal exception messages that name their own
class (`LibSignalChatConnection.state ...`). All left as theirs.

## Not ported, on purpose
- `org.signal:libsignal-client` 0.109.2 — their crypto primitives are a published artifact, not
  source. This package's 131 distinct `org.signal.libsignal.*` imports resolve from it.
- `src/main/java/com/squareup/wire/internal/CountNonDefault.kt` — their vendored wire helper, outside
  `org.whispersystems.signalservice`; the wire runtime that generates our protos already has it.
- the module's `build.gradle.kts`, `lint.xml`, `src/test` and `src/testFixtures` — build files and
  tests, not source to port.

## Deployer
- Add `../signal-service-port` to `java.srcDirs` and `kotlin.srcDirs` in `app/build.gradle`.
- Their module's dependencies, at their pins (`gradle/libs.versions.toml` at c05596c):
  - `org.signal:libsignal-client:0.109.2`. Their module takes the JVM artifact; an Android app wants
    the same version as `org.signal:libsignal-android`, which is the AAR. Neither is on Maven Central,
    which stops at 0.86.5: both 0.109.2 artifacts are on their own repository,
    `https://build-artifacts.signal.org/libraries/maven/`, which their `settings.gradle.kts` adds for
    `org.signal.*`. Our `settings.gradle` has google() and mavenCentral() only.
  - `com.squareup.okhttp3:okhttp:5.3.2`, `com.squareup.okio:okio:3.17.0` (okio we have)
  - `com.fasterxml.jackson.core:jackson-databind:2.12.0` (we have), `jackson-module-kotlin:2.12.0`
  - `com.google.code.findbugs:jsr305:3.0.2`
  - `io.reactivex.rxjava3:rxjava:3.1.12` (we have 3.1.10), `io.reactivex.rxjava3:rxkotlin:3.0.1`
  - `org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0` and coroutines 1.10.2 (we have both)
  - `com.googlecode.libphonenumber:libphonenumber:9.0.43` — we are on 8.13.55
- Kotlin: their module compiles with `-Xjvm-default=all` and jvmTarget 21; our app is on Java 11
  compatibility. The flag changes the ABI of their Kotlin interfaces, so it has to be settled before
  this package is wired.
- Wire: their module generates its protos with `protoLibrary = true` and their own schema handler
  (`org.signal.wire.Factory`); our `wire { }` block sets neither. The 14 protos are already here at
  `protowire/libsignal-service`, byte for byte, but the API generated from them will not match the one
  this package was written against until that is decided.

## It does not compile in this tree yet
Of the 1,319 imports that point at their code (three of them the wire runtime), 278 distinct
(539 lines) point inside this package:
221 of those name a file here, and the other 57 are the 50 proto classes the build generates
(`internal.push`, `internal.sticker`, `internal.storage.protos`) plus 7 Kotlin top-level functions and
classes that live in a file of another name. The rest:
- 309 lines → `org.signal.libsignal.*` (131 distinct): the 0.109.2 artifact above.
- 193 lines → `org.signal.network.*` (28 distinct): their `core:network` — `NetworkResult`, and under
  it `config.SignalServiceConfiguration`, `SignalUrl`, `SignalCdnUrl`, `SignalSvr2Url`, `SignalProxy`,
  `TrustStore`, `crypto.SealedSenderAccess`, `rest`, `util`, `websocket`, `exceptions`.
- 163 lines → `org.signal.core.*` (47 distinct, 6 resolve): `core.models.ServiceId`, `MasterKey`,
  `AccountEntropyPool`, `BackupKey`, `MessageBackupKey`, `MediaRootBackupKey`, `StorageKey`,
  `StorageItemKey`, `StorageCipherKey`, and 29 `core.util` classes (`CryptoUtil`, `Hex`, `ByteSize`,
  `ProtoUtil`, `SignalDispatchers`, `SleepTimer`, `StreamUtil`, `Uint64Util`, `PinHashUtil`, ...).
- 99 lines → `org.signal.storageservice.storage.protos.*` (30 distinct): generated from `Groups`,
  `DecryptedGroups` and `CallQualitySurvey`, which are already in `protowire/libsignal-service`.
- 10 + 2 + 1 lines → `org.signal.svr2.proto`, `org.signal.registration.proto`,
  `org.signal.protos.resumableuploads`: generated from `SVR2`, `RegistrationProvisioning` and
  `ResumableUploads`, also already here.
- 3 lines → `com.squareup.wire.Message` and `FieldEncoding`: the wire runtime.

The package is the whole client layer on its own, but it stands on their `core:network`, their
`core:util` and `core:models`, and the crypto artifact. Until those land it does not compile, the same
way the dependencies port does not.
