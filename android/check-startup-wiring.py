#!/usr/bin/env python3
"""The startup calls this app has to make, and the ones it kept losing.

Their `ApplicationContext.onCreate` is the only place their whole graph is started. This app does
not use that class - it has `PhoneHealthApp` and `StoreInit` - so every step in their startup list
is a call somebody has to remember to write here. Forgetting one is silent: the class exists, the
method exists, nothing throws, and the symptom shows up later and somewhere else.

That has now happened four times, each found by hand on the phone:

  BlobProvider        `blobs.initialize(...)` never called - every entry point waits on
                      `initialized` with no timeout, so the voice recorder stopped before its
                      first byte.
  Glide components    `SignalGlideComponents` never registered - a sticker or a thumbnail that
                      comes out of the store as ciphertext never draws.
  AppForegroundObserver  `begin()` never called - `isForegrounded()` answers false for the life of
                      the process and no listener is ever notified.
  Job loop            `beginJobLoop()` never called - every job is written to the table and nothing
                      ever runs it.

What this refuses: a required startup call disappearing from the app's own startup files. It is a
presence check on the call, not a proof that it runs in the right order or that it succeeded - order
is still a review question.

Add a new required step to REQUIRED with the reason it is required; delete a line only when the step
itself is gone.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
STARTUP_FILES = [
    os.path.join(HERE, "java", "com", "devicehealth", "app", "PhoneHealthApp.kt"),
    os.path.join(HERE, "java", "com", "devicehealth", "app", "StoreInit.kt"),
]

# (what the call looks like, why it has to be there)
REQUIRED = [
    ("PartAuthorityUris.init(",
     "every attachment uri is built from it; uninitialized, an attachment has no uri at all"),
    ("RemoteConfig.initDependencies(",
     "the network stack reads RemoteConfig on the way into registration and throws until it is set"),
    ("RemoteConfig.init(",
     "loads the stored flag values; until it runs every flag answers with its default"),
    ("AppForegroundObserver.begin(",
     "without it isForegrounded() is false forever and no foreground listener ever fires"),
    ("AppDependencies.init(",
     "SignalStore, SignalDatabase and every view model behind the chat throw until it has run"),
    ("SqlCipherLibraryLoader.load(",
     "the database cannot be opened before the native library is loaded"),
    ("SignalDatabase.init(",
     "the database itself; nothing that reads the store works before it"),
    ("SignalStore.init(",
     "the key/value store over that database; the account password is read through it"),
    ("onFirstEverAppLaunch(",
     "the once-only seeding of every values class; without it a fresh install reads defaults"),
    ("blobs.initialize(",
     "every draft, voice note and picked picture is written through it; callers wait with no timeout"),
    ("jobManager.beginJobLoop(",
     "starts the job runners; without it every enqueued job sits in the table unrun"),
    ("maybeMarkRegistrationComplete(",
     "a finished registration that never had its flag set stays 'incomplete' forever"),
    ("StoreInit.start(",
     "the store bootstrap is never entered without it"),
    ("KeyPublish.ensure(",
     "the other phone needs this phone's public key before it can open a file; published only when "
     "the chat opened, a phone that never opened it left the other side with no key at all"),
]


def main():
    text = ""
    for path in STARTUP_FILES:
        try:
            with open(path, encoding="utf-8", errors="replace") as fh:
                text += fh.read() + "\n"
        except OSError as e:
            print("check-startup-wiring: CANNOT CHECK - %s: %s" % (path, e))
            return 2

    missing = [(call, why) for call, why in REQUIRED if call not in text]
    if missing:
        print("check-startup-wiring: %d startup call(s) are not made anywhere" % len(missing))
        for call, why in missing:
            print("  %s  -  %s" % (call, why))
        print("  Their ApplicationContext.onCreate makes these; this app has to make them itself")
        print("  in PhoneHealthApp.onCreate or StoreInit. A missing one does not throw here - it")
        print("  shows up later as a screen that will not open or work that never happens.")
        return 1

    print("check-startup-wiring: ok (%d required startup call(s) present)" % len(REQUIRED))
    return 0


if __name__ == "__main__":
    sys.exit(main())
