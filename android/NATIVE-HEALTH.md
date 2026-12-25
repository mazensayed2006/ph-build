# Native health screen

`NativeHealthActivity` is the health page (`#scrHome` + `#scrScan`, `src/index.html` 52-153) drawn
with native Views: battery, storage, memory, processor, temperature, network, uptime, the security
row, the two buttons and the last-scan line. It is **on**, and it is the app's health screen: the
page asks for it through the bridge (`src/app.js` `openNativeHealth`) and keeps its own health
screen underneath as the fallback.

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
| last scan | `WebSession` / `ph_last_scan` | the same key the page writes: one value, one store (below) |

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

## How it is wired

1. `NativeHealth.ENABLED = true`. The activity is declared in `AndroidManifest.xml`
   (`exported="false"`, `@style/AppTheme`, `uiMode` in `configChanges`: the colours are resolved in
   `build()` and the screen rebuilds itself in `onConfigurationChanged`).
2. **The entry point is the app's own start, and a tap that asks for the health screen.**
   `MainActivity.onCreate` starts it once, so the app opens on it instead of on a flash of the
   page's copy; `src/app.js` asks for it again only from the page's own back-to-health taps
   (`backToHealth`: settings back, the web chat's back, the scan's back and done, the PIN's back,
   the sign-in back). It is deliberately **not** called from `show('home')`: the page would ask for
   it on the way back from it, and the back button would never leave the app. The bridge answers
   `false` when the activity cannot start; the page has never stopped painting its own health
   screen, so that answer is the fallback and nothing else changes.
3. **Back closes it.** The screen sets `RESULT_BACK` and `MainActivity` leaves the app, which is
   what the page's own back on `#scrHome` does.
4. **The two taps that belong to the page come back to the page.** The ⋮ sets `RESULT_SETTINGS` and
   the five taps set `RESULT_HIDDEN`; `MainActivity.onActivityResult` runs
   `window.__phOpenSettings()` / `window.__phHiddenEntry()` on the page. Settings stays the page's
   screen, and the chat keeps the one gate it has always had: `/api/me`, the PIN, the unlock
   handoff. This screen does not open the chat itself and knows nothing about the account.
5. **It cannot take the app down.** `build()` and `paint()` are wrapped: a screen that throws
   closes itself and leaves him on the page's own health screen underneath. `MainActivity` also
   skips its own resume step for the one resume that is a return from this screen, so the back
   button cannot bounce him back into it.

## One value for the last scan

The page stamped its last scan in `localStorage` `ph_last_scan` and this screen kept a second copy
in `SharedPreferences("ph") / "last_scan"` - two numbers for one scan, and the page's copy could not
be seen by a native screen at all. There is one store now:

- `ph_last_scan` is one of the page's keys that cross the bridge (`NATIVE_KEYS`, `src/app.js`):
  every write of it lands in `WebSession` (the app's copy of the page's keys) through the existing
  `pref()` hook.
- This screen reads and writes that same key (`NativeHealth.readLastScan` / `writeLastScan`).
- The page reads it back through the new `PhoneHealthBridge.getPref('ph_last_scan')`, and only falls
  back to its own `localStorage` where there is no bridge (the preview build). On load, the newer of
  the two values wins, so a page reload cannot put an older scan back.
- `ScanActivity`, which is still off, writes the same key rather than a third one.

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

The wiring itself needs the device too: that the app opens straight on this screen, that back
leaves the app, that the ⋮ lands on settings, that five taps still reach the PIN and then the chat,
that the last-scan line shows the same time as the page's, and that a message arriving while this
screen is up posts no notification (it sets `WatchService.appVisible`, the way the chat host does).
