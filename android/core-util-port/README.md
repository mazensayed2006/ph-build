# their core/util package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), module `core/util`, package
`org/signal/core/util/`. Their package is 123 files and 11,579 lines. This branch carries 92 of
those files, 7,883 lines. The other 31 are already in this tree and are not duplicated; they are
named below with the path that already provides each one. Nothing here is drawn, rewritten or
approximated.

## What is here, by area

| area | files | lines |
| --- | --- | --- |
| package root, 54 files: `AccessibilityUtil`, `ActivityExtensions`, `AppUtil`, `AsciiArt`, `Base32`, `BreakIteratorCompat`, `BundleExtensions`, `ByteLimitInputFilter`, `CharSequenceExtensions`, `CharacterIterable`, `CollectionsExtensions`, `ConfigurationUtil`, `ContentResolverExtensions`, `ContextExtensions`, `CursorExtensions`, `CursorUtil`, `DeviceProperties`, `DiskUtil`, `DisplayMetricsUtil`, `DrawableUtil`, `EditTextUtil`, `EventTimer`, `ExceptionUtil`, `FontUtil`, `ForegroundServiceUtil`, `FragmentExtensions`, `FutureTaskListener`, `GraphemeClusterLimitFilter`, `IntentExtensions`, `IntentUtils`, `JsonUtils`, `LinkActions`, `LinkifierSpannableExtensions`, `ListUtil`, `ListenableFutureTask`, `MapUtil`, `MemoryFileUtil`, `MemoryTracker`, `ParallelEventTimer`, `ParcelExtensions`, `ParcelUtil`, `PartAuthorityUris`, `PlayServicesUtil`, `PlayStoreUtil`, `ResourceUtil`, `Result`, `SafeForegroundService`, `ScreenDensity`, `ShakeDetector`, `SoftHashMap`, `StringUtil`, `ThrottledDebouncer`, `ToolbarExtensions`, `TranslationDetection` | 54 | 4,749 |
| `androidx/` (`DocumentFileInfo`, `DocumentFileUtil`) | 2 | 235 |
| `billing/` (their Play Billing wrapper: `BillingApi`, `BillingDependencies`, `BillingError`, `BillingProduct`, `BillingPurchaseResult`, `BillingPurchaseState`, `BillingResponseCode`, `OneTimeProduct`, `OneTimeProductId`, `OneTimeProductResult`, `OneTimePurchase`, `OneTimePurchaseApi`, `OneTimePurchasePreparation`, `OneTimePurchaseResult`) | 14 | 385 |
| `concurrent/` (`AnrDetector`, `LatestValueObservable`, `RxExtensions`) | 3 | 254 |
| `contentproviders/` (`BaseContentProvider`, `BlobProvider`) | 2 | 755 |
| `crypto/` (`AttachmentSecret`, `AttachmentSecretProvider`, `AttachmentSecretStore`, `ClassicDecryptingPartInputStream`, `KeyStoreHelper`, `ModernDecryptingPartInputStream`, `ModernEncryptingPartOutputStream`, `SealedDataJson`) | 8 | 752 |
| `eventbus/` (`EventBus`, `EventHandler`, `MainThreadPoster`, `RestartableSubscription`, `ThreadMode`) | 5 | 289 |
| `logging/` (`AndroidLogger`) | 1 | 60 |
| `money/` (`FiatMoney`, `PlatformCurrencyUtil`) | 2 | 125 |
| `tracing/` (`Tracer`) | 1 | 279 |
| **total** | **92** | **7,883** |

`BlobProvider.java` (688 lines) is the class the parked `PartAuthority` was waiting for. It is a
plain class here, not a content provider: `BlobContentProvider` in `../providers-port` is the
provider that fronts it.

## The 31 files already in this tree, not duplicated

29 of them compile today from `android/editor-port/org/signal/core/util/`, which is in
`java.srcDirs` and `kotlin.srcDirs`:

`BitmapExtensions.kt`, `ClearClipboardAlarmReceiver.java`, `ContentTypeUtil.java`, `Conversions.java`,
`CoreUtilDependencies.kt`, `Debouncer.java`, `DimensionUnit.java`, `DimensionUnitExtensions.kt`,
`EncryptedProxyFileDescriptor.kt`, `MemoryFileDescriptorProxy.java`, `PendingIntentFlags.kt`,
`SeekableFileDescriptor.kt`, `ServiceUtil.java`, `ThreadUtil.java`, `Util.java`,
`bitmaps/BitmapDecodingException.java`, `bitmaps/BitmapUtil.java`, `bitmaps/ImageDecodeCost.kt`,
`bitmaps/ImageSizeLimit.kt`, `concurrent/DeadlockDetector.kt`,
`concurrent/KeyedSerialMonoLifoExecutor.kt`, `concurrent/LatestPrioritizedSerialExecutor.java`,
`concurrent/LifecycleDisposable.kt`, `concurrent/LimitedWorker.kt`, `concurrent/MaybeCompat.kt`,
`concurrent/SignalExecutors.java`, `concurrent/SimpleTask.java`, `permissions/PermissionCompat.kt`.

2 more compile from `android/editor-port/appsrc/org/signal/core/util/`:
`AppForegroundObserver.kt` and `Throttler.java`.

1 differs from theirs and stays as it is: `MemoryFileDescriptor.kt`. Ours, in
`android/editor-port/org/signal/core/util/`, imports `org.signal.core.util.FileUtils`; theirs at
`c05596c` imports `org.thoughtcrime.securesms.util.FileUtils`. Their `core/util` module carries
`FileUtils.java` at `org/thoughtcrime/securesms/util/FileUtils.java`, and an earlier port relocated
that class to `org.signal.core.util.FileUtils` in this tree. The ported `MemoryFileDescriptor.kt` was
adapted to the relocated class, which is a real deviation from verbatim in a file that predates this
branch. Nothing in the 92 files ported here imports either copy.

Three upstream files also sit parked in `android/staged/` (not a source root): `FontUtil.kt`,
`ParcelUtil.java`, `ThrottledDebouncer.java`. They are ported here, because nothing compiles them
today. The deployer deletes the parked copies when wiring this branch (see below).

## The only edit inside their files

`PlayStoreUtil.kt`, one added line:

```kotlin
import com.devicehealth.app.R
```

The file shows a `Toast` with `R.string.PlayStoreUtil__no_web_browser_found`. In their tree the bare
`R` is their own module's generated class; here it has to name ours. The other 91 files are
byte-identical to their source, copyright headers included, as every earlier port in this tree keeps
them.

## The resource it needs (ours, outside this package)

Their `core/util` module carries one string for that toast in
`core/util/src/main/res/values/strings.xml`, plus the same key in 68 translated `values-*/strings.xml`
files:

```xml
<string name="PlayStoreUtil__no_web_browser_found">No web browser found.</string>
```

It is not added here because `android/res` belongs to the app, not to this package. Without it,
`PlayStoreUtil.kt` does not compile.

## Brand

No user-facing string in these 92 files names their brand. One user-facing literal points at their
site: `APK_DOWNLOAD_URL = "https://signal.org/android/apk"` in `PlayStoreUtil.kt`, opened in a
browser only when `CoreUtilDependencies.buildInfo.managesAppUpdates` is true. It is left exactly as
theirs because changing it would invent a download destination this app does not have; the branch it
serves is dead unless our `BuildInfo` says we manage our own updates.

Brand-bearing literals that are not user-visible are left as theirs, the same way `dependencies-port`
left theirs: the ANR thread name `signal-anr`, the logcat helper tag `signal-logcat`, the keystore
alias `SignalSecret`, the logger tag `LogNotSignal`, and their copyright headers.

## What it needs that is not here

### Their sibling module `core/util-jvm`, same package

Their `org.signal.core.util` package is split across two modules. `core/util-jvm` holds 85 files and
7,552 lines in the same package; 21 of those classes are already in this tree, 64 are not. Six of
those 64 are imported by the files ported here, so this package does not compile without them:

| missing class | their file | lines |
| --- | --- | --- |
| `IOFunction` | `core/util-jvm/.../org/signal/core/util/IOFunction.java` | 15 |
| `StreamUtil` | `.../StreamUtil.java` | 124 |
| `censor` (top-level function) | `.../StringExtensions.kt` | 129 |
| `Linkifier` | `.../Linkifier.kt` | 401 |
| `Scrubber` | `.../logging/Scrubber.kt` | 287 |
| `stream.LimitedInputStream` | `.../stream/LimitedInputStream.kt` | 158 |

The other 58 files of `core/util-jvm` (base64, byte and number extensions, `E164Util`, `Hex`,
`UuidUtil`, `UsernameUtil`, `PinHashUtil`, `SemanticVersion`, the `groups/` exception family, the
rest of `stream/`, `crypto/HmacSIV`, `concurrent/SignalDispatchers`, and so on) are not needed by
this package but are the natural next port; several other branches already name them as blockers.

### Libraries the ported files import

`io.reactivex.rxjava3` (13 imports), `kotlinx-coroutines` (5), Jackson (`com.fasterxml.jackson`, 4),
`kotlinx-serialization` (5), `okio` (5), `org.json` (2), `com.google.protobuf` (2), `arrow-core` (1),
and androidx annotation, core, lifecycle and activity.

### Other packages

The 92 files carry 24 imports that point at their own code. Seven resolve in this tree today, before
this branch: `Conversions`, `CoreUtilDependencies`, `ThreadUtil`, `Util`,
`concurrent.SignalExecutors`, `logging.Log`, `serialization.SignalJson`. Eleven more are satisfied by
files in this branch: `crypto.AttachmentSecret`, `crypto.AttachmentSecretProvider`,
`crypto.AttachmentSecretStore`, `crypto.ModernDecryptingPartInputStream`,
`crypto.ModernEncryptingPartOutputStream`, `money.FiatMoney`, the nested `LinkActions.OpenUrlError`,
and the top-level `CursorExtensions` functions `readToList`, `requireString`, `requireLong` and
`requireNonNullString`. The remaining six are the `core/util-jvm` classes listed above. Nothing else
outside this package is imported.

## Deployer

- Add `../core-util-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`.
- Delete the parked duplicates so they cannot collide if `staged/` is ever wired:
  `android/staged/editor/fragment/org/signal/core/util/{FontUtil.kt,ParcelUtil.java,ThrottledDebouncer.java}`
  and the same three names under `android/staged/editor/porting/org/signal/core/util/`.
- Add the `PlayStoreUtil__no_web_browser_found` string to `android/res/values/`.

## Compilation

This sandbox has no Android SDK and no Gradle toolchain, so the package was not compiled. What was
checked: all 92 files are byte-identical to their source apart from the one added import in
`PlayStoreUtil.kt`; every file's `package` line matches the directory it sits in; the single `R.`
reference in the package resolves to a string this branch names; and every import that is neither in
this package nor in the app tree is listed above.

## The serialization package (added on fix/network)

Five files of their `core/serialization` module live here, at
`org/signal/core/util/serialization/`, because their `lib/network` API models annotate properties
with them and that is where the package resolves:

`ByteArrayToBase64Serializer`, `ByteArrayToBase64NoPaddingSerializer`,
`ByteArrayToUrlSafeBase64Serializer`, `ECPublicKeyToBase64Serializer`, `KEMPublicKeyToBase64Serializer`.

All five are byte-identical to `core/serialization/src/main/java/org/signal/core/util/serialization/`
at `c05596c`; each file's git blob hash equals their blob hash. The rest of that module is not
ported: `SignalJson` is already in `../editor-port/appsrc`, and the other ten serializers
(`ACISerializer`, `ServiceIdSerializer`, `MasterKeyToBase64Serializer`, ...) are imported nowhere in
this tree yet. Their dependency here is `org.signal.core.util.Base64`, which `../editor-port` carries.
