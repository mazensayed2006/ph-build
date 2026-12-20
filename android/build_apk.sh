#!/bin/bash
set -euo pipefail
export JAVA_HOME=/home/sandbox/jdk/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
SDK=/home/sandbox/android-sdk
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-34/android.jar
SEC=/downloads/phone-health/.secrets
cd /downloads/phone-health/android
rm -rf build && mkdir -p build/gen build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/app-unsigned.apk -I $AJ --manifest AndroidManifest.xml --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 44 --version-name 2.9.24 build/res.zip
javac --release 8 -encoding UTF-8 -classpath $AJ -d build/classes $(find java build/gen -name '*.java')
(cd build/classes && jar cf ../classes.jar .)
$BT/d8 --lib $AJ --min-api 26 --output build/dex build/classes.jar
cp build/app-unsigned.apk build/app-dexed.apk
(cd build && zip -q -j app-dexed.apk dex/classes.dex)
$BT/zipalign -f 4 build/app-dexed.apk build/app-aligned.apk
$BT/apksigner sign --ks $SEC/phonehealth.jks --ks-key-alias phonehealth \
  --ks-pass file:$SEC/ks.pass2 --key-pass file:$SEC/ks.pass2 --out build/phone-health.apk build/app-aligned.apk
$BT/apksigner verify build/phone-health.apk
ls -l build/phone-health.apk
