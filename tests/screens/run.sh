#!/bin/bash
# Runs the real app on this computer with Robolectric and saves pictures of it.
# usage: tests/screens/run.sh [out-folder] [test ...]   RUN_ONLY=1 skips compiling, so several can run at once
#            needs mvn once, to fetch Robolectric
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$PWD"; out="$root/.build/screens"; kit="$root/.build/blood-native"
shots="${1:-$out/shots}"; [ $# -gt 0 ] && shift
exec 2> >(grep -v "^Picked up" >&2)
[ -f .build/zxing.jar ] || { echo "Run tools/build.sh first" >&2; exit 1; }
mkdir -p "$out/lib" "$out/deps" "$out/classes/com/android/tools"
if [ ! -f "$out/deps/done" ]; then
  mvn -q -f tests/screens/pom.xml dependency:copy-dependencies -DoutputDirectory="$out/deps"
  for a in "$out"/deps/*.aar; do unzip -qp "$a" classes.jar > "${a%.aar}.jar"; done
  mkdir -p "$out/sdk"; mv "$out"/deps/android-all-instrumented-*.jar "$out/sdk/"
  touch "$out/deps/done"
fi
if [ -z "${RUN_ONLY:-}" ]; then
tools/models.sh
tools/ears.sh host "$out/lib/libears.so"
new="$(find app/src app/.blood-native/native app/.blood-native/host -name '*.blood' -newer "$out/lib/libbloodnative.so" 2>/dev/null | grep -v /native/ | head -1 || true)"
if [ ! -f "$out/lib/libbloodnative.so" ] || [ -n "$new" ]; then
  mkdir -p "$out/layout"; cp -R "$kit/standalone/layout/workspace.blood" "$kit/standalone/layout/src" "$out/layout/"
  (cd "$out/layout" && blood build layout --release --rt-prefix bnl --emit cdylib --target linux-x64 -o "$out/lib/liblayout.so" >/dev/null)
  (cd app && blood build bn_host --release --emit cdylib --target linux-x64 -o "$out/lib/libbloodapp.so" >/dev/null)
  cc -shared -fPIC -O2 -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I"$kit/packages/blood-native/ios" -I"$kit/standalone/layout" \
    "$kit/standalone/android/bridge.c" android/pixels.c "$kit/standalone/layout/adapter.c" -L"$out/lib" -lbloodapp -llayout -lm -Wl,-rpath,'$ORIGIN' -o "$out/lib/libbloodnative.so"
fi
cp="$(printf '%s:' "$out"/deps/*.jar)$root/.build/zxing.jar"
"$JAVA_HOME/bin/javac" --release 17 -nowarn -Xlint:-options -cp "$ANDROID_HOME/platforms/android-36/android.jar:$cp" -d "$out/classes" "$kit"/standalone/android/src/dev/bloodnative/tour/*.java android/src/*.java tests/screens/*.java 2>&1 | { grep -v '^Note' || true; }
sed 's/ package="dev.bloodnative.tour"/ package="com.aquaticcalf.canvas"/; s/"\.MainActivity"/"dev.bloodnative.tour.MainActivity"/' android/AndroidManifest.xml > "$out/AndroidManifest.xml"
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/aapt2" compile --dir android/res -o "$out/res.zip"
"$tools/aapt2" link -I "$ANDROID_HOME/platforms/android-36/android.jar" --manifest "$out/AndroidManifest.xml" -A app/assets -R "$out/res.zip" --auto-add-overlay -o "$out/res.apk"
printf 'android_merged_manifest=%s\nandroid_merged_assets=%s\nandroid_resource_apk=%s\nandroid_custom_package=com.aquaticcalf.canvas\n' "$out/AndroidManifest.xml" "$root/app/assets" "$out/res.apk" > "$out/classes/com/android/tools/test_config.properties"
fi
cp="$(printf '%s:' "$out"/deps/*.jar)$root/.build/zxing.jar"
sdk="$(echo "$out"/sdk/android-all-instrumented-*.jar)"
[ $# -gt 0 ] || set -- all
"$JAVA_HOME/bin/java" -Xmx3g -Djava.library.path="$out/lib" -Drobolectric.offline=true -Drobolectric.dependency.dir="$out/sdk" -Dloud="${LOUD:-false}" -Dshots="$shots" -Dphotos="${PHOTOS:-tests/photos}" \
  --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.nio=ALL-UNNAMED --add-opens java.base/java.io=ALL-UNNAMED --add-opens java.base/java.net=ALL-UNNAMED --add-opens java.base/java.text=ALL-UNNAMED --add-opens java.base/jdk.internal.access=ALL-UNNAMED \
  -cp "$out/classes:$cp:$ANDROID_HOME/platforms/android-36/android.jar" dev.bloodnative.tour.RunOne "$@"
