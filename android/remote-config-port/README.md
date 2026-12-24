# Their remote config module, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their `lib/remote-config` module:
**3 files, 1,780 lines**. All three are byte identical to their source, copyright headers included.
**No edit was needed**: no package path differs, no resource is referenced, and no string a person can
read appears in the module (its only literals are `Log` lines).

The module path differs from the one in the request: at this commit it is `lib/remote-config`, not
`core/remoteconfig`. The package is `org.signal.remoteconfig` as named, so only the directory on
their side moved.

## What is here

| file | lines | what it holds |
| --- | --- | --- |
| `RemoteConfig.kt` | 1,720 | their config store: the value table, the typed accessors, the sticky values, the libsignal key mapping, persistence through `RemoteConfigValues` and the refresh cycle through `RemoteConfigApi` |
| `RemoteConfigDependencies.kt` | 32 | the injection interface the app implements: staging and internal flags, the values store, the API, the refresh trigger, the two change callbacks |
| `SelectionLimits.kt` | 28 | the small `Parcelable` that carries the per-type selection limits |

## Duplication

Nothing here is already in the tree, and nothing in the tree is duplicated by it. The three things
this module calls into were ported earlier and are byte identical to their source at the same
commit:

- `android/network-port/org/signal/network/api/RemoteConfigApi.kt` (91 lines).
- `android/keyvalue-port/org/signal/storage/keyvalue/RemoteConfigValues.kt` (41 lines).
- `android/dependencies-port/org/thoughtcrime/securesms/dependencies/AppRemoteConfigDependencies.kt`,
  which is our app's implementation of `RemoteConfigDependencies`, ported before the interface it
  implements.

## Not ported

Their module's tests, 546 lines in three files: `RemoteConfigTest.java` (413),
`RemoteConfig_StaticValuesTest.kt` (98) and `testFixtures/FakeRemoteConfigDependencies.kt` (35). No
port directory in this tree carries a test source set, so they are left where they are.

## What it still needs, for the deployer

Every class it imports already exists in this tree except one external artifact:

| import | where it comes from |
| --- | --- |
| `org.signal.core.util.serialization.SignalJson` | `android/editor-port/appsrc/org/signal/core/util/serialization/SignalJson.kt` |
| `org.signal.core.util.ByteSize`, `bytes`, `kibiBytes`, `mebiBytes`, `gibiBytes` | `android/editor-port/org/signal/core/util/ByteExtensions.kt` |
| `org.signal.core.util.logging.Log` | `android/editor-port/org/signal/core/util/logging/Log.kt` |
| `org.signal.network.api.RemoteConfigApi` | `android/network-port` |
| `org.signal.storage.keyvalue.RemoteConfigValues` | `android/keyvalue-port` |
| `org.signal.libsignal.net.RequestResult` | **external**: `org.signal:libsignal-client` 0.109.2, Signal's maven only |
| `androidx.annotation.GuardedBy`, `androidx.annotation.VisibleForTesting`, `org.json.JSONObject` | **build config**: androidx annotation, the Android platform's `org.json` |
| `Parcelable`, `Parcelize` in `SelectionLimits.kt` | **build config**: the `kotlin-parcelize` plugin, the same one their module applies |

Wiring: `../remote-config-port` joins `kotlin.srcDirs` (all three files are Kotlin). No resources, no
manifest entry, no Java source set.

`AppRemoteConfigDependencies` (already in `dependencies-port`, outside this package) is the only
app-side file that implements this module's interface. It reads `SignalStore.remoteConfig`,
`SignalNetwork.remoteConfigApi`, `Environment.IS_STAGING`, and calls `RoutineMessageFetchReceiver`
and `Svr3MirrorJob`. Those are the deployer's, not this package's.
