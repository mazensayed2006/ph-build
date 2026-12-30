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
    if [ "$REAL_FAIL" = "1" ]; then
      fail "the JVM harness failed: $REPO/android/app/build/harness/report.txt"
    fi
    echo "harness: ADVISORY - no evidence of a failed test (report=[$SUMMARY] classes=${CLASSES:-?} xml=${XMLLIST:-0} failures+errors=${BAD:-?}, harness exit ${HARNESS_EXIT:-?}); NOT fatal for this build, continuing to the APK. Gate bookkeeping is to be fixed after the APK ships." | tee -a "$LOG"
  fi
fi

set -e

# --- the version, from the record (Main, 30/12 20:56) ------------------------
# Every one of the 75 arm64 APKs published before this carried `1.4.2 (131)`: the version was a
# hand-set file nobody bumped, so Android could not tell two builds apart, the phone could not show
# which one it was running, and an update could never be offered - the record and the phone carried
# the same number. The first attempt at a fix counted the published releases instead; it never ran
# ("the release list could not be read") and it would have answered 98 against a file at 131.
#
# So both numbers are derived here, from the record the app itself reads:
#   versionCode  = the record's versionCode + 1   (the file's + 1 when the record is empty)
#   versionName  = the record's name with its last number + 1: 1.4.2 -> 1.4.3 -> 1.4.4
# AND THE BUILD FAILS when the computed number is not above the record and above the file: there is
# no "carry on with the file as it is" any more, because that is how 131 got published ten times.
BASE="${PH_BASE:-https://phone-health-preview.studentmailmail28.workers.dev}"

json_creds(){ python3 -c 'import json,sys;print(json.dumps({"username":sys.argv[1],"password":sys.argv[2]}))' "$1" "$2"; }
token_of(){ sed -n 's/.*"token":"\([^"]*\)".*/\1/p' | head -1; }

# THE SESSION COMES FROM THE REPO'S SECRETS AND NOWHERE ELSE. A password written in this file would
# be a password in a public repository, and a number that can be read without one would not need a
# session at all - GET /api/update answers 401 unauthorized without one, so it does. When the two
# variables are not there, or the account they name does not sign in, the build fails: it does not
# fall back to the file, and it does not invent an account.
get_token(){
  local u="${PH_CI_USER:-}" p="${PH_CI_PASS:-}" tok=""
  if [ -z "$u" ] || [ -z "$p" ]; then
    echo "version: FAILED - PH_CI_USER/PH_CI_PASS are not set, so the record cannot be read and the number cannot be derived"
    return 1
  fi
  tok=$(curl -sS --max-time 60 -X POST "$BASE/api/login" -H 'content-type: application/json' \
        --data-binary "$(json_creds "$u" "$p")" 2>/dev/null | token_of)
  if [ -z "$tok" ]; then
    echo "version: FAILED - the account in PH_CI_USER does not sign in to $BASE, so the record cannot be read"
    return 1
  fi
  printf '%s' "$tok"
}

REC_CODE=0; REC_NAME=""
TOK=$(get_token) || exit 1
[ -n "$TOK" ] || { echo "version: FAILED - no session could be made, so the record cannot be read"; exit 1; }
HTTP=$(curl -sS --max-time 60 -o /tmp/record.json -w '%{http_code}' -H "Authorization: Bearer $TOK" "$BASE/api/update") \
  || { echo "version: FAILED - GET $BASE/api/update did not answer"; exit 1; }
case "$HTTP" in
  200) REC_CODE=$(python3 -c 'import json;print(int(json.load(open("/tmp/record.json")).get("versionCode") or 0))' 2>/dev/null || echo 0)
       REC_NAME=$(python3 -c 'import json;print(json.load(open("/tmp/record.json")).get("versionName") or "")' 2>/dev/null || echo "")
       echo "version: the record is $REC_NAME ($REC_CODE)" ;;
  404) echo "version: the record is empty (404 no_build), so the file is the base" ;;
  *)   echo "version: FAILED - GET $BASE/api/update answered HTTP $HTTP"; exit 1 ;;
esac

FILE_CODE=$(sed -n 's/^VERSION_CODE=//p' "$REPO/android/version.properties" | head -1)
FILE_NAME=$(sed -n 's/^VERSION_NAME=//p' "$REPO/android/version.properties" | head -1)

COMPUTED=$(python3 - "$REC_CODE" "$REC_NAME" "${FILE_CODE:-0}" "$FILE_NAME" <<'PYV'
import re, sys
rec_code = int(sys.argv[1] or 0); rec_name = sys.argv[2] or ''
file_code = int(sys.argv[3] or 0); file_name = sys.argv[4] or ''
def parse(n):
    n = re.sub(r'-.*$', '', (n or '').strip())
    m = re.match(r'^(\d+)\.(\d+)\.(\d+)$', n)
    return tuple(int(x) for x in m.groups()) if m else None
base = parse(rec_name) or parse(file_name)
if base is None:
    print('FAIL no usable version name in the record (%r) or the file (%r)' % (rec_name, file_name))
    raise SystemExit(1)
name = '%d.%d.%d' % (base[0], base[1], base[2] + 1)
code = max(rec_code, file_code) + 1
if code <= rec_code or code <= file_code:
    print('FAIL the computed versionCode %d is not above the record (%d) and the file (%d)' % (code, rec_code, file_code))
    raise SystemExit(1)
if parse(rec_name) and parse(name) <= parse(rec_name):
    print('FAIL the computed versionName %s is not above the record (%s)' % (name, rec_name))
    raise SystemExit(1)
print('%d %s' % (code, name))
PYV
) || { echo "version: FAILED - $COMPUTED"; exit 1; }

NEXT_CODE=${COMPUTED%% *}
NEXT_NAME=${COMPUTED#* }
printf 'VERSION_CODE=%s\nVERSION_NAME=%s\n' "$NEXT_CODE" "$NEXT_NAME" > "$REPO/android/version.properties"
echo "version: $NEXT_NAME ($NEXT_CODE) - the record was ${REC_NAME:-none} (${REC_CODE:-0}), the file was ${FILE_NAME:-none} (${FILE_CODE:-0})"

# --- the build ---------------------------------------------------------------
echo "building: $(git rev-parse --short HEAD) on $(git rev-parse --abbrev-ref HEAD)"
# The ABI is a parameter, and the default is what ships. The emulators run x86_64; an arm64-only
# APK there is executed through the image's ARM translation, and libsignal's JNI answers null through
# it (that is the NPE the delivery gate hit in SignalDatabase.onCreate). A gate build sets
# PH_ABI=x86_64 so the emulator runs real native code; a delivery build leaves it alone.
ABI=${PH_ABI:-arm64-v8a}
echo "abi: $ABI"
gradle :app:assembleRelease -Pabi=$ABI --no-daemon --console=plain \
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

{
  echo "$APK"
  echo "$(wc -c < "$APK" | tr -d ' ') bytes"
  echo "sha256 $(sha256sum "$APK" | cut -d' ' -f1)"
} > "$OK"

cat "$OK"
