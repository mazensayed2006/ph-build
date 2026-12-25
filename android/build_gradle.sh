#!/bin/bash
# Primary Android build: Gradle + AndroidX (AGP 9.4.0 / Gradle 9.6 / JDK17 / SDK 37)
# their versions: gradle/libs.versions.toml pins android-gradle-plugin 9.4.0 and gradle 9.6.0, and
# their compose/camera artifacts will not build below compileSdk 37
set -euo pipefail
export JAVA_HOME=/home/sandbox/jdk/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
cd "$(dirname "$0")"
VC=$(grep '^VERSION_CODE=' version.properties | cut -d= -f2)
VN=$(grep '^VERSION_NAME=' version.properties | cut -d= -f2)
# keep the manifest in step with version.properties
python3 - "$VC" "$VN" <<'PY'
import re,sys
vc,vn=sys.argv[1],sys.argv[2]
p='AndroidManifest.xml'
s=open(p).read()
s=re.sub(r'android:versionCode="\d+"', f'android:versionCode="{vc}"', s, count=1)
s=re.sub(r'android:versionName="[^"]*"', f'android:versionName="{vn}"', s, count=1)
open(p,'w').write(s)
PY
/home/sandbox/gradle/gradle-9.6.0/bin/gradle -p . :app:assembleRelease --no-daemon --console=plain -q
mkdir -p build
cp app/build/outputs/apk/release/app-release.apk build/phone-health.apk
BT=/home/sandbox/android-sdk/build-tools/37.0.0
$BT/apksigner verify build/phone-health.apk
$BT/aapt2 dump badging build/phone-health.apk 2>/dev/null | head -1
ls -l build/phone-health.apk
sha256sum build/phone-health.apk
