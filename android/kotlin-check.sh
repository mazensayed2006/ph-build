#!/bin/bash
# A local type-check for the Kotlin files in java/com/devicehealth/app, against the classes the
# last build left in app/build and the jars in the Gradle cache. It is not the runner's build: it
# compiles our files only, and it is here to catch an unresolved reference before a build is spent.
set -u
cd "$(dirname "$0")" || exit 2

CACHE="$HOME/.gradle/caches/modules-2/files-2.1"
KOTLINC=$(find "$CACHE" -name 'kotlin-compiler-embeddable-*.jar' | sort | tail -1)
STDLIB=$(find "$CACHE" -name 'kotlin-stdlib-2*.jar' | sort | tail -1)
SCRIPT=$(find "$CACHE" -name 'kotlin-script-runtime-*.jar' | sort | tail -1)
REFLECT=$(find "$CACHE" -name 'kotlin-reflect-*.jar' | sort | tail -1)
TROVE=$(find "$CACHE" -name 'trove4j-*.jar' | sort | tail -1)
ANDROID=$(ls -d "$HOME"/android-sdk/platforms/android-3[0-9]/android.jar 2>/dev/null | tail -1)

if [ -z "$KOTLINC" ] || [ -z "$STDLIB" ] || [ -z "$ANDROID" ]; then
  echo "no local kotlin compiler, stdlib or android.jar; the runner is the only compiler"
  exit 3
fi

TOOLCP="$KOTLINC:$STDLIB"
[ -n "$SCRIPT" ] && TOOLCP="$TOOLCP:$SCRIPT"
[ -n "$REFLECT" ] && TOOLCP="$TOOLCP:$REFLECT"
[ -n "$TROVE" ] && TOOLCP="$TOOLCP:$TROVE"

DEPS=$(find "$CACHE" -name '*.jar' ! -name 'kotlin-compiler-embeddable-*' ! -name 'sources*' | tr '\n' ':')
BUILD="app/build"
CP="$ANDROID:$DEPS$BUILD/tmp/kotlin-classes/release:$BUILD/intermediates/javac/release/compileReleaseJavaWithJavac:$BUILD/intermediates/compile_r_class_jar/release/generateReleaseRFile/R.jar"

FILES=$(find java/com/devicehealth/app -name '*.kt' | sort)
OUT=$(mktemp -d)
java -Xmx3g -cp "$TOOLCP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -classpath "$CP" -d "$OUT" -nowarn -jvm-target 17 $FILES 2>&1 | grep -E '^(e|error):' | head -40
STATUS=${PIPESTATUS[0]}
rm -rf "$OUT"
if [ "$STATUS" -eq 0 ]; then
  echo "kotlin-check: $(echo "$FILES" | wc -l) file(s) compile against the last build"
else
  echo "kotlin-check: the compiler refused the files above"
fi
exit "$STATUS"
