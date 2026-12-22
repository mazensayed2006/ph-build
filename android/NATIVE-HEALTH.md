# Native health screen

`NativeHealthActivity` is the health page (`#scrHome` + `#scrScan`, `src/index.html` 52-153) drawn
with native Views: battery, storage, memory, processor, temperature, network, uptime, the security
row, the two buttons and the last-scan line. It is written and it is **off**: no manifest entry, no
navigation, `NativeHealth.ENABLED` is `false`. Nothing in the running app can reach it.

## Why plain Views and not Compose

Every screen of ours in this package is a Java `Activity` that builds its own Views
(`MainActivity`, `NativeLoginActivity`, `EditorActivity`, `CameraActivity`). Compose is in the
build (`buildFeatures.compose`, material3) because *their* ported screens use it; ours do not.
A Compose screen here would be the only one, it would need its own theme plumbing over an
`android:Theme.DeviceDefault` base (the same attribute-resolution problem `Theme.PhoneHealth.TheirViews`
exists to solve for their views), and it would buy nothing: this page is a fixed list of rows.
Plain Views keep the screen readable next to the page it replaces, one file, no new dependency.

## The files

| file | what it is |
|---|---|
| `android/java/com/devicehealth/app/NativeHealth.java` | the readings (one pass over every source), the shade line, the cache clear, the `ENABLED` flag |
| `android/java/com/devicehealth/app/NativeHealthActivity.java` | the screen: home, scan, the optimise overlay, the five taps |
| `android/res/values/strings.xml`, `values-ar/strings.xml` | `native_health_*`, the page's own wording in both languages |
| `android/res/values/colors_native_health.xml`, `values-night/…` | the page's palette (`src/styles.css` 10-23), light and dark |
| `android/res/drawable/ic_nh_*.xml` | the seven row icons, redrawn from the page's inline SVGs |

## What feeds each row

| row | source | notes |
|---|---|---|
| battery % | `ACTION_BATTERY_CHANGED` → `EXTRA_LEVEL` / `EXTRA_SCALE` | the same read as `deviceInfo()` (MainActivity 2640) |
| charging / in use | `EXTRA_STATUS` = CHARGING or FULL | same as `deviceInfo()` |
| time remaining | discharging: `BATTERY_PROPERTY_CHARGE_COUNTER` ÷ `BATTERY_PROPERTY_CURRENT_NOW`; charging: the page's own words | the page prints `pseudo(8)` hours when it has no reading; this prints nothing |
| overall status | the battery percentage: >60 excellent, >30 good, else low | the page's thresholds (`src/app.js` 1306) |
| storage | `StatFs(Environment.getDataDirectory())`, total GiB | same as `deviceInfo()` |
| memory | `ActivityManager.MemoryInfo` total / available | same as `deviceInfo()` |
| processor cores | `Runtime.availableProcessors()` | same as `deviceInfo()` |
| processor load | `/proc/stat` first line, two samples 200 ms apart | **new**: the page invents it (`pseudo(4)`); `-1` and no bar when the file cannot be read |
| temperature | `EXTRA_TEMPERATURE` (battery temperature) | the only temperature an app can read; the page uses the same one |
| network type | `ConnectivityManager.getActiveNetwork()` + `NetworkCapabilities` transport | `WIFI` / `4G`, the two words the bridge already uses |
| network speed | `NetworkCapabilities.linkDownstreamBandwidthKbps()` | the page uses `navigator.connection.downlink`, which is the browser's estimate |
| uptime | `SystemClock.elapsedRealtime()` | same as `deviceInfo()` |
| security | none - a fixed row | the page's is fixed too (`src/index.html` 116-121): nothing is scanned |
| last scan | `SharedPreferences("ph") / "last_scan"` | the page keeps it in `localStorage` `ph_last_scan` |

The scan's seven checks (`src/app.js` 1552-1560) are computed from the same reading. Two of them
("Apps", "System files") are fixed words in the page and are fixed here; the network check is real
here (the page hardcodes "connected").

## The shade line

The page wrote `hl_batt` / `hl_temp` / `hl_status` into the `ph` prefs on every paint, and
`HealthLine.summary()` reads exactly those three keys. The native screen writes the same three keys
from the same reading, on resume and every 5 s while it is open.

The page could only do that while it was on screen. For "the notification is current even with the
screen closed" there is one added line in `WatchService.notifyMessage`:

```java
NativeHealth.refreshShadeLine(ctx);      // one sticky battery read, no /proc, no sleep, swallows everything
```

It sits directly before `HealthLine.summary(ctx)` and changes nothing else in that file.

## Turning it on

1. `NativeHealth.ENABLED = true`.
2. Add to `AndroidManifest.xml`, inside `<application>`:
   `<activity android:name=".NativeHealthActivity" android:exported="false" android:theme="@style/AppTheme"/>`
   Do **not** put `uiMode` in `configChanges`: the colours are resolved in `build()`, and the
   activity rebuilds itself in `onConfigurationChanged` if it is declared that way.
3. Open it where the app opens its health page, e.g. `NativeHealth.startIfEnabled(this)`.
4. The five taps: `NativeHealth.HIDDEN_ENTRY = true` and the chat host's entry point inside
   `NativeHealthActivity.openHidden()`. `/api/me`, the PIN and the unlock handoff belong to that
   host, not to this screen.

Until step 1 the activity finishes itself in `onCreate`, so an accidental manifest entry cannot
open a blank screen.

## What the page does that this does not

* **The ⋮ button opens nothing.** In the page it opens the settings screen (`src/app.js` 1590).
  Settings is not part of this task, so the button is there and inert.
* **The optimise toast is honest.** The page ends with a fixed "1.2 GB of cache freed"
  (`src/app.js` 1610). This clears what the app is allowed to clear - its own cache - and prints
  the real amount, or `Nothing changed` when there was nothing to clear. The four steps and the
  overlay are the page's.
* **No made-up numbers anywhere.** Where the phone refuses a value (no battery reading, no
  `/proc/stat`, no current draw, no link estimate) the line shows `—` instead of a number, and the
  discharge ETA is left out entirely.
* **The five taps end at a hook**, as above.
* **Two dead taps in the page are not reproduced**: the page also opens the chat on five taps on
  the scan ring (`src/app.js` 1594-1601). Mazen's rule is five taps on the battery card and no
  other entry, so the ring does nothing here.

## What could not be verified without a compiler

Nothing in this branch was compiled or run: there is no Android toolchain here and the build runs
in the codespace only. Checked by hand instead: every `R.string` / `R.color` / `R.drawable` this
code references exists in `values/` and `values-ar/` (70 strings, 16 colours, 7 drawables), the
XML parses, and the two Java files have balanced braces and parentheses. Not verified: that it
compiles, that the ring and the bars measure as intended on a real screen, that
`/proc/stat` is readable on Mazen's phone, and that `BATTERY_PROPERTY_CHARGE_COUNTER` /
`CURRENT_NOW` return usable values there. Those need the APK on the device.
