#!/usr/bin/env bash
# Everything that has to be true before a push to this repo. Each of these has cost a four-minute CI
# run at least once: a duplicate resource, a class declared in two layers, a forwarder with no
# resource, a resource with no forwarder, and a navigation destination naming a class that does not
# exist. None of them takes a second to check.
#
# Runs from any working directory: every path is resolved against this script's own location.
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$HERE" || exit 1
fail=0

need() {
  if [ ! -f "$HERE/$1" ]; then
    echo "MISSING $1 in $HERE"
    echo "  This checkout is sparse: the guard scripts are in the repository but not on disk."
    echo "  Run: git sparse-checkout disable   (or add android/ to the sparse set), then retry."
    exit 2
  fi
}

for f in add-r-forwarders.py prune-r-forwarders.py check-res-dups.py check-dup-classes.py check-nav-destinations.py check-databinding-namespace.py check-res-references.py check-r-forwarders-resolve.py check-java-braces.py check-skip-worktree.py check-phantom-deletions.py gen-r-bridges.py rnames.py check-notification-channels.py check-notification-words.py check-notification-icons.py check-accessibility-words.py check-jvm-name-clash.py check-main-thread.py; do
  need "$f"
done

run() {
  echo "--- $*"
  "$@" || fail=1
}

python3 "$HERE/add-r-forwarders.py" --apply >/tmp/arf.log 2>&1 || { echo "add-r-forwarders failed"; cat /tmp/arf.log; fail=1; }
grep -q '^0 total' /tmp/arf.log || { echo "forwarders added; review them:"; cat /tmp/arf.log; }

R_FILES="glue/org/thoughtcrime/securesms/R.kt glue/org/signal/core/ui/R.kt glue/org/signal/appsettings/R.kt glue/org/signal/mediakeyboard/R.kt glue/org/signal/mediasend/R.kt glue/org/signal/mediaviewer/R.kt glue/org/signal/registration/R.kt glue/org/signal/signallogin/R.kt"

run python3 "$HERE/normalize-r-forwarders.py" --apply
run python3 "$HERE/prune-r-forwarders.py" $R_FILES --apply
# a bridge that is behind its call sites is a compile error the next build pays for
run python3 "$HERE/gen-r-bridges.py"
run python3 "$HERE/check-sourcedirs.py"
run python3 "$HERE/check-nav-destinations.py"
run python3 "$HERE/check-skip-worktree.py"
run python3 "$HERE/check-phantom-deletions.py"
run python3 "$HERE/check-res-references.py"
run python3 "$HERE/check-jvm-name-clash.py"
run python3 "$HERE/check-notification-channels.py"
# a notification is the one surface he cannot control: it must never name the messenger
run python3 "$HERE/check-notification-words.py"
# the mark beside it, not just the words: a lock screen shows both
run python3 "$HERE/check-notification-icons.py"
# and what the screen reader says about a control: heard out loud, never on a screen of its own
run python3 "$HERE/check-accessibility-words.py"
run python3 "$HERE/check-r-forwarders-resolve.py"
run python3 "$HERE/check-databinding-namespace.py"
# a runBlocking in our own code parks whatever thread runs it, and on the main thread that is
# the freeze that took 270 seconds and named nothing
run python3 "$HERE/check-main-thread.py"
run python3 "$HERE/check-java-braces.py"
run python3 "$HERE/check-res-dups.py"
run python3 "$HERE/check-dup-classes.py"
# a link out to the product this app is dressed up as is a leak a string sweep cannot see
run python3 "$HERE/check-brand-urls.py"
# a marker left in an xml or md file builds fine and ships
run python3 "$HERE/check-conflict-markers.py"
# an activity that exists and no <activity> names is a button that does nothing
run python3 "$HERE/check-declared-components.py"
# the same rule for the rest of the tree: every class code names in an explicit Intent, a
# ComponentName or a PendingIntent has to be declared, or the tap throws ActivityNotFoundException
# (Settings -> color & wallpaper, Dec 24: PassphraseCreateActivity was named and never declared)
run python3 "$HERE/check-explicit-components.py"
# the release APK is 220 MB only because libsignal's desktop and testing natives are excluded
run python3 "$HERE/check-packaging-natives.py"
# a sealed Route with a `when` that misses a member is a build failure minutes later
run python3 "$HERE/check-route-exhaustive.py"
# `by` needs an operator import whose name never appears in the file
run python3 "$HERE/check-delegate-imports.py"
# a colour written in code cannot follow their theme
run python3 "$HERE/check-hardcoded-colors.py"
# desugaring is a flag and a dependency; one without the other is a build error
run python3 "$HERE/check-desugaring.py"
run python3 "$HERE/check-kotlin-comments.py"
# a number in a log line or an exception message is a number in logcat and in every crash
# report: it belongs in the store and on the screen, nowhere else
run python3 "$HERE/check-phone-logs.py"
# a colour named at a use site and never forwarded by the bridge is ten javac errors
run python3 "$HERE/check-color-refs.py"
# a dropped forwarder must take its @JvmField with it, or Kotlin refuses the whole file
run python3 "$HERE/check-jvmfield.py"
# the Worker's own handlers on SQLite in memory: the dashboard's 47 checks and the username flow.
# A box without node says so instead of pretending the tests passed.
if command -v node >/dev/null 2>&1; then
  # every suite in test/, by name, so a new one is never left out of the run: the identity, pairing,
  # cycle, ratchet, recovery and webauthn suites all import the built worker
  for suite in "$HERE"/../test/*.test.mjs; do
    run node --experimental-sqlite "$suite"
  done
  # the one-message proof, offline. It ran in a GitHub Actions workflow, and that workflow reported
  # a failure on every push without ever starting a job (the account cannot start jobs), so the
  # workflow is gone and the proof runs here - where a red result is a red build, not an email.
  run node "$HERE/../bridge/test/e2e.mjs"
else
  echo "--- node is not on this box: the Worker tests did not run"
fi
run python3 "$HERE/check-stub-fields.py"
run python3 "$HERE/check-javac-stubs.py"
run python3 "$HERE/check-stub-observers.py"
run python3 "$HERE/check-i18n.py"
run python3 "$HERE/check-preaccount-account.py"
# the chat's identity is the server session, not the APK, and a mismatch never wipes the store
run python3 "$HERE/check-identity.py"
# a build with no zk group parameters parsed them on the way to a chat, and the chat said
# "not ready (registration: AssertionError ...)" for every attempt
run python3 "$HERE/check-zkgroup-params.py"
# registration demanded a verification session this server never issues, and the chat said
# "not ready (registration: UnknownError)" for every attempt
run python3 "$HERE/check-registration-nosms.py"
# every Signal URL in this build is the bridge, and it was handed Signal's own one-CA trust store:
# every request died at the handshake with "Trust anchor for certification path not found"
run python3 "$HERE/check-bridge-trust.py"
# the other half of the same failure: the host the APK ships with answers HTTPS to a default trust
# context. A box with no route to the internet says so and moves on.
run python3 "$HERE/check-bridge-tls.py"
# two builds of the same version are the same string on a phone unless the commit is on the screen:
# a failure that names no build cannot be matched to the source it came from
run python3 "$HERE/check-build-stamp.py"
# org.json answers the string "null" for a JSON null, and that string was sent as a Basic username:
# the registration came back 400 and read like a session-id problem
run python3 "$HERE/check-json-nulls.py"
# a JobManager built off the main thread ran its init inline inside its own constructor, and the
# lazy that builds it re-entered until the stack died (cycle JobManager.lambda$new$1 x437)
run python3 "$HERE/check-jobmanager-init.py"
# every path reports itself, and the inventory fails the build when one stops (his rule, 2026-12-24:
# diagnostics are never removed, and a new subsystem without one is a red build)
run python3 "$HERE/check-diagnostics.py"
# the chat died on its first frame because a font the code names was not in the APK, and the
# call that reads it throws: every named font must be there, and every read goes through Fonts.load
run python3 "$HERE/check-font-assets.py"
run python3 "$HERE/check-no-external-support.py"
# an entry point that hands back an empty Intent is a button that does nothing
run python3 "$HERE/check-dead-intents.py"
# an upload that was repeated lands as "app (2).js" beside the real one and nothing notices
run python3 "$HERE/check-stray-filenames.py"
run python3 "$HERE/check-xml-refs.py"
run python3 "$HERE/check-style-attrs.py"
run python3 "$HERE/check-local-helpers.py"
# a call on a proto builder that the generated code does not have (`file` where Wire writes `file_`)
# is a compile error the build finds seven minutes later; this finds it here
run python3 "$HERE/check-wire-builders.py"
run python3 "$HERE/check-recovery-wiring.py"
run bash "$HERE/check-java-compile.sh"
# javac in the line above only reaches the files the stubs cover; MainActivity is not one of them,
# and a missing import there cost a full build ("cannot find symbol: variable Toast"). This reads
# every file in java/ and refuses a capitalised name used as a type without an import.
run python3 "$HERE/check-unimported-types.py"
# a ported singleton nobody initializes is a crash far from its cause: RemoteConfig was never
# given its dependencies, and the chat reported it as "The chat is not ready yet (registration:
# UninitializedPropertyAccessException: lateinit property dependencies has not been initialized)"
run python3 "$HERE/check-singleton-init.py"
# a startup step their ApplicationContext made and this app has to make itself; forgetting one is
# silent until a screen or a job that depends on it does nothing
run python3 "$HERE/check-startup-wiring.py"
# a static initializer that reads the key/value store: a cold start loads the class before the store
# exists, the JVM never retries it, and every later load is a NoClassDefFoundError
run python3 "$HERE/check-static-init-store.py"
# a ServiceId constant serialized through libsignal can answer null; one of them is written while a
# fresh install's database is being created, and that leaves setup dead (PH-1B14)
run python3 "$HERE/check-service-id-constants.py"
# the other half of the same lost build: a class of ours declared package-private and called from
# a layout that names a view class nobody ported is an InflateException on the first tap: the "+"
# button looked dead until `ButtonStripItemView` was replaced, and the stack named the layout
run python3 "$HERE/check-layout-classes.py"

# a menu row or a screen row with nothing behind it is a tap the user makes and nothing answers
run python3 "$HERE/check-dead-rows.py"

# a long press row or a selection row whose action is a comment is the same dead tap: "view sticker
# pack" was offered on every sticker message while its function was empty
run python3 "$HERE/check-chat-actions.py"

# Kotlin in another package ("cannot access 'NativeHealth': it is package-private")
run python3 "$HERE/check-public-cross-package.py"
# the failure that repeated three times: a symbol removed and a reference to it left behind, in a
# file nothing here compiles ("cannot find symbol: variable ID_MSG")
run python3 "$HERE/check-dangling-members.py"

# THE JVM HARNESS, on the tree as it is: every layout inflated, every declared activity launched,
# every navigation graph walked, the send path built with fakes. It is the half the checks above
# cannot do - they read the source, this runs it - and it catches the four bugs that reached the
# phone one at a time: an InflateException from a layout naming a class nobody ported, an
# ActivityNotFoundException from a screen the manifest never declared, a settings row wired to an
# action that does not exist (no crash, no log, a dead button), and a tree that does not compile.
#
# It needs a JDK, an Android SDK and Gradle 9.6. A box without them says so rather than pretending
# the tests passed; PH_SKIP_HARNESS=1 skips it on purpose, and ci/merge-gate.sh is the other way in.
if [ "${PH_SKIP_HARNESS:-}" != "1" ]; then
  if command -v gradle >/dev/null 2>&1 &&
     { [ -d "${ANDROID_HOME:-/nonexistent}" ] || [ -d "${ANDROID_SDK_ROOT:-/nonexistent}" ] ||
       [ -d "$HOME/android-sdk" ] || [ -d /home/codespace/android-sdk ]; }; then
    run bash "$HERE/harness.sh" --quiet
  else
    echo "--- no gradle or Android SDK on this box: the JVM harness did not run"
  fi
fi

if [ "$fail" -ne 0 ]; then
  echo "STOP: fix the above before pushing."
  exit 1
fi
echo "all checks passed."

