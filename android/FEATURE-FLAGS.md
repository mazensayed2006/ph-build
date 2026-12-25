# Feature flags — switching an area off without a new build

**What this is.** One small JSON object, read by the app, that decides whether each of seven areas of
the ported Signal UI is allowed to open. Turn an area off and the screen closes itself with a short
"not available right now"; turn it back on and it opens as before. Neither one needs an APK, a
reinstall, or a cable.

**Why.** The port is switched on one screen at a time and a screen that misbehaves shows up on the
phone as a crash. Before this, the only cure was another build: an hour of CI for a one-line fix,
and a broken app in the meantime. A flag is the stopgap that fits between "he found a crash" and
"a fixed build is on his phone".

---

## The one rule

**A flag that cannot be read is ON.**

Every failure path ends at "enabled": no network, no cached answer, a body that is not JSON, a key
that is not a boolean, a local file edited into nonsense, a worker that has not been deployed yet.
Nothing here can switch a working screen off by accident. The only things that turn an area off are
a boolean the worker served, a boolean in the local override file, or an override set in code.

---

## The seven flags

| flag | what it switches off | where the check is | live today |
| --- | --- | --- | --- |
| `media_editor` | the picture and video editors (crop, draw, trim) | `MediaEditActivity`, `EditorActivity`, `VideoEditActivity` | yes |
| `media_picker` | the attach path: the picker, the camera, the send-flow host | `OurMediaSendActivity`, `MediaPickerActivity`, `CameraActivity` | yes |
| `voice_recording` | hold-to-record voice notes | `MicrophoneRecorderView` (the press itself) | yes |
| `settings_subscreens` | every settings screen, and the wallpaper picker | `NativeSettingsActivity`, `AppSettingsNavigationActivity`, `NavGraphHostActivity` (which covers `AppSettingsActivity`, `ConversationSettingsActivity`, `CallInfoActivity`, `ChatWallpaperActivity`) | yes |
| `stories` | sending to a story | `MediaSendLauncher.addToGroupStory`, `MediaSendLauncher.camera(isStory = true)` | no story screen in this build |
| `groups` | creating a group | `GroupManager.createGroup` | no group screen in this build |
| `calls` | calls | nothing yet — there is no call screen in this build | no call screen in this build |

The last three are named and read where their area would be entered, so the day the screen lands it
is already switchable. Until then they change nothing, and that is on purpose rather than a claim.

Two things no flag touches: the health page (the app's front door, `MainActivity`) and the
conversation itself. A switch that can lock him out of the app he opens every day is not a stopgap.

---

## Flipping one

### 1. For his install, from the server (no phone involved)

The worker serves the flags at `GET /api/flags` and takes writes at `POST /api/admin/flags`, behind
the same `x-key` door as the other admin routes:

```bash
curl -sS -X POST "$BASE/api/admin/flags" \
  -H "x-key: $ADMIN_KEY" -H 'content-type: application/json' \
  -d '{"media_editor": false}'
```

The answer carries the whole object back, so what was written is what the app will read:

```json
{"ok": true, "changed": 1, "flags": {"media_editor": false}}
```

Sending `true` turns the area back on. The object is stored in the worker's KV under the key
`flags`, next to the other config values, and it is the only copy.

The phone picks it up on the next app start, or within six hours if the app stays open: the refresh
runs on a background thread from `PhoneHealthApp.onCreate` and again whenever a stale check is due.
The last answer is cached, so a phone with no signal keeps the state it last heard instead of
falling back to all-on.

**This needs one worker deploy before it is live.** Until the route is deployed the app gets a 404,
logs it, and every area stays on — the safe direction, and the reason the app half of this can ship
before the worker half.

### 2. For his install, on the phone, with no server at all

Put a file on the phone and the app reads it on the next start:

```bash
cat > flags.json <<'EOF'
{"media_editor": false, "voice_recording": true}
EOF
adb push flags.json /sdcard/Android/data/com.devicehealth.app/files/feature-flags.json
```

That directory is the app's own external files directory (`getExternalFilesDir(null)`), which `adb`
can write to on a normal, non-rooted phone. The same file in the app's internal files directory
(`/data/data/com.devicehealth.app/files/feature-flags.json`) works too, and needs a debug build or
root. The external file wins over the internal one.

Only real booleans count: `{"media_editor": "false"}` with the quotes is ignored, not obeyed. Delete
the file, or remove the key, to go back to the server's answer.

### 3. In code, for a build being tested

```kotlin
FeatureFlags.setOverride(context, FeatureFlags.MEDIA_EDITOR, false)   // this install only
FeatureFlags.clearOverride(context, FeatureFlags.MEDIA_EDITOR)         // back to the server
```

Useful from a diagnostics screen or a test; nothing in the UI calls it today.

### Which answer wins

1. the local override file (external, then internal)
2. the override in shared preferences (`setOverride`)
3. the last answer the worker gave (cached in shared preferences, `ph_flags`)
4. ON

---

## Where the code is

| file | what it is |
| --- | --- |
| `android/java/com/devicehealth/app/FeatureFlags.java` | the store: the seven names, the four sources, the refresh, `isEnabled` / `blocked` / `guard` |
| `android/java/com/devicehealth/app/PhoneHealthApp.kt` | `FeatureFlags.install(this)`, once, at app start |
| `src/api.js` | `GET /api/flags` and `POST /api/admin/flags`, `readFlags`, the `FLAG_NAMES` list |
| `android/res/values/feature_flags.xml`, `android/res/values-ar/feature_flags.xml` | the one sentence a switched-off area says, in both languages |

Two shapes of check, and which to use:

- **`FeatureFlags.guard(this, FLAG)`** — in an activity's `onCreate`, right after `super.onCreate`,
  before it builds anything. Returns `true` when the screen is switched off, having already shown the
  toast and called `finish()`. The caller returns. This is the one to reach for: whichever way the
  screen was opened, a switched-off screen never gets the chance to crash.
- **`FeatureFlags.blocked(context, FLAG)`** — inside a screen that stays open, where the press is the
  entry point (the microphone). Returns `true` when the area is off, having shown the toast. The
  caller returns early. The press is consumed, so the button is never dead.

Both write a line to the trace (`flags.off.<name>`, `flags.fetch.ok.<n>`, `flags.file.<name>`), so
the diagnostics screen can say which switch was hit and whether the refresh ever landed.

One trap, and the reason `settings_subscreens` is checked in `NavGraphHostActivity` rather than in
each settings activity: a `NavGraphHostActivity` inflates its navigation graph inside
`super.onCreate`, so a check placed after it has already built the screen it was meant to stop. The
check sits before the inflation, and calls `super.onCreate` itself first — an activity that never
calls through to `super.onCreate` ends in a `SuperNotCalledException`, which is a crash of our own
making.

---

## What this does not do

- No per-user or per-device targeting: one object, every install.
- No gradual rollout, no percentages, no metrics. A flag is a switch, not a release process.
- No flag can hide the health page or the chat.
- Nothing here is a fix. A flag buys the time between a crash and the build that removes it; the
  area stays off until somebody looks at it.
