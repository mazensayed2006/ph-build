# their providers package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), app module, package
`app/src/main/java/org/thoughtcrime/securesms/providers/`. Three files, 627 lines, byte for byte.

| file | lines | what it is |
| --- | --- | --- |
| `PartProvider.java` | 285 | their `content://` provider for attachment parts, with the proxy file descriptor callbacks |
| `AvatarProvider.kt` | 226 | their `content://` provider for profile avatars |
| `BlobContentProvider.java` | 116 | the provider that fronts `BlobProvider` for draft, single-session, multi-session and backup blobs |

All three extend `org.signal.core.util.contentproviders.BaseContentProvider`, which comes with
`../core-util-port`.

## Declared edits

None. No package or import rewrite, no rename, no glue. Their package path is kept because every port
in this tree keeps theirs and refers to `org.thoughtcrime.securesms.providers` by that name.

No file here references `R` and none carries a user-facing string, so the brand rule needed nothing
changed: their brand survives only in the copyright headers, in log text such as
`"SignalDatabase unavailable"`, and in the names of their classes (`SignalDatabase`, `SignalStore`),
none of which a user sees.

## The blob classes the parked notes asked for

`PartAuthority` was parked waiting for `AppDependencies.getBlobs()`, "i.e.
`org.signal.core.util.contentproviders.BlobProvider` plus their `SignalBlobProvider`". At `c05596c`
there is no class named `SignalBlobProvider` anywhere in their tree. `BlobProvider` is
`org.signal.core.util.contentproviders.BlobProvider` (688 lines), and it is a plain class, not a
provider; `BlobContentProvider` here is the provider that serves it. Both arrive with this branch and
`../core-util-port`.

## What resolves against this tree today

Thirteen of their imports resolve in the tree as it stands, before this branch:
`org.signal.core.models.database.AttachmentId`, `org.signal.core.models.recipients.RecipientId`,
`org.signal.core.util.CoreUtilDependencies`, `org.signal.core.util.ThreadUtil`,
`org.signal.core.util.Util`, `org.signal.core.util.concurrent.SignalExecutors`,
`org.signal.core.util.logging.Log`, `org.thoughtcrime.securesms.attachments.DatabaseAttachment`,
`org.thoughtcrime.securesms.database.AttachmentTable`,
`org.thoughtcrime.securesms.dependencies.AppDependencies`,
`org.thoughtcrime.securesms.dependencies.ApplicationDependencyProvider`,
`org.thoughtcrime.securesms.keyvalue.SignalStore`, `org.thoughtcrime.securesms.util.MediaUtil`.

Five more arrive with this branch: `org.signal.core.util.MemoryFileUtil`,
`org.signal.core.util.PartAuthorityUris`, `org.signal.core.util.contentproviders.BaseContentProvider`,
`org.signal.core.util.crypto.AttachmentSecretProvider`, `org.signal.core.util.logging.AndroidLogger`.

`BlobProvider`'s own imports (`AttachmentSecret`, `AttachmentSecretProvider`, `AttachmentSecretStore`,
`ModernDecryptingPartInputStream`, `ModernEncryptingPartOutputStream`, `SignalExecutors`, `Util`) all
arrive with `../core-util-port`, except the `core/util-jvm` ones that branch lists as missing.

## What is missing, so this package does not compile yet

Sixteen imports resolve nowhere in this tree:

| missing | imported by |
| --- | --- |
| `org.signal.core.util.StreamUtil` | `BlobContentProvider.java`, `PartProvider.java` |
| `org.signal.remoteconfig.RemoteConfig` | `AvatarProvider.kt` |
| `org.signal.storage.database.DatabaseSecretProvider` | `AvatarProvider.kt` |
| `org.signal.storage.database.SqlCipherLibraryLoader` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.ApplicationContext` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.BuildConfig` | `AvatarProvider.kt`, `PartProvider.java` |
| `org.thoughtcrime.securesms.crypto.AppAttachmentSecretStore` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.database.SignalDatabase` | `AvatarProvider.kt`, `PartProvider.java` |
| `org.thoughtcrime.securesms.logging.PersistentLogger` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.mms.PartUriParser` | `PartProvider.java` |
| `org.thoughtcrime.securesms.profiles.AvatarHelper` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.recipients.Recipient` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.recipients.RecipientCreator` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.service.KeyCachingService` | `AvatarProvider.kt`, `PartProvider.java` |
| `org.thoughtcrime.securesms.util.AdaptiveBitmapMetrics` | `AvatarProvider.kt` |
| `org.thoughtcrime.securesms.util.AvatarUtil` | `AvatarProvider.kt` |

`StreamUtil` is theirs from `core/util-jvm`, the sibling module of the same package that
`../core-util-port` lists. `BuildConfig` is theirs; ours is `com.devicehealth.app.BuildConfig`, so
whichever deployer step wires this package has to decide whether to point that import at ours or
leave it until their app module lands.

## Manifest

The three classes are content providers, and none is registered here: `AndroidManifest.xml` belongs to
the app, not to this package. Each needs a `<provider>` entry with its authority when this package is
wired, the same way the avatar port left its activity to the deployer.

## Deployer

- Add `../providers-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`.
- Add the three provider entries to `android/AndroidManifest.xml`.

## Compilation

This sandbox has no Android SDK and no Gradle toolchain, so the package was not compiled. What was
checked: all three files are byte-identical to their source; each `package` line matches its
directory; there is no `R` reference and no user-facing string in the package; and every import that
is neither in this package nor in the app tree is listed above.
