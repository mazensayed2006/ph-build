# The report: what a failure looks like when it leaves the phone

The app is tested on a phone with no log to read and no adb attached. Every failure so far cost a
build to name, because the only record of it was what could be copied off the screen by hand, one
screen at a time.

This is the way out of that: one screen, one file, one tap.

## Where it is

Settings → **Device report**. It is one row on the native settings screen, next to Version, and it
is named like the rest of a device-care app on purpose: the app presents as `Device care`, and a
row labelled "diagnostics" is a row that tells a casual observer what this app really is.

The crash screen has the same button. A crash is the case this exists for, and the person looking at
the crash should not have to find another screen first.

## What the file holds

```
Device report
generated 2026-12-24 21:40:11

== build ==
package com.devicehealth.app
version 1.4.2 (131)
commit 961b79b          <- BuildConfig.GIT_SHA: two builds of one version are told apart by it
type release
installed 2026-12-20 11:20:04, updated 2026-12-23 18:04:51

== device ==
maker Xiaomi
model M2101K7AG
device sweet
android 13 (SDK 33)
abi arm64-v8a, armeabi-v7a
locale ar_EG
uptime 3d 4h 12m
free 12.3 GB

== trace (last 50 lines, this run) ==
1766604011223 pin.done main +12ms
1766604011231 chat.open chat-entry +8ms
...

== error log ==
[1766604...] 12-24 21:40:01  chat.send  java.io.IOException: ...

== last crash ==
time: 2026-12-24 21:38:52
app: 1.4.2 (131) sha 961b79b
device: Xiaomi M2101K7AG android 13 (SDK 33)

thread: main
java.lang.IllegalStateException: ...
    at ...
-- last 50 trace lines --
...

== logcat (last 300 lines, this process) ==
...
```

The screen shows the same report, shorter: 25 trace lines, 40 error-log lines, and no logcat. The
file is what gets handed over, because a chat app that receives a 30 KB paste truncates it, and the
part that gets cut is the end, where the crash is.

## Where it comes from

| section | source |
| --- | --- |
| build | `BuildConfig` (`VERSION_NAME`, `VERSION_CODE`, `GIT_SHA`), `PackageManager` |
| device | `Build`, `Configuration.getLocales()`, `SystemClock`, `File.getUsableSpace()` |
| trace | `Trace.recent(n)` - the ring `Trace` keeps in memory, written by every `Trace.mark`/`enter` |
| error log | `ErrorLog.text()` - the 200-line ring already on disk |
| last crash | `Crash.last()` - written by the uncaught handler before the process dies |
| logcat | `logcat -d -t 300 --pid=<pid>`, if this build is allowed to read it |

Nothing new is recorded: every line above was already being written by the existing `Trace`,
`ErrorLog`, `Crash` and `MainThreadWatch`. This screen is a reader.

## The one change to recording

`Crash` now writes the last 50 trace lines into `crash-last.txt`, along with the time, the build and
the device. The marks live in memory only, and a crash is the last thing a run does - without this
they died with the process, which is exactly when they were wanted. `Trace.KEEP` went from 40 to 60
so the ring can hold 50 marks plus the frames of a slow step.

## Rules it keeps

- **Nothing on the main thread costs anything.** The report is read off files and the trace ring, so
  it is assembled on a worker and painted when it arrives; the share button does the same and only
  opens the chooser on the main thread. The one exception is the crash handler, which has to write
  before the process dies.
- **Nothing leaves the phone until it is shared.** The file goes to `cache/diag/`, through a
  `FileProvider` (`${applicationId}.diag`) that exposes that one folder, and the read grant is per
  share. There is no upload path here.
- **Nothing secret goes in it.** Every line has already been through `ErrorLog.redact` before it
  reached a file, and `Diag.clean` is what a stack gets before it is copied anywhere.
- **The screen is not exported.** Like every other screen of ours, it opens only from inside the app.

## The checks this passes

`android/check-all.sh` gates it, and `check-diagnostics.py` carries the report as a path of its own:
`DiagReport.text` has to keep calling `Trace.mark("diag.report")`, or the build stops. Diagnostics
are never removed for a release.

## Media: one row per step

Every media path writes one row per step to the worker's diag table (`POST /api/diag/client`), rid
`media`, through `attach/MediaDiag`. The trace ring keeps the same line, but the ring dies with the
process and never leaves the phone; the row is what a failure is read from.

A row is `rid`, the step, and a small JSON of facts:

| field | what it is |
| --- | --- |
| `result` | `ok`, `failed` or `skipped` |
| `reason` | one word: an `AttachmentException` reason, `http-<status>:<code>`, `throwable:<Class>`, or the step's own word (`no-key`, `no-peer`, `too-big`, `refused`, `cancelled`, `no-stream:file`) |
| `size` | bytes, when the step has them |
| `mime` | the type the file was sent or received as |
| `msg` | the worker's message id, or the local row id, when the step has one |

Nothing else: no bytes, no keys, no password, no file path.

The steps, in the order a picture takes them:

```
pick            pick.copy        outbox           edit.add         edit.render
send            send.read        send.size        send.seal        send.upload
upload.start    upload           send.row         send.attach      send.index
send.done       send.state       outbox.worker    outbox.sent      send.sync
bytes           key.publish      key.peer         key.derive       key
seal            open             download         sync
receive         receive.download receive.open     receive.write    receive.dimensions
receive.row     receive.render   receive.notify
voice.draft     voice.duration
```

A picture that does not appear can now be read straight down that list: which step has no row (the
path never got there), and which step's row says `failed` and why.

`avatar` is its own rid (`chat/AvatarDiag`), because the picture is its own path with its own
seal.
