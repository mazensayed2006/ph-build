#!/usr/bin/env bash
# OURS: point the emulator at the stub, and make it trust the stub's CA.
#
# Two things happen here, both of them in the system image rather than in the app:
#   1. the hostname the app is compiled with is added to /system/etc/hosts and pointed at 10.0.2.2,
#      which is the runner as the emulator sees it;
#   2. the CA is copied into /system/etc/security/cacerts under its hashed name and the device is
#      rebooted, because the system store is read at boot.
#
# -writable-system IS NOT ENOUGH ON THIS IMAGE. Run 52803242007 booted with it and still answered
# "/system/etc/hosts: Read-only file system" and "remote couldn't create file: Read-only file system",
# because the system partition is verified: it has to be un-verified (which needs its own reboot)
# before a remount makes it writable. So the flow is root -> disable-verity -> reboot -> root ->
# remount, and then a write test says out loud whether it actually worked instead of failing later on
# a push.
#
# Env: CERTDIR, HOST. ADB defaults to adb.
set -uo pipefail
ADB="${ADB:-adb}"
CERTDIR="${CERTDIR:?}"
HOST="${HOST:?}"

wait_boot(){
  "$ADB" wait-for-device
  for i in $(seq 1 60); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && return 0
    sleep 4
  done
  return 1
}

"$ADB" root >/dev/null 2>&1
sleep 2
wait_boot || { echo "the device did not come back after adb root"; exit 1; }

# verity off, then a reboot, because the flag only takes effect at boot
"$ADB" disable-verity >/tmp/verity.txt 2>&1 || true
cat /tmp/verity.txt
if grep -qi "verity cannot be disabled" /tmp/verity.txt; then
  echo "the image refuses disable-verity (a Play image does); the hosts entry cannot be written"
  exit 1
fi
"$ADB" reboot
sleep 5
wait_boot || { echo "the device did not come back after the verity reboot"; exit 1; }
"$ADB" root >/dev/null 2>&1
sleep 2
wait_boot || true

"$ADB" remount >/tmp/remount.txt 2>&1 || true
sed 's/^/  remount: /' /tmp/remount.txt | head -6

# THE WRITE TEST IS THE POINT: everything below depends on /system being writable, and on this image
# it was not, twice, after a remount that reported nothing.
if ! "$ADB" shell "echo ph > /system/etc/.ph-write-test 2>/dev/null && rm -f /system/etc/.ph-write-test" >/dev/null 2>&1; then
  echo "FAIL /system is still read-only after remount:"
  "$ADB" shell "mount | grep -E ' /system | / ' " | head -5
  exit 1
fi
echo "system is writable"

HASHED=$(ls "$CERTDIR"/*.0 2>/dev/null | head -1)
[ -n "$HASHED" ] || { echo "no hashed CA in $CERTDIR"; exit 1; }

if ! "$ADB" shell "grep -q ' $HOST' /system/etc/hosts"; then
  "$ADB" shell "echo '10.0.2.2 $HOST' >> /system/etc/hosts" || { echo "the hosts entry did not write"; exit 1; }
fi
"$ADB" shell "cat /system/etc/hosts" | tail -3

# THE CA GOES IN THE USER STORE, AND THE FRAMEWORK DOES NOT RESTART (Main, 1/1 17:42).
#
# Everything below this point used to be the way: the cert into /system/etc/security/cacerts, a
# reboot, and then - because android-34 reads its system roots from the Conscrypt APEX - a tmpfs
# overlay on /apex/com.android.conscrypt/cacerts plus a framework restart so zygote would see it.
# Run 53157497090 did every one of those steps successfully and then died on the restart: three
# bounded attempts, `pidof system_server` empty in all three while `init.svc.zygote` said running, the
# package manager never answered, and the updater journey never started.
#
# A user-installed CA needs none of it. It is read by each app process when it starts, so the device
# change is `adb root` (already done above) and one file in /data/misc/user/0/cacerts-added. The CI
# build asks for it: -PciRun=true merges ../AndroidManifestCi.xml, which points at a network security
# config that trusts the user store for the worker's host only. A publishing build gets
# -PciRun=false and keeps the shipped manifest, so the apk that reaches a phone is untouched.
#
# THE OLD PATH IS KEPT, NOT DELETED (Main, 1/1 17:42): it is the fallback while this one has not yet
# passed a run. CA_MODE=system runs it exactly as it was.
CA_MODE="${CA_MODE:-user}"
if [ "$CA_MODE" = "user" ]; then
  "$ADB" shell "mkdir -p /data/misc/user/0/cacerts-added" || { echo "FAIL the user store could not be made"; exit 1; }
  "$ADB" push "$HASHED" "/data/misc/user/0/cacerts-added/$(basename "$HASHED")" >/dev/null || { echo "FAIL the CA did not push to the user store"; exit 1; }
  "$ADB" shell "chmod 644 /data/misc/user/0/cacerts-added/$(basename "$HASHED"); chown system:system /data/misc/user/0/cacerts-added/$(basename "$HASHED")" 2>&1 | sed 's/^/  user: /'
  "$ADB" shell "ls -l /data/misc/user/0/cacerts-added/" | sed 's/^/  user: /'
  "$ADB" shell "ls /data/misc/user/0/cacerts-added/$(basename "$HASHED")" 2>/dev/null | grep -q "$(basename "$HASHED")" \
    || { echo "FAIL the CA is not in the user store"; exit 1; }
  echo "device wired from the user store: $(basename "$HASHED") is trusted by a CI build, $HOST -> 10.0.2.2, stub on 443; no /system write for the CA, no reboot for it, no framework restart"
  exit 0
fi
echo "CA_MODE=system: the old path, which needs the APEX overlay and the framework restart"

"$ADB" push "$HASHED" "/system/etc/security/cacerts/$(basename "$HASHED")" >/dev/null || { echo "the CA did not push"; exit 1; }
"$ADB" shell "chmod 644 /system/etc/security/cacerts/$(basename "$HASHED")"
"$ADB" shell "ls -l /system/etc/security/cacerts/$(basename "$HASHED")"

"$ADB" reboot
sleep 5
wait_boot || { echo "the device did not come back after the CA reboot"; exit 1; }
echo "device back up with $(basename "$HASHED") in the system store and $HOST -> 10.0.2.2"

# ON ANDROID 14 THE SYSTEM STORE IS NOT WHERE AN APP READS ITS CAs.
#
# RUN 52812348374: everything above reported success - the cert was in /system/etc/security/cacerts,
# the hosts entry was in place, the stub was up on 443 - and the app answered "Could not connect",
# with not one request in the stub's log: a TLS handshake that never got as far as a request line.
# This image is android-34, where the trusted system roots live in the Conscrypt APEX at
# /apex/com.android.conscrypt/cacerts, not in /system/etc/security/cacerts. A cert written only to
# /system is invisible to every app on 34.
#
# The APEX directory is on a read-only loop mount, so the cert cannot be written into it. It is
# overlaid with a tmpfs that holds the same files plus ours, and the framework is restarted so every
# app rebuilds its trust store. A full reboot would throw the tmpfs away, so the restart is a
# framework stop/start, not a reboot.
APEXCACERTS=/apex/com.android.conscrypt/cacerts
# ROOT AGAIN, BECAUSE THE REBOOT TOOK IT AWAY. RUN 52817771858 printed the answer itself:
# "apex: id: uid=2000(shell) ... context=u:r:shell:s0" - the shell was not root, so every mount came
# back as "bad /etc/fstab" (toybox's message when it cannot even try), and setenforce answered
# "Permission denied". adb root does not survive a reboot, and the CA reboot above is one.
"$ADB" root >/dev/null 2>&1
sleep 2
wait_boot || true
"$ADB" shell "id" 2>&1 | sed 's/^/  apex: who: /'
if "$ADB" shell "[ -d $APEXCACERTS ] && echo yes" | grep -q yes; then
  echo "the system roots are in the APEX at $APEXCACERTS (android 14 and later); overlaying it"
  "$ADB" shell "rm -rf /data/local/tmp/cacerts && mkdir -p /data/local/tmp/cacerts \\
    && cp $APEXCACERTS/* /data/local/tmp/cacerts/ 2>/dev/null; \\
    cp /system/etc/security/cacerts/$(basename "$HASHED") /data/local/tmp/cacerts/ && \\
    chmod 644 /data/local/tmp/cacerts/*" 2>&1 | sed 's/^/  apex: /'
  # EVERY FORM IS TRIED AND EVERY ANSWER IS PRINTED. RUNS 52814625611 and 52816447887 both came back
  # with "mount: bad /etc/fstab: No such file or directory" for a tmpfs AND for a bind, which is the
  # message toybox mount gives when it cannot work out what to mount - so the next attempt says, out
  # loud, who we are, what the directory is, what the mount tool's own usage is, and what each form
  # returns, instead of guessing at a one-line error.
  "$ADB" shell "id" 2>&1 | sed 's/^/  apex: id: /'
  "$ADB" shell "ls -ld $APEXCACERTS" 2>&1 | sed 's/^/  apex: dir: /'
  "$ADB" shell "cat /proc/mounts | grep -m2 conscrypt" 2>&1 | sed 's/^/  apex: mounted as: /'
  MOUNTED=no
  try_mount(){ # $1 = the whole mount command, printed as it is run
    local out
    out=$("$ADB" shell "$1; echo rc=\$?" 2>&1 | tr '\n' ' ')
    echo "  apex: [$1] -> $out"
    if "$ADB" shell "ls $APEXCACERTS/$(basename "$HASHED")" 2>/dev/null | grep -q "$(basename "$HASHED")"; then
      MOUNTED=yes
    fi
  }
  try_mount "mount -t tmpfs tmpfs $APEXCACERTS && cp /data/local/tmp/cacerts/* $APEXCACERTS/"
  [ "$MOUNTED" = "yes" ] || try_mount "toybox mount -t tmpfs -o rw,mode=755 tmpfs $APEXCACERTS && cp /data/local/tmp/cacerts/* $APEXCACERTS/"
  [ "$MOUNTED" = "yes" ] || try_mount "mount -o bind /data/local/tmp/cacerts $APEXCACERTS"
  if [ "$MOUNTED" != "yes" ]; then
    echo "  apex: none took; turning SELinux permissive and trying the two that failed"
    SELINUX_OFF=yes
    "$ADB" shell "setenforce 0; getenforce" 2>&1 | sed 's/^/  apex: selinux: /'
    try_mount "mount -t tmpfs tmpfs $APEXCACERTS && cp /data/local/tmp/cacerts/* $APEXCACERTS/"
    [ "$MOUNTED" = "yes" ] || try_mount "mount -o bind /data/local/tmp/cacerts $APEXCACERTS"
  fi
  [ "$MOUNTED" = "yes" ] || { echo "FAIL no mount form put the CA in $APEXCACERTS (see the answers above)"; exit 1; }
  echo "  apex: the CA is in $APEXCACERTS"
  if ! "$ADB" shell "ls $APEXCACERTS/$(basename "$HASHED")" 2>/dev/null | grep -q "$(basename "$HASHED")"; then
    echo "FAIL the CA is not in the APEX store; an app on this image will not trust the stub"
    exit 1
  fi
  echo "  apex: $(basename "$HASHED") is in $APEXCACERTS"
  # PUT SELINUX BACK (verdict on 8f71f868, 30/12). The permissive mode above was a last
  # resort for the mount; leaving it on means every step after this one - install, sign-in,
  # the update check - runs on a phone with SELinux off, and a success there could be the
  # absence of a denial rather than the absence of the fault. The mode is restored here, and
  # the mode is read back: a phone that stayed permissive fails the proof.
  if [ "${SELINUX_OFF:-no}" = "yes" ]; then
    "$ADB" shell "setenforce 1; getenforce" 2>&1 | sed 's/^/  apex: selinux restored: /'
    MODE=$("$ADB" shell getenforce 2>/dev/null | tr -d '\r')
    case "$MODE" in
      Enforcing) : ;;
      *) echo "FAIL SELinux is $MODE after the APEX mount; every step below would be measured on a permissive phone"; exit 1 ;;
    esac
  fi
  # THE FRAMEWORK HAS TO RESTART, AND THE REASON IS NAMESPACES.
  #
  # RUN 52823838135 removed the restart and the install then worked ("install: Success") - and the
  # app still answered "Could not connect", because a tmpfs mounted from the adb shell is mounted in
  # the shell's mount namespace. Every app process is forked from zygote, which started BEFORE the
  # overlay, so the app sees the original read-only directory and never our CA. New processes only
  # inherit the overlay if zygote is restarted after it.
  #
  # And the restart has to be WAITED FOR PROPERLY. Two runs died on "Can't find service: package"
  # because `service check package` answers "found" before the package manager can be called. The
  # readiness gate is `pm path android` answering, which is the package manager doing work.
  # THREE BOUNDED ATTEMPTS, NOT ONE LONG WAIT (Main, 1/1 16:57, on QA's proposal). The old shape was
  # one `stop; start` and then 60 x 5s of waiting: when the framework came up half-dead the log said
  # only "never answered", which names the symptom and not the device. Each attempt now restarts the
  # framework, prints where the device actually is (system_server's pid and zygote's init state), and
  # gives the package manager 90 seconds; if it still will not answer, `start` is thrown again.
  #
  # IT IS NOT `adb reboot`. The CA is in a tmpfs on /apex/com.android.conscrypt/cacerts, and a reboot
  # takes the tmpfs with it - the proof would then run on a phone that does not trust the stub and
  # fail (or worse, pass) for a reason that is not the one it exists to measure. The framework restart
  # is the only way to make zygote see the overlay without destroying it.
  READY=no
  for attempt in 1 2 3; do
    echo "  apex: framework restart, attempt $attempt of 3"
    "$ADB" shell "stop; sleep 2; start" >/dev/null 2>&1
    echo "  apex: after the restart system_server pid=$("$ADB" shell pidof system_server 2>/dev/null | tr -d '\r') zygote=$("$ADB" shell getprop init.svc.zygote 2>/dev/null | tr -d '\r')"
    for i in $(seq 1 18); do
      sleep 5
      if "$ADB" shell "pm path android" 2>/dev/null | grep -q "package:"; then
        READY=yes; echo "  apex: the package manager answers again after $((i * 5))s (attempt $attempt)"; break
      fi
    done
    [ "$READY" = "yes" ] && break
    echo "  apex: attempt $attempt: the package manager did not answer in 90s; system_server pid=$("$ADB" shell pidof system_server 2>/dev/null | tr -d '\r') zygote=$("$ADB" shell getprop init.svc.zygote 2>/dev/null | tr -d '\r')"
    "$ADB" shell "start" >/dev/null 2>&1
  done
  [ "$READY" = "yes" ] || { echo "FAIL the package manager never answered after three framework restarts (90s each; system_server pid and zygote state are printed above for each attempt)"; exit 1; }
  sleep 10
  "$ADB" shell "ls $APEXCACERTS/$(basename "$HASHED")" 2>/dev/null | grep -q "$(basename "$HASHED")" \
    || { echo "FAIL the overlay did not survive the framework restart"; exit 1; }
  echo "  apex: the framework restarted with the overlay in place, and the package manager answers"
else
  echo "the system roots are in /system/etc/security/cacerts (before android 14); nothing else to do"
fi
echo "device wired: $(basename "$HASHED") trusted, $HOST -> 10.0.2.2, stub on 443"
