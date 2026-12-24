# Their network core, ported: `core/network`

Their module `core/network` from Signal-Android `c05596c` (8.40.2, the snapshot `port/bubbles`,
`port/avatar`, `port/attachments` and `port/dependencies` pin): 29 files, 16 Kotlin and 13 Java,
2,138 lines. The package name is `org.signal.network`, the same as their `lib/network`, which is
why it sits in its own directory.

Every one of the 29 is byte-identical to their file, copyright headers included: each file's git
blob hash equals the blob hash in their tree at that commit. The same check was run over the
43 files of `lib/network` in `../network-port`: 72 files together, 0 mismatches.

## The module, as theirs is laid out

| area | files | lines |
| --- | --- | --- |
| the package root: `NetworkResult` (516), the result and error model their whole network layer returns, and `RequestResultClassification` (31) | 2 | 547 |
| `config/` their service URLs (`SignalUrl` and the five that extend it), `SignalServiceConfiguration`, `ProxyConfig`, `NetworkProxyState`, `SignalProxy`, `TrustStore`, `LibSignalNetworkExtensions` | 12 | 367 |
| `crypto/` `SealedSenderAccess` and `UnidentifiedAccess` | 2 | 231 |
| `exceptions/` `NonSuccessfulResponseCodeException`, `PushNetworkException`, `MalformedRequestException`, `MalformedResponseException`, `RequestCanceledException` | 5 | 114 |
| `rest/` `RequestResultExtensions`, `RestStatusCodeError` | 2 | 82 |
| `util/` `JsonUtil` (193), `TlsProxySocketFactory` (282), `Tls12SocketFactory`, `Preconditions` | 4 | 602 |
| `websocket/` `WebSocketRequestExt` (116), `WebsocketResponse` (80) | 2 | 196 |

2,138 is `wc -l`. Counting the last line of `util/Tls12SocketFactory.java` as a line makes 2,139;
their file has no trailing newline and neither does this copy.

## The only edits inside their files

None. No `R.` reference, no `BuildConfig`, no resource, and no `android.*` import in the module,
so nothing had to be repointed at our app.

## Their brand inside these files

Their class names (`SignalUrl`, `SignalProxy`, `SignalServiceConfiguration`, `SignalCdnUrl`,
`SignalCdsiUrl`, `SignalStorageUrl`, `SignalSvr2Url`), their JVM name and log tag
`LibSignalNetworkExtensions`, and one log line at `config/LibSignalNetworkExtensions.kt:51` that
says "Invalid Signal TLS proxy config! Failing connections until changed." No user-facing string,
no resource name, so nothing was renamed.

## What it needs

### From the other half of this branch

Two classes of `../network-port`: `rest/RequestResultExtensions.kt` imports `SignalRestClient`, and
`rest/RestStatusCodeError.kt` imports `ErrorMapper`. In the other direction 13 classes here are
used from there. The two directories compile together or not at all.

### Declared dependencies it uses, and the ones the app does not declare yet

- **OkHttp** in `config/` and `util/TlsProxySocketFactory.kt`. The app declares nothing of it
  today.
- **jackson** in `util/JsonUtil.java`: `databind`, the `annotations` and `core` artifacts, and
  `jackson-module-kotlin` for `KotlinModule`. Only `jackson-databind:2.12.0` is declared.
- Already declared: okio 3.17.0, rxjava3 3.1.10 (`NetworkResult.kt`), kotlinx-serialization-json
  1.9.0, kotlinx-coroutines-android 1.10.2.

### Their packages these files import, and where each stands today

- **`org.signal.libsignal.*`, 16 imports** in `RequestResultClassification`, `LibSignalNetworkExtensions`,
  `ProxyConfig`, `SealedSenderAccess`, `UnidentifiedAccess`, `RequestResultExtensions`,
  `RestStatusCodeError`, `JsonUtil`: `net.{Network, RequestResult, BadRequestError, toRequestResult}`,
  `metadata.certificate.{SenderCertificate, InvalidCertificateException}`,
  `zkgroup.{groupsend.GroupSendFullToken, profiles.ProfileKey, internal.ByteArray}`,
  `protocol.{util.ByteUtil, IdentityKey, InvalidKeyException}`. Nothing in the repo, and not a
  declared dependency: this is their client library with its Rust core behind JNI. **Nothing here
  compiles until it is added as the artifact their app depends on.**
- **`org.signal.core.util.logging.Log`** and **`org.signal.core.util.serialization.SignalJson`**:
  already in the tree, under `editor-port`.
- **`org.signal.network.websocket.WebSocketRequestMessage`**, `WebSocketResponseMessage` and
  `WebSocketMessage`: **missing, and it blocks both packages.** These are not in the 29 files;
  they are generated from their `core/network/src/main/protowire/WebSocketResources.proto` (955
  bytes, `java_package` `org.signal.network.websocket`, outer class `WebSocketProtos`). Every API
  file in `lib/network` builds its requests from `WebSocketRequestMessage`, so the whole REST
  layer depends on it. It needs adding to `android/protowire` and to the app's wire task, which
  are the deployer's files; it was not ported here because it is outside the 72.
- **`org.whispersystems.signalservice.*`**: no file in this module imports it directly, but the
  `lib/network` half does, heavily, and the two are one unit.

## Compilation

There is no Android SDK and no Gradle toolchain here, so nothing was compiled. What was checked:
all 29 files are byte-identical to their source; every import resolves to a package listed above
or to a declared dependency; there is no `R.` reference, no resource and no manifest entry to add.

## Where it sits, and why it is parked

`android/core-network-port/org/signal/network/...`, outside both source sets. `../network-port` and
`../core-network-port` are not in `java.srcDirs` or `kotlin.srcDirs` yet, because
`android/app/build.gradle` is the deployer's file and this branch touches no shared file.

Their module's own `build.gradle.kts`, their `src/test` tree (`KotlinxSerializationPathTest`,
`RequestResultClassificationTest`, `config/ProxyConfigTest`, `crypto/{SealedSenderAccessTest,
UnidentifiedAccessTest}`) and their protowire directory are outside the 29 and are not ported.
