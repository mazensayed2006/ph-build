# dependencies-port — their `dependencies` package, ported verbatim

Source: `signalapp/Signal-Android` at `c05596c`, `app/src/main/java/org/thoughtcrime/securesms/dependencies/`.
14 files, 2,141 lines, copied byte for byte.

| file | lines |
|---|---|
| AppDependencies.kt | 628 |
| ApplicationDependencyProvider.java | 859 |
| NetworkDependenciesModule.kt | 339 |
| AppRemoteConfigDependencies.kt | 52 |
| EmojiDependenciesProvider.kt | 43 |
| GooglePlayBillingDependencies.kt | 37 |
| KeyTransparencyApi.kt | 36 |
| MediaSendDependenciesProvider.kt | 33 |
| CoreUiDependenciesProvider.kt | 24 |
| SignalGlideDependenciesProvider.kt | 22 |
| CameraDependenciesProvider.kt | 20 |
| CoreUtilDependenciesProvider.kt | 20 |
| MediaKeyboardDependenciesProvider.kt | 14 |
| MediaViewerDependenciesProvider.kt | 14 |

## Declared edits
None. No package or import rewrite, no rename, no glue. Their package path is kept because
everything ported into this tree keeps it and refers to `org.thoughtcrime.securesms.dependencies`
by that name. The package contains no resource reference and no user-facing string, so the brand
rule needed nothing changed. The only brand-bearing literals are four internal thread names
(`signal-messages`, `libsignal-auth`, `libsignal-unauth`, `signal-DeadlockDetector`); they are
diagnostic names, not user-visible, and are left as theirs.

## Deployer
- Add `../dependencies-port` to `java.srcDirs` and `kotlin.srcDirs` in `app/build.gradle`.
- In the same step delete `android/staged/editor/fragment/org/thoughtcrime/securesms/dependencies/AppDependencies.kt`:
  it is the same file, byte for byte, and would collide as a duplicate class.

## It does not compile in this tree yet
Of the 384 imports that point at their code, 36 resolve here and 348 do not. Missing:
- `org.signal.network.*` — their service and REST layer (apis, services, config, rest client)
- `org.signal.libsignal.*` — their crypto library (net, zkgroup, protocol, usernames)
- `org.whispersystems.signalservice.*` — their old service api
- the app singletons this package wires: jobmanager, database observer, notifications, payments,
  webrtc, expiring-message managers, recipients, megaphone, groups, shake-to-report

## For the two parked files
- `PartAuthority.java` needs `AppDependencies.getBlobs()`, i.e. `org.signal.core.util.contentproviders.BlobProvider`
  plus their `SignalBlobProvider`. Neither is in this tree yet.
- `SlideDeck.java` does not touch this package at all; it needs `Attachment`, `Quote`, `MediaUtil`
  and `org.signal.core.util.Util`.
