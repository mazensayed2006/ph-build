# Native settings screen

`NativeSettingsActivity` is the page's settings screen (src/index.html lines 157-179) and its
handlers, native: the two switches, the appearance row, the monitoring service row with its fix
row, the version, the database row and the about button. It is **the screen the app uses**: the page's settings button (`#sysMore`) calls
`openNativeSettings()` on the bridge, `NativeSettings.ENABLED` is `true`, and the activity is
declared in `AndroidManifest.xml`. A browser has no bridge, so the page paints its own screen
there.

Nothing about how the app behaves changes here. The switches write the same two keys the page
writes, the monitoring row asks the same questions the page asks through the bridge, and the two
fix buttons open the same system screens the page opens.

## The rows

| row | what it does |
|---|---|
| تنبيهات الجهاز / Device alerts | writes `ph_notif` `'1'`/`'0'`, starts or stops `WatchService`, asks for `POST_NOTIFICATIONS` on API 33+ |
| التحسين التلقائي / Auto optimisation | writes `ph_auto` `'1'`/`'0'` |
| المظهر / Appearance | reads the phone's `uiMode`, shows داكن / فاتح - the row's own subtitle says it follows the system setting |
| اللغة / Language | `Locale.getDefault()`, named in its own language. Display only: the app follows the device, like the appearance row |
| خدمة المراقبة / Monitoring service | شغالة / محتاجة ضبط / —, from the same four facts the bridge reports |
| محتاجة ضبط (only when it does) | the reason and the fix: open notification settings, open battery settings, or start the service |
| الإصدار / Version | `BuildConfig.VERSION_NAME (VERSION_CODE)`, and the full name on a tap - the page's own disguise (src/app.js lines 10756-10768) |
| قاعدة البيانات / Database | static, as the page has it: متزامنة مع الجهاز / محدّثة |
| عن التطبيق / About | the page's toast |

## The keys, and the service

`ph_notif` and `ph_auto` live in the page's own `localStorage`, so they are read and written
through `WebStorage` for the app's origin. `ph_notif` off means the page will not call `startWatch`
on its next load either (`src/app.js` line 678), so the two screens agree.

Starting the service is the page's `startWatch` bridge call, done natively: the token and base into
the `ph` preferences, then the foreground service and the drain alarm. Stopping it is the page's
`stopWatch`: `stopService`.

The monitoring row uses the same four answers `MainActivity.health()` gives (lines 2343-2368):
notifications enabled and permitted, the battery exemption, whether the service is running, and how
long ago the drain alarm last ran. `healthIssue()` (src/app.js lines 691-708) decides the same way,
in the same order: notifications first, then the battery exemption, then the service. The service
sentence is the page's: the "~9 minutes" one while the alarm is fresh (20 minutes or less), the
"will be late" one otherwise.

## What it does not do

* It does not ask for the background/battery exemption on its own the way the first `startWatch`
  does (`askBackgroundPermission`, MainActivity lines 2651+): that dialog belongs to the main
  screen, and the fix row here opens the system screen instead.
* The page's notification row also re-registers web push (`ensurePush`); on this phone the
  notification comes from `WatchService`, so there is nothing to register.
* `build 212` in the page is a fixed string; here the number is the package's real `versionCode`.
