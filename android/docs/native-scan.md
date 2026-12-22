# Device care, moved to a native screen

Status: written, **not wired in**. `ScanActivity.ENABLED` is `false`, nothing declares it in
`AndroidManifest.xml`, and no code path opens it.

## The screen it copies

The app's own "Device care" screen, unchanged: the header with the title and the menu, the big battery
card (percentage, "In use" and the time left on its right, the green bar, the "Overall status" line),
then the rows - **Storage, Memory, Temperature, Network, Uptime** - each with a coloured icon, the value
on the right, a thin bar and one small line under it. No progress ring, no done button, no extra
headline; the overall verdict is the "Overall status" line, where it already was.

## What changed: the numbers

The web screen prints invented values when the bridge has not answered (`src/app.js:1215-1226`:
battery `74 + random*18`, storage `58 + random*20`, temperature `33.2 + random*2.4`, and the same for
memory and CPU). This screen asks the phone, through `ScanMetrics`:

| Row | Read from |
| --- | --- |
| Battery (big card) | `BatteryManager` from the `ACTION_BATTERY_CHANGED` broadcast: level, charging |
| Storage | `StatFs` on the data partition: used and total |
| Memory | `ActivityManager.MemoryInfo`: used, total, free |
| Temperature | `BatteryManager.EXTRA_TEMPERATURE` (the battery's temperature, in tenths of a degree) |
| Network | `ConnectivityManager` for the type, `WifiManager.getLinkSpeed` for the link speed |
| Uptime | `SystemClock.elapsedRealtime` |

- **A number the phone will not give is shown as a dash**, never guessed. That is the case for the time
  left (Android only estimates it while discharging) and for the link speed on mobile data.
- **"Overall status"** says "Needs attention" when the battery is at or below 20% and not charging, the
  memory is over 90%, the storage is over 90%, or the battery temperature is 40C or more. Otherwise
  "Good".
- **Processor and Security are gone.** The web listed a processor row built from a CPU sample and a
  "Security: Protected" row that never checked anything; the product decision was to keep the screen to
  the rows whose numbers the phone really answers.

## Files

| File | What it is |
| --- | --- |
| `android/java/com/devicehealth/app/ScanMetrics.java` | The readings above, one field per row, plus `good()` for the overall verdict and a `/proc/stat` CPU sample (unused by the screen now, kept for the row that may come back). |
| `android/java/com/devicehealth/app/ScanActivity.java` | The screen. `ENABLED = false`. |
| `android/res/values/scan_strings.xml`, `values-ar/scan_strings.xml` | English and Arabic wording. |

The icons (drive, chip, thermometer, signal bars, clock) and the bars are drawn in code: no drawable,
no icon library. The typeface is `sans-serif-light` in italic, the weight the screen already uses.

## One preference

The screen stamps `ph_last_scan` in prefs `"ph"` (the key the web writes in localStorage) and nothing
else. It reads and writes no `hl_batt`, `hl_temp` or `hl_status`: those belong to the notification.

## What could not be verified without a compiler

1. `/proc/stat` is readable on most devices and refused on some newer ones; the sample returns -1 and no
   row depends on it now.
2. The time left is left as a dash on most phones: the public API does not expose a discharge estimate,
   and a computed guess would be exactly the kind of invented number this change removes.
3. `WifiManager.getLinkSpeed` answers in Mbps for Wi-Fi only; on mobile data the line reads "Speed not
   reported".
4. The drawn icons and the italic typeface have not been seen on a device, and the layout numbers
   (44dp icon, 8dp bars, 24dp card radius) have not been measured on a real screen.
5. `R.string.scan_*` are new names; a duplicate elsewhere would fail aapt and has not been checked by it.

## Wiring it in later (not done)

1. `<activity android:name=".ScanActivity" android:exported="false" android:theme="@style/AppTheme"/>`
2. `ScanActivity.ENABLED = true`.
3. Open it from the battery card's scan button, and route the menu button back to the health screen.
