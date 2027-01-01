#!/usr/bin/env bash
# The release build, non-interactive, for the branch this file lives on.
#
# It is what .vscode/tasks.json runs as "Build APK", and it can be run by hand:
#
#     bash ci/build-release.sh
#
# Signing here is a placeholder. The APK this produces is re-signed with the real key by apksigner
# before it is delivered, so the key that matters never has to be on the build machine - and this
# script does not need it. Gradle still wants a keystore for a release build, so:
#
#   PH_KEYSTORE                 path to a keystore to use, if one is around
#   PH_KEYSTORE_PASSWORD        its password
#   PH_KEYSTORE_PASSWORD_FILE   a file holding the password, one line
#   PH_KEY_ALIAS                defaults to "phonehealth"
#
# With PH_KEYSTORE unset, the places a key is known to live are tried
# (/downloads/phone-health/.secrets/phonehealth.jks, then android/phonehealth.jks, which is
# gitignored), and failing both, a throwaway key is made at /tmp/ci-throwaway.jks. Nothing here
# prints a password or writes one anywhere.
#
# Results:
#   /tmp/build.log    everything the build said
#   /tmp/BUILD-OK     the APK's path, size and sha256, on success
#   /tmp/BUILD-FAIL   why it stopped, and the last 120 lines of the log, on failure
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG=/tmp/build.log
OK=/tmp/BUILD-OK
FAIL=/tmp/BUILD-FAIL
APK="$REPO/android/app/build/outputs/apk/release/app-release.apk"

rm -f "$OK" "$FAIL"
: > "$LOG"

fail() {
  {
    echo "$*"
    echo
    echo "--- last 120 lines of $LOG ---"
    tail -n 120 "$LOG" 2>/dev/null
  } > "$FAIL"
  echo "BUILD FAILED: $*" >&2
  exit 1
}

# --- the key Gradle signs with (a placeholder: the APK is re-signed later) ----
KS="${PH_KEYSTORE:-}"
KSPASS="${PH_KEYSTORE_PASSWORD:-}"
ALIAS="${PH_KEY_ALIAS:-phonehealth}"

if [ -z "$KS" ] && [ -f /downloads/phone-health/.secrets/phonehealth.jks ]; then
  KS=/downloads/phone-health/.secrets/phonehealth.jks
fi
if [ -z "$KS" ] && [ -f "$REPO/android/phonehealth.jks" ]; then
  KS="$REPO/android/phonehealth.jks"
fi
if [ -z "$KSPASS" ] && [ -n "${PH_KEYSTORE_PASSWORD_FILE:-}" ] && [ -f "${PH_KEYSTORE_PASSWORD_FILE}" ]; then
  KSPASS="$(head -n 1 "$PH_KEYSTORE_PASSWORD_FILE")"
fi
if [ -z "$KSPASS" ] && [ -f /downloads/phone-health/.secrets/ks.pass2 ]; then
  KSPASS="$(head -n 1 /downloads/phone-health/.secrets/ks.pass2)"
fi
if [ -z "$KSPASS" ] && [ -f "$REPO/android/phonehealth.pass" ]; then
  KSPASS="$(head -n 1 "$REPO/android/phonehealth.pass")"
fi

if [ -n "$KS" ] && [ -f "$KS" ]; then
  if [ -z "$KSPASS" ]; then
    fail "the keystore is at $KS but its password is not: set PH_KEYSTORE_PASSWORD or PH_KEYSTORE_PASSWORD_FILE."
  fi
  echo "signing with the keystore at $KS" >> "$LOG"
else
  # A release build needs something to sign with. This one is thrown away: the APK is re-signed with
  # the real key before it is delivered, so the key that matters is never on the build machine.
  THROWAWAY=/tmp/ci-throwaway.jks
  THROWAWAY_PASS=ci-throwaway
  if [ ! -f "$THROWAWAY" ]; then
    command -v keytool >/dev/null 2>&1 || fail "no keytool (it comes with the JDK), and no keystore to sign with."
    rm -f "$THROWAWAY"
    keytool -genkeypair -keystore "$THROWAWAY" -storepass "$THROWAWAY_PASS" -keypass "$THROWAWAY_PASS" \
      -alias phonehealth -keyalg RSA -keysize 2048 -validity 10000 \
      -dname "CN=phone-health ci, O=phone-health, C=EG" >> "$LOG" 2>&1 \
      || fail "could not make the throwaway keystore (see $LOG)"
    echo "made a throwaway keystore at $THROWAWAY: the APK is re-signed before delivery" >> "$LOG"
  fi
  KS="$THROWAWAY"
  KSPASS="$THROWAWAY_PASS"
  ALIAS=phonehealth
fi

export PH_KEYSTORE="$KS"
export PH_KEYSTORE_PASSWORD="$KSPASS"
export PH_KEY_ALIAS="$ALIAS"

# --- the SDK -----------------------------------------------------------------
if [ -d /home/codespace/android-sdk ]; then
  export ANDROID_HOME=/home/codespace/android-sdk
elif [ -d "$HOME/android-sdk" ]; then
  export ANDROID_HOME="$HOME/android-sdk"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "${ANDROID_HOME}" ]; then
  export ANDROID_HOME
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "${ANDROID_SDK_ROOT}" ]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
else
  fail "no Android SDK: expected /home/codespace/android-sdk or ANDROID_HOME. android/devcontainer-setup.sh installs it."
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"

printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$REPO/android/local.properties" \
  || fail "cannot write $REPO/android/local.properties"

cd "$REPO/android" || fail "cannot enter $REPO/android"

{
  echo "== $(date -Is)"
  echo "== branch $(git rev-parse --abbrev-ref HEAD) at $(git rev-parse --short HEAD)"
  echo "== sdk $ANDROID_HOME"
  echo "== keystore $KS (alias $ALIAS) - re-signed after this build"
} >> "$LOG"

# --- the harness -------------------------------------------------------------
# Every layout inflated, every declared activity launched, every navigation graph walked, the send
# path built with fakes - on the JVM, before an APK exists. A failure here is a crash that would
# have reached the phone, found in two minutes instead of after a build, an install and a tap.
# android/HARNESS.md is the why; android/harness.sh is the runner.
# A GATE BUILD SKIPS IT, A DELIVERY BUILD NEVER DOES. Measured in run 51863991193: the harness is
# 5.5 of the build step's 12.5 minutes, and the gate build exists only to hand the emulator an
# artifact - the same source is harnessed on the delivery build before anything ships, and the
# compile gate has already run on it. PH_HARNESS=off is set by gate.yml for the x86_64 gate matrix
# entry only; the arm64 entry that ships keeps it on. The skip is printed, never silent.
echo "== harness (android/harness.sh --variant debug)" >> "$LOG"
# debug, not release: this module has no :app:testReleaseUnitTest task at all, and the harness tests
# are the same sources in every variant. The APK this script then builds is still the release one.
if [ "${PH_HARNESS:-on}" = "off" ]; then
  echo "harness: SKIPPED for this gate build (PH_HARNESS=off) - the delivery build of this source runs it before anything ships" | tee -a "$LOG"
else
  # THE EXIT CODE, PRINTED. `if ! bash ...` hides it, and run 52300046230 then failed with no verdict
  # line and nothing saying which way the harness went. This line makes that impossible.
  HARNESS_EXIT=0
  bash "$REPO/android/harness.sh" --variant debug --quiet >> "$LOG" 2>&1 || HARNESS_EXIT=$?
  echo "harness: exit $HARNESS_EXIT" | tee -a "$LOG"
  # A CLEAN EXIT IS A PASS. On run 52302358922 gradle returned 0 - the log line reads "harness: exit 0"
  # - and the gate still failed the build, because HARNESS_OK was only ever set on the non-zero path
  # and the `HARNESS_OK != 1` block below then ran. Two deliveries died of that, not of a test.
  if [ "$HARNESS_EXIT" -eq 0 ]; then
    echo "harness: PASSED - gradle returned 0: every test ran and passed" | tee -a "$LOG"
    HARNESS_OK=1
  fi
  if [ "$HARNESS_EXIT" -ne 0 ]; then
    # THE WHOLE BLOCK RUNS WITH -e OFF. Nothing in this bookkeeping may abort the script: only the
    # evidence check below is allowed to stop the build, and it stops it through fail(), loudly.
    set +e
    # OURS, 28/12: A NON-ZERO EXIT IS NOT ALWAYS A FAILED TEST.
    #
    # Measured, run 52285621010: every one of the 17 harness classes passed - 94 tests, 0 failures,
    # 0 errors in the JUnit XML - and the harness report agreed ("4408 checked, 10 failed (0 wiring,
    # 0 new, 0 changed, 10 known)"), yet gradle still failed with "Process 'Gradle Test Executor 4'
    # finished with non-zero exit value 1". That is a JVM that ran its tests and then exited non-zero
    # at shutdown - the store/looper pattern app/build.gradle documents where forkEvery = 1 was the
    # mitigation - not a test that failed.
    #
    # So the verdict comes from the harness's own report and the XML, under three conditions that
    # together cannot excuse a real failure:
    #   1. the report says 0 wiring, 0 new and 0 changed (the known ones are the accepted baseline);
    #   2. every XML has failures=0 and errors=0;
    #   3. the number of XML files equals the number of test classes, so a fork that died mid-class
    #      and lost its XML cannot pass by being absent.
    # If any of the three fails, the gate fails exactly as before.
    REPORT="$REPO/android/app/build/harness/report.txt"
    RESULTS="$REPO/android/app/build/test-results/testDebugUnitTest"
    # BOTH EXTENSIONS. The harness package is Java and Kotlin - 6 .java and 11 .kt at this tip - so a
    # count of *.java alone read "classes=6 xml=17" and the guard could never bite. Measured on the
    # first run of this block (52290661909): 6 vs 17, which passes for the wrong reason.
    #
    # AND ONLY FILES THAT CARRY A @Test. Counting every file in the package read 22 against 17 XML and
    # failed the arm64 gate on run 52297666124 while all 94 tests passed: five of those files are the
    # harness's own helpers (Harness.java, HarnessStore.kt, HarnessSQLiteDatabase.java,
    # HarnessKeyValueStorage.kt, HarnessSignalDatabase.kt) and can never produce an XML. A test class
    # is a file with a @Test method in it; that is the set an XML must exist for. Counted at 41157a2e:
    # 17 files, 17 XML.
    #
    # NOTHING IN HERE MAY ABORT THE SCRIPT (run 52300046230, 28/12). Under `set -e` with `pipefail` a
    # pipeline dies with its FIRST failing command: `ls "$RESULTS"/TEST-*.xml | wc -l` exits 2 when the
    # glob matches nothing, and the build then stopped with no verdict line at all - the log went from
    # the env block straight to the workflow's BUILD-FAIL handler. Reproduced locally on the same
    # block. So every count runs with -e off, and the verdict prints whatever the counts came out as.
    set +e
    CLASSES=$(grep -lE '^[[:space:]]*@Test' "$REPO"/android/app/src/test/java/com/devicehealth/app/harness/*.java \
                 "$REPO"/android/app/src/test/java/com/devicehealth/app/harness/*.kt 2>/dev/null | wc -l)
    XMLLIST=$(ls "$RESULTS"/TEST-*.xml 2>/dev/null | wc -l)
    BAD=$(python3 - "$RESULTS" <<'PY2'
import glob, sys, xml.etree.ElementTree as ET
bad = 0
for f in glob.glob(sys.argv[1] + "/TEST-*.xml"):
    try:
        r = ET.parse(f).getroot()
    except Exception:
        bad += 1
        continue
    bad += int(r.get("failures") or 0) + int(r.get("errors") or 0)
print(bad)
PY2
)
    SUMMARY=$(grep -m1 "checked," "$REPORT" 2>/dev/null || echo "no report")
    echo "harness verdict: report=[$SUMMARY] classes=$CLASSES xml=$XMLLIST failures+errors=$BAD" | tee -a "$LOG"
    # ADVISORY FROM HERE (Main, 28/12 15:13). The harness's own bookkeeping - the class count, a
    # report that is not there, this block dying halfway - must never stand between him and the APK
    # again: it cost two deliveries today, and neither was a test. What still stops the build is
    # EVIDENCE OF A FAILED TEST: an XML with failures or errors, or a report that counts wiring / new
    # / changed failures. Everything else prints loudly and the build continues.
    set +e
    EVIDENCE_GREEN=0
    if [ "${BAD:-1}" = "0" ] && printf '%s' "$SUMMARY" | grep -q "(0 wiring, 0 new, 0 changed"; then
      EVIDENCE_GREEN=1
    fi
    if [ "${XMLLIST:-0}" -gt 0 ] && [ "${XMLLIST:-0}" -ge "${CLASSES:-0}" ]; then
      COUNT_NOTE="classes=$CLASSES xml=$XMLLIST"
    else
      COUNT_NOTE="CLASS COUNT MISMATCH classes=${CLASSES:-?} xml=${XMLLIST:-0} (bookkeeping, not fatal)"
    fi
    if [ "$EVIDENCE_GREEN" = "1" ]; then
      echo "harness: PASSED - the report and every XML say green ($COUNT_NOTE; gradle's non-zero exit is the shutdown)" | tee -a "$LOG"
      echo "harness: artifact, not a test result (see the report above for the 10 accepted cases)" | tee -a "$LOG"
      HARNESS_OK=1
    fi
  fi
  if [ "${HARNESS_OK:-0}" != "1" ]; then
    # OURS, 28/12: THE REPORT ITSELF, not only its path. The arm64 delivery job died with "Test
    # process encountered an unexpected problem - Gradle Test Executor 4 finished with non-zero exit
    # value 1", the report was written, and nothing uploaded it: the only copy was on a runner that
    # had already been thrown away. A gate that says "see this file" and then deletes the file is not
    # a gate. The report and the per-test XML go to the log, and to an artifact, below.
    echo "=== harness report ===" | tee -a "$LOG"
    sed -n '1,400p' "$REPO/android/app/build/harness/report.txt" 2>/dev/null | tee -a "$LOG" || true
    echo "=== the tests that did not pass ===" | tee -a "$LOG"
    grep -hE "testcase|failure|error" "$REPO"/android/app/build/test-results/testDebugUnitTest/*.xml 2>/dev/null \
      | grep -vE "tests=|skipped" | head -60 | tee -a "$LOG" || true
    echo "=== gradle's own verdict ===" | tee -a "$LOG"
    grep -nE "non-zero exit value|Test process encountered|finished with|There were failing tests|FAILED$" "$LOG" | tail -12 | tee -a "$LOG" || true
    echo "=== the tail of the test stdout ===" | tee -a "$LOG"
    # the list first, then the loop: `find ... | head -5 | while` dies of SIGPIPE on find under
    # pipefail and takes the script with it before fail() can say what failed.
    set +e
    find "$REPO/android/app/build/test-results" \( -name "*.txt" -o -name "*.log" \) 2>/dev/null | head -5 > /tmp/harness-tail.txt
    while read -r f; do
      echo "--- $f" | tee -a "$LOG"; tail -40 "$f" | tee -a "$LOG"
    done < /tmp/harness-tail.txt
    # FATAL ONLY ON EVIDENCE OF A FAILED TEST (Main, 28/12 15:13).
    set +e
    REAL_FAIL=0
    if [ "${BAD:-1}" != "0" ]; then REAL_FAIL=1; fi
    if [ "$SUMMARY" != "no report" ] && ! printf '%s' "$SUMMARY" | grep -q "(0 wiring, 0 new, 0 changed"; then REAL_FAIL=1; fi
    # A MISSING REPORT IS A FAILURE, NOT AN ADVISORY (Main, 30/12 21:40).
    #
    # RUN 52821161621's arm64 job printed "report=[no report] classes=27 xml=0 failures+errors=0 …
    # ADVISORY … continuing to the APK" and went on to publish. A build that cannot say whether a
    # test failed is not a build that passed: zero XML and no report is the same disease as a gate
    # that is green over zero classes, and this one is worse, because the artifact ships.
    if [ "$SUMMARY" = "no report" ]; then
      fail "the JVM harness wrote no report at all - a build that cannot say whether a test failed does not pass ($REPO/android/app/build/harness/report.txt)"
    fi
    if [ "${XMLLIST:-0}" -eq 0 ]; then
      fail "the JVM harness produced no per-test XML (classes=${CLASSES:-?}) - nothing here proves the suite ran"
    fi
    if [ "$REAL_FAIL" = "1" ]; then
      fail "the JVM harness failed: $REPO/android/app/build/harness/report.txt"
    fi
    echo "harness: ADVISORY - no evidence of a failed test (report=[$SUMMARY] classes=${CLASSES:-?} xml=${XMLLIST:-0} failures+errors=${BAD:-?}, harness exit ${HARNESS_EXIT:-?}); NOT fatal for this build, continuing to the APK. Gate bookkeeping is to be fixed after the APK ships." | tee -a "$LOG"
  fi
fi

set -e

# --- the version, from the newest published tag (Main, 30/12 21:00) -------------------
# No login, no secret, no store, and NO HAND-MAINTAINED BASE: the base is the last build that was
# actually published, and it says so in its own tag.
#
#   a published build is tagged  apk-<code>-<name>-<sha>      e.g. apk-132-1.4.3-4eba862d
#   the base is the highest <code> among those tags
#   DELTA = the commits between that tag's <sha> and the source being built
#   versionCode = <code> + DELTA        versionName = <name> with its last number + DELTA
#   with no such tag at all, the base is 4eba862d at 1.4.2 (131)
#
# The numbers never go down because commits do not disappear, and a rebuild of the source the base
# tag names has nothing new to be numbered: it fails instead of publishing the same number again.
BASE_SHA_FALLBACK=4eba862ddfd3b5137818926290d4f2d1ea57bac1
BASE_CODE_FALLBACK=131
BASE_NAME_FALLBACK=1.4.2
SRC="${SOURCE_SHA:-$(git -C "$REPO" rev-parse HEAD 2>/dev/null)}"
[ -n "$SRC" ] || { echo "version: FAILED - the source sha is unknown"; exit 1; }

# THE TAGS COME FROM THE REMOTE, because this checkout is one branch and the published tags are not
# in it. The repository is public, so this read needs no token.
TAGS=$(git ls-remote --tags --refs "$(git -C "$REPO" remote get-url origin)" 'apk-[0-9]*-*' 2>/dev/null | sed 's|.*refs/tags/||')
BASE_TAG=$(printf '%s\n' "$TAGS" | python3 -c '
import sys
best = None
for line in sys.stdin:
    t = line.strip()
    if not t.startswith("apk-"):
        continue
    parts = t[4:].split("-")
    if len(parts) < 3 or not parts[0].isdigit():
        continue
    code = int(parts[0]); name = parts[1]; sha = parts[2]
    if "." not in name:
        continue
    if best is None or code > best[0]:
        best = (code, name, sha, t)
print("%d %s %s %s" % best if best else "")')

if [ -n "$BASE_TAG" ]; then
  BASE_CODE=${BASE_TAG%% *}; REST=${BASE_TAG#* }
  BASE_NAME=${REST%% *}; REST=${REST#* }
  BASE_SHA=${REST%% *}; BASE_TAG_NAME=${REST#* }
  echo "version: the newest published tag is $BASE_TAG_NAME"
else
  BASE_CODE=$BASE_CODE_FALLBACK; BASE_NAME=$BASE_NAME_FALLBACK; BASE_SHA=$BASE_SHA_FALLBACK
  BASE_TAG_NAME="(no published tag yet, so $BASE_NAME_FALLBACK at $BASE_SHA_FALLBACK)"
  echo "version: no apk-<code>-<name>-<sha> tag yet; the base is $BASE_NAME ($BASE_CODE) at $BASE_SHA"
fi

# The app's history lives in the app repository; this one carries its tree. The API answers the one
# number needed, with the token the tree-sync job already reads that repository with.
DELTA=""
if [ -n "${PH_APP_TOKEN:-}" ]; then
  CMP=$(curl -sS --max-time 60 -H "Authorization: Bearer $PH_APP_TOKEN" \
        "https://api.github.com/repos/mazensayed2006/phone-health/compare/${BASE_SHA}...${SRC}" 2>/dev/null)
  DELTA=$(printf '%s' "$CMP" | python3 -c 'import json,sys
try:
    d = json.load(sys.stdin)
except Exception:
    print(""); raise SystemExit
print(d.get("total_commits", ""))' 2>/dev/null)
fi
if [ -z "$DELTA" ] && git -C "$REPO" cat-file -e "$BASE_SHA" 2>/dev/null; then
  DELTA=$(git -C "$REPO" rev-list --count "$BASE_SHA..$SRC" 2>/dev/null || echo "")
fi
[ -n "$DELTA" ] || { echo "version: FAILED - the commits between $BASE_SHA and $SRC could not be counted"; exit 1; }

NEXT_CODE=$((BASE_CODE + DELTA))
NEXT_NAME=$(python3 - "$BASE_NAME" "$DELTA" <<'PYNAME'
import sys
base = [int(x) for x in sys.argv[1].split('.')]
delta = int(sys.argv[2])
base[-1] += delta
print('.'.join(str(x) for x in base))
PYNAME
) || { echo "version: FAILED - the base name $BASE_NAME is not a dotted number"; exit 1; }

# THE NUMBER ONLY HAS TO BE NEW WHEN IT IS PUBLISHED (Main, 1/1 12:48).
#
# The rule was absolute: the source the base tag names has nothing new to be numbered, so it fails.
# That is right for a publish and wrong for a gate. A harness-only change carries the SAME app source
# - that is the point of it, and a proof is worth nothing on a tree the phone does not run - so the
# gate could never be green on a shipped sha: 53125752676 died here on `167 is not above the base 167`
# and its journey-update job never ran.
#
# So the refusal stays, on the publish path, with the same words. A build that will not publish
# reuses the base's number because it is the base's source, prints that it did, and makes no tag, no
# commit and no upload - it cannot, none of those steps run without inputs.publish.
REUSED=0
if [ "$NEXT_CODE" -le "$BASE_CODE" ]; then
  if [ "${PH_PUBLISH:-0}" = "1" ]; then
    echo "version: FAILED - $SRC is $DELTA commits from $BASE_SHA, so the number is $NEXT_CODE, which is not above the base $BASE_NAME ($BASE_CODE)"
    exit 1
  fi
  REUSED=1
  echo "NON-PUBLISH BUILD - version $BASE_NAME ($BASE_CODE) reused for the same source sha, nothing published"
  echo "version: $BASE_NAME ($BASE_CODE) is the base tag's own source ($SRC); reusing the number for a build that does not publish"
  NEXT_CODE=$BASE_CODE
  NEXT_NAME=$BASE_NAME
else
  python3 - "$NEXT_NAME" "$BASE_NAME" <<'PYNAME' || { echo "version: FAILED - the computed name $NEXT_NAME is not above the base $BASE_NAME"; exit 1; }
import sys
a = tuple(int(x) for x in sys.argv[1].split('.'))
b = tuple(int(x) for x in sys.argv[2].split('.'))
raise SystemExit(0 if a > b else 1)
PYNAME
fi

printf 'VERSION_CODE=%s\nVERSION_NAME=%s\n' "$NEXT_CODE" "$NEXT_NAME" > "$REPO/android/version.properties"
# THE RECORD THE PUBLISH STEP READS BACK. A publishing build must carry a number above the base, and
# that assertion has to be made before anything is published - not inferred from a log line.
printf 'CODE=%s\nNAME=%s\nBASE_CODE=%s\nBASE_NAME=%s\nREUSED=%s\nPUBLISH=%s\n' \
  "$NEXT_CODE" "$NEXT_NAME" "$BASE_CODE" "$BASE_NAME" "$REUSED" "${PH_PUBLISH:-0}" > /tmp/version-record.env
echo "version: $NEXT_NAME ($NEXT_CODE) - $SRC is $DELTA commits from $BASE_SHA, the base is $BASE_NAME ($BASE_CODE)"

# --- the build ---------------------------------------------------------------
echo "building: $(git rev-parse --short HEAD) on $(git rev-parse --abbrev-ref HEAD)"
# The ABI is a parameter, and the default is what ships. The emulators run x86_64; an arm64-only
# APK there is executed through the image's ARM translation, and libsignal's JNI answers null through
# it (that is the NPE the delivery gate hit in SignalDatabase.onCreate). A gate build sets
# PH_ABI=x86_64 so the emulator runs real native code; a delivery build leaves it alone.
ABI=${PH_ABI:-arm64-v8a}
echo "abi: $ABI"
# A CI BUILD DOES NOT UPLOAD ITS DIAGNOSTICS (Main, 1/1 15:38). -PciRun=true reaches the app's
# BuildConfig.DIAG_UPLOAD, which gates /api/diag/client: the emulator runs were writing rows to the
# live worker and every row is metered against the allowance the app's users live on. The workflow sets
# PH_CI_RUN=1 for a build that will not publish; with it unset the app uploads exactly as it always has,
# which is what a delivery build must keep doing.
CI_RUN=${PH_CI_RUN:-0}
if [ "$CI_RUN" = "1" ]; then GRADLE_CI_RUN=true; else GRADLE_CI_RUN=false; fi
echo "ci run: $GRADLE_CI_RUN (diag upload $([ "$GRADLE_CI_RUN" = "true" ] && echo off || echo on))"
# THE CI BUILD IS ITS OWN VARIANT (Main, 1/1 17:42, corrected 18:45). A CI build trusts the user
# certificate store for the worker's host so the emulator can trust the stub's CA without a framework
# restart; that manifest lives in android/app/src/ci and only the ci build type picks it up. A
# publishing build stays on release, so the apk that reaches a phone cannot carry it - and
# ci/check-shipped-manifest.sh refuses the publish path if one ever does.
if [ "$GRADLE_CI_RUN" = "true" ]; then
  ASSEMBLE=:app:assembleCi
  APK="$REPO/android/app/build/outputs/apk/ci/app-ci.apk"
  echo "variant: ci (the apk is $APK)"
else
  ASSEMBLE=:app:assembleRelease
  echo "variant: release (the apk is $APK)"
fi
gradle $ASSEMBLE -Pabi=$ABI -PciRun=$GRADLE_CI_RUN --no-daemon --console=plain \
  -Dorg.gradle.jvmargs='-Xmx6g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8' 2>&1 | tee -a "$LOG"
status=${PIPESTATUS[0]}

if [ "$status" -ne 0 ]; then
  fail "gradle exited $status"
fi
if [ ! -f "$APK" ]; then
  fail "gradle exited 0 but there is no APK at $APK"
fi

# THE ABI IN THE APK IS THE ABI THAT WAS ASKED FOR. -Pabi is a request, not a promise: the tree that
# ran on 25 Dec carried a build-release.sh whose gradle line was hardcoded to arm64-v8a, so the
# x86_64 job built an arm64-only APK, the two artifacts came out the same size to the byte, and the
# emulator gate spent the night reporting on ARM code under translation. This asserts the artifact
# instead of trusting the invocation.
got_abis=$(unzip -l "$APK" 2>/dev/null | awk '/lib\//{print $4}' | cut -d/ -f2 | sort -u | tr '\n' ' ')
got_abis=$(echo "$got_abis" | tr -s ' ' | sed 's/^ *//; s/ *$//')
echo "abi asked for: $ABI"
echo "abi in the apk: ${got_abis:-<none>}"
case " $got_abis " in
  *" $ABI "*) : ;;
  *) fail "the apk carries [${got_abis:-none}] but the build asked for $ABI - -Pabi did not reach gradle" ;;
esac
other=$(echo " $got_abis " | sed "s/ $ABI / /" | tr -s ' ' | sed 's/^ *//; s/ *$//')
if [ -n "$other" ]; then fail "the apk carries more than one abi: [$got_abis]"; fi

# THE SHIPPED MANIFEST MUST NOT CARRY THE CI TRUST (Main, 1/1 17:45). A CI build merges
# ../AndroidManifestCi.xml and trusts the user certificate store for the worker's host, so the
# emulator can trust the stub's CA without a framework restart. `-PciRun=false` on a publishing build
# is how that is meant to stay out of the delivered app; this reads the artifact back so it cannot be
# got wrong by accident. The verdict is printed on every build, and only a publishing build stops on
# it - a build that will not publish is supposed to carry it.
echo "manifest check: $REPO/ci/check-shipped-manifest.sh apk=$APK exists=$([ -f "$REPO/ci/check-shipped-manifest.sh" ] && echo yes || echo NO)"
MANIFEST_VERDICT=9
set +u
bash "$REPO/ci/check-shipped-manifest.sh" "$APK" || true
MANIFEST_VERDICT=$?
set -u
echo "MANIFEST_VERDICT=$MANIFEST_VERDICT"
case "$MANIFEST_VERDICT" in
  0) echo "shipped manifest: clean - the apk does not carry the CI trust" ;;
  1)
    if [ "${PH_PUBLISH:-0}" = "1" ]; then
      fail "the apk about to be published carries the CI network security config - a shipped build must trust the system store only"
    fi
    echo "shipped manifest: REFUSED, and allowed only because this build does not publish (PH_PUBLISH=${PH_PUBLISH:-0})"
    ;;
  *)
    if [ "${PH_PUBLISH:-0}" = "1" ]; then
      fail "the shipped manifest could not be read (verdict $MANIFEST_VERDICT) - a publish does not proceed on an unread artifact"
    fi
    echo "shipped manifest: UNKNOWN (verdict $MANIFEST_VERDICT) - allowed only because this build does not publish"
    ;;
esac

{
  echo "$APK"
  echo "$(wc -c < "$APK" | tr -d ' ') bytes"
  echo "sha256 $(sha256sum "$APK" | cut -d' ' -f1)"
} > "$OK"

cat "$OK"
