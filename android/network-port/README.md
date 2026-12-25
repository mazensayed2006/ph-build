# Their network layer, ported: `lib/network`

Their module `lib/network` from Signal-Android `c05596c` (8.40.2, the snapshot `port/bubbles`,
`port/avatar`, `port/attachments` and `port/dependencies` pin), package `org.signal.network`:
43 Kotlin files, 9,936 lines. Nothing here is written, rewritten or approximated.

Every one of the 43 is byte-identical to their file, copyright headers included: each file's git
blob hash equals the blob hash in their tree at that commit. The same check was run over the
29 files of `core/network` in `../core-network-port`: 72 files together, 0 mismatches.

## The module, as theirs is laid out

| area | files | lines |
| --- | --- | --- |
| `api/` their REST endpoints and their serialized models: account, archive, attachments, calling, CDN, CDS, certificates, keys, link device, messages, payments, profile, provisioning, rate-limit challenge, registration, remote config, SVR-B, usernames, and the websocket extensions | 23 | 4,991 |
| `rest/` their REST client over OkHttp: `SignalRestClient` (629), `RequestSpec`, `RestResponse`, `DownloadResult`, `ErrorMapper`, `StreamingRequestBody` | 6 | 789 |
| `service/` their services on top of that client: `ArchiveService` (1,007), `GroupMessageService` (646), `IndividualMessageService` (630), `CdnService` (466), `ProfileServiceV2` (365), `StorageServiceService` (345), `MessageService`, `UsernameService`, `TwoFactorMethodService`, `ArchiveCacheStore`, `SentTranscripts`, `MessageSendDependencies`, `SendRequest` | 13 | 4,116 |
| `pin/` `PinValidityChecker` | 1 | 40 |

The heaviest single files: `RegistrationApiV2` (1,112), `AccountApiV2` (688), `ArchiveApiV2` (542),
`CdnApi` (473).

## The only edits inside their files

None. Their package path is theirs, their imports are theirs, and there was nothing to repoint at
our app: no `R.` reference, no `BuildConfig`, no resource, and not one `android.*` import in the
whole module. This package is plain JVM code.

## Their brand inside these files

The brand shows up only in identifiers, none of them user-facing:

- `SignalRestClient`, `SignalUrl`, `SignalProxy`, `SignalServiceConfiguration`, `SignalCdnUrl`,
  `SignalCdsiUrl`, `SignalStorageUrl`, `SignalSvr2Url`, `SignalWebSocketExtensions`,
  `SignalServiceAccountDataStore`: their class names, imported by name across their tree.
- `LibSignalNetworkExtensions` as the JVM name and the log tag, `SignalRestClient` in a log line.
- `X-Signal-Agent`, the header name at `rest/SignalRestClient.kt:472`, whose value comes in from
  the caller.
- Two exception messages that say Signal: `rest/SignalRestClient.kt:457` and
  `api/RegistrationApiV2.kt:480`.

No string here reaches a screen and no resource name is theirs, so nothing was renamed: renaming a
class breaks every call site that imports it, and rewriting a message changes what a log says.
`X-Signal-Agent` is the one that leaves the device, and it is their protocol header, so it stays
until he says otherwise; it is a one-line change if he wants it.

## What it needs

### Declared dependencies it uses, and the ones the app does not declare yet

Already in `android/app/build.gradle`: okio 3.17.0, rxjava3 3.1.10, arrow-core 2.2.2.1,
jackson-databind 2.12.0, kotlinx-serialization-json 1.9.0, kotlinx-coroutines-android 1.10.2.

Not declared there, and needed:

- **OkHttp** (`okhttp3`, in 14 files of both packages). The app declares nothing of it today.
  `rest/SignalRestClient.kt:22` also imports `okhttp3.coroutines.executeAsync`, so the
  `okhttp-coroutines` artifact is needed next to `okhttp`. `service/CdnService.kt:10` imports
  `okhttp3.internal.http2.StreamResetException`, an internal class, so the version has to be the
  one their module pins or that import moves.
- **jackson-module-kotlin** (`com.fasterxml.jackson.module.kotlin.KotlinModule` in
  `util/JsonUtil.java`). Only `jackson-databind` is declared.
- **wire-runtime** (`com.squareup.wire.FieldEncoding` in `service/StorageServiceService.kt`). The
  app applies the wire plugin, and the plugin may add its runtime by itself; that was not checked
  here, so it is worth one look at the resolved configuration.

### Their packages these files import, and where each stands today

- **`org.signal.libsignal.*`, 147 imports across 10 subpackages** (`net`, `protocol`, `zkgroup`,
  `usernames`, `svr`, `attest`, `messagebackup`, `metadata`, `provisioning`, `sgxsession`):
  nothing in the repo, and not a declared dependency. This is their client library
  with its Rust core behind JNI, so it cannot be ported as source here; it has to come in as the
  artifact their app depends on. **Nothing in either package compiles until it does.**
- **`org.whispersystems.signalservice.*`, their libsignal-service** (97 classes across 22
  packages): ported on
  `port/signal-service`, not on `main` today. Four things even that branch does not carry:
  `api.fromWebSocketRequest`, `api.messages.AttachmentTransferProgress`,
  `api.messages.SignalServiceAttachment.ProgressListener`, `api.storage.typeValue`.
- **`org.signal.core.models.*`**: missing. `ServiceId` (12 imports), `MasterKey`,
  `AccountEntropyPool`, `backup.{MediaName, MediaRootBackupKey, MessageBackupKey}`,
  `storageservice.StorageKey`. The core-util port owns these.
- **`org.signal.core.util.*`**: in the tree already are `logging.Log`, `serialization.SignalJson`
  and `Base64` (all three under `editor-port`). Missing: `Hex`, `PinString`, `UsernameUtil`, the
  extension functions `bytes`, `censor`, `isNotEmpty`, `isNotNullOrBlank`, `toByteArray`,
  `urlEncode`, `Base64.decodeBase64OrThrow`, `concurrent.safeBlockingGet`, and the serializers
  `ByteArrayToBase64Serializer`, `ByteArrayToBase64NoPaddingSerializer`,
  `ByteArrayToUrlSafeBase64Serializer`, `ECPublicKeyToBase64Serializer`,
  `KEMPublicKeyToBase64Serializer`.
- **Their generated proto classes** (`AttachmentPointer`, `Content`, `Envelope`, `PaymentAddress`,
  `StoryMessage`, `SyncMessage`, `ManifestRecord`, `StorageManifest`, `StorageRecord`,
  `ReadOperation`, `WriteOperation`, `StorageItem`, `ProvisionMessage`, `ProvisioningVersion`,
  `SubmitCallQualitySurveyRequest`, `AvatarUploadAttributes`, `RegistrationProvisionMessage`):
  these come out of the app's wire task over `android/protowire`, which is already wired, so
  nothing needs adding for them.
- **`org.signal.network.websocket.WebSocketRequestMessage`**, which every `api/` file here builds
  its request from, is **missing**. It is not one of the 29 files of `core/network`: it is
  generated from their `core/network/src/main/protowire/WebSocketResources.proto` (955 bytes,
  `java_package` `org.signal.network.websocket`, outer class `WebSocketProtos`). That proto needs
  adding to `android/protowire` and to the app's wire task, both of which are the deployer's
  files. It was not ported because it is outside the 72.

## Compilation

There is no Android SDK and no Gradle toolchain here, so nothing was compiled. What was checked:
all 43 files are byte-identical to their source; every import resolves to a package listed above
or to a declared dependency; there is no `R.` reference, no resource and no manifest entry to add.

## Where it sits, and why it is parked

`android/network-port/org/signal/network/...`, outside both source sets. `../network-port` and
`../core-network-port` are not in `java.srcDirs` or `kotlin.srcDirs` yet, because
`android/app/build.gradle` is the deployer's file and this branch touches no shared file.

Two directories and not one, because their `core/network` module carries the same package name
`org.signal.network`: in one directory the two would collide. They are one unit at wiring time,
not two: 13 classes of `core/network` are used from `lib/network` and 2 of `lib/network` from
`core/network`, so one directory cannot be wired without the other.

Their module's own `build.gradle.kts` and their `src/test` tree (19 test files, among them
`ArchiveServiceTest`, `CdnServiceTest`, `IndividualMessageServiceTest`, plus one vector file) are
outside the 43 and are not ported.
