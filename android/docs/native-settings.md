# Settings, moved to a native screen

Status: written, **not wired in**. `SettingsActivity.ENABLED` is `false`, nothing declares it in
`AndroidManifest.xml`, and no code path opens it.

## The rows (`#scrSettings`, `src/index.html:157-179`)

| # | Row | Right side | What it does |
| --- | --- | --- | --- |
| 1 | Device alerts | switch | Starts and stops `WatchService` (what `startWatch`/`stopWatch` do on the web) and keeps the `ph_notif` flag in prefs `"ph"` |
| 2 | Automatic optimization | switch | Keeps the `ph_auto` flag, exactly like the web's switch: nothing runs behind it |
| 3 | Appearance | Dark / Light | Read only; follows the system |
| 4 | Monitoring service | Running / Needs setup | Read only; from the notification permission, the battery exemption and whether the service is up - the same three `healthIssue()` looks at |
| 5 | Needs setup | Open settings | Hidden until one of those three is wrong; the button opens the matching system screen, or starts the service |
| 6 | Version | the versionName | Tapped, it shows the version and the build number |
| 7 | Database | Up to date | The web's static line, kept as it is |
| 8 | About the app | - | `Device Health <version>`, the app's own name |
| 9 | Profile | - | Opens `NativeProfileActivity` |

Rows 2 and 7 are the web's own text and behaviour, unchanged. The product decision was that the screen
keeps the shape it has: a settings screen of a device-health app, not an audit of it.

## The profile row

`NativeProfileActivity` is not in this branch (it comes with the profile work), so the row names the
class instead of importing it:

```java
i.setClassName(this, "com.devicehealth.app.NativeProfileActivity");
```

That keeps this branch building on its own, and the row starts working the moment that screen lands. If
the class is missing, the row says so with a toast rather than doing nothing.

## What could not be verified without a compiler

1. `WatchService.running` is a static flag inside the process: a service started outside the app can read
   as "not running" until the app opens once. The web has the same gap through its bridge.
2. The switches are drawn in code (a track and a knob), not `android.widget.Switch`: they have not been
   seen on a device.
3. `getPackageInfo(...).versionName` is the manifest's `2.9.110` (the `android/AndroidManifest.xml` header),
   not the `1.4.2` the web shows in its pill; the pill here shows the real one. If the two are meant to
   read the same, the version has to be decided in one place.
4. `R.string.set_*` are new names; a duplicate elsewhere would fail aapt and has not been checked by it.

## Wiring it in later (not done)

1. `<activity android:name=".SettingsActivity" android:exported="false" android:theme="@style/AppTheme"/>`
2. `SettingsActivity.ENABLED = true`.
3. Open it from the health screen's settings button; the back arrow returns to the health screen.
