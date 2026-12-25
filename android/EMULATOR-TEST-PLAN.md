# Trying the APK in a browser, before he is asked to

He cannot install it himself. So the proof that the build works has to come from us: an Android
phone in a browser, the APK on it, and a screenshot of every step. Nothing goes to him until that
exists.

This is the plan, ready before the APK is.

## What has to be proven, in this order

| # | step | what counts as proof |
| --- | --- | --- |
| 1 | the APK installs | the launcher shows "Device Health", no "app not installed" |
| 2 | it opens | the health screen, not a white screen, not a crash dialog |
| 3 | an account signs in | the sign-in screen accepts a username and password and lands on the health screen |
| 4 | the screens move | settings, the profile, the chat each open without a crash |
| 5 | a message is sent | the message appears in the thread, with its tick |

Every step gets its own screenshot in `/downloads/apk-shots/`, named `NN-step.png`. A crash is
recorded with its logcat line and the screen it died on, not just "it crashed".

## The routes, in the order they will be tried

### 1. Appetize.io, free plan (the first choice)

A real Android emulator in a browser tab, reachable with a link, no install anywhere.

- **Free plan**: one user, 2 active devices, **30 minutes a month** (appetize.io/pricing, read
  2026-12-22). Uploading a build and sharing its link are part of every plan (docs.appetize.io).
- **What the 30 minutes buys**: install ~1.5, first launch ~1, sign-in ~2, screen tour ~3, one
  message ~1.5. About 10 minutes for a full pass, so two more attempts fit.
- **How**: account → upload `app-release.apk` → pick a device (Pixel 7, Android 13) → open the
  session → do the five steps above → screenshot each one.
- **The catch**: it needs an account. Someone's address has to own it. That is a question for main,
  not a decision to take here.

### 2. Firebase Test Lab, Robo (free, and it runs itself)

Not interactive, but it answers the question that matters most: **does it install and open without
crashing**. Robo crawls the app on its own, and the report carries screenshots, a video and logcat.

- **Spark plan (no cost)**: 10 test runs a day on virtual devices (firebase.google.com/docs/test-lab,
  read 2026-12-22).
- **How**: a Google Cloud project, `gcloud firebase test android run --type robo --app app-release.apk`
  → a Test Lab report with the crawl's screenshots and any crash.
- **Why it is second**: it cannot type a password or send a message, and it needs a Google account
  with a project behind it. It is the cheapest crash check and it needs no minutes.

### 3. If both are shut (fallbacks, in order)

| route | what it gives | what it costs |
| --- | --- | --- |
| BrowserStack App Live | a real device in a browser, interactive | a trial, one time, 100 minutes |
| Genymotion Cloud (SaaS) | a browser emulator | paid, ~$0.05/min |
| Sauce Labs real device cloud | interactive | trial only |

## What is not possible here

An emulator on this machine is not one of the routes: there is no `/dev/kvm`, one core and 1 GB of
RAM, so `qemu` would run a phone at a few frames a second if it started at all. Cloud only.

## State of the APK today

`android/app/build/outputs/apk/release/app-release.apk` exists (24.7 MB, 2026-12-21 16:18) but it
was packaged **before** the last day of fixes, so it is not the build to test. The run starts when a
build from the current head packages an APK, and the APK is copied here with its head hash in the
name so the proof and the commit cannot drift apart.

## What main has to settle before step 1

1. **Whose account uploads to Appetize** - a fresh address made for this, or one he already has.
2. **Whether the 30 free minutes are the budget**, or a paid plan is allowed if a pass needs more
   than one attempt.
