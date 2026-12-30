#!/bin/bash
# Builds the app. usage: tools/build.sh [check|test|apk|install [device]]
#   needs ANDROID_HOME (platform 36, build-tools 36.0.0), ANDROID_NDK_HOME, JAVA_HOME and blood 0.0.25
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"
exec 2> >(grep -v "^Picked up" >&2)
out="$root/.build"
kit="$out/blood-native"
commit=84aebff883f27b1ef1a85d30f5f4a7998cd39a2a
ort=1.22.0
mkdir -p "$out"

if [ ! -f "$out/kit-$commit" ] || ! cmp -s "$out/host.patch" android/host.patch; then
  if [ ! -d "$kit/.git" ]; then git clone -q https://github.com/erkamyaman/blood-native "$kit"; fi
  git -C "$kit" cat-file -e "$commit" 2>/dev/null || git -C "$kit" fetch -q origin "$commit"
  git -C "$kit" checkout -qf "$commit"
  git -C "$kit" apply "$root/android/host.patch"
  cp android/host.patch "$out/host.patch"
  touch "$out/kit-$commit"
fi
rm -rf app/.blood-native
mkdir -p app/.blood-native
cp -R "$kit/blood/native" "$kit/standalone/host" app/.blood-native/
cp android/pixels.blood app/.blood-native/host/

case "${1:-apk}" in
  check) python3 tools/system.py; cd app; exec blood check app ;;
  test) cd app; exec blood test app ;;
  apk|install) ;;
  *) sed -n 2,3p "$0"; exit 2 ;;
esac

sdk="${ANDROID_HOME:?Set ANDROID_HOME}"
tools/models.sh
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-36/android.jar"
bin="$(echo "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}"/toolchains/llvm/prebuilt/*/bin)"
java="${JAVA_HOME:?Set JAVA_HOME}/bin"
stage="$out/apk"
lib="$stage/lib/arm64-v8a"
rm -rf "$stage" "$out/classes" "$out/assets" "$out/layout"
mkdir -p "$lib" "$out/classes" "$out/assets" "$out/layout"

"$kit/standalone/android/qr.sh" "$out" >/dev/null
aar="$out/onnxruntime-android-$ort.aar"
if [ ! -f "$aar" ]; then
  curl -fsS --retry 3 "https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ort/onnxruntime-android-$ort.aar" -o "$aar.new"
  mv "$aar.new" "$aar"
fi
echo "04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2  $aar" | sha256sum -c - >/dev/null
unzip -qo "$aar" classes.jar 'jni/arm64-v8a/*' -d "$out/ort"
cp "$out"/ort/jni/arm64-v8a/*.so "$lib/"

# The ears once for every phone and once with the faster sums of newer ones.
ARCH=armv8-a tools/ears.sh aarch64 "$lib/libears.so"
ARCH=armv8.2-a+dotprod+fp16 tools/ears.sh aarch64 "$lib/libears82.so"

# Java and Blood don't need each other, so they build at the same time.
(
"$java/javac" --release 11 -nowarn -Xlint:-options -cp "$platform:$out/zxing.jar:$out/ort/classes.jar" -d "$out/classes" "$kit"/standalone/android/src/dev/bloodnative/tour/*.java android/src/*.java 2>&1 | { grep -v '^Note' || true; }
"$java/jar" cf "$out/app.jar" -C "$out/classes" .
"$java/java" -cp "$tools/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 29 --lib "$platform" --pg-conf android/keep.pro --output "$stage" "$out/app.jar" "$out/zxing.jar" "$out/ort/classes.jar"
) &
shrink=$!
cp -R "$kit/standalone/layout/workspace.blood" "$kit/standalone/layout/src" "$out/layout/"
(cd "$out/layout" && blood build layout --release --rt-prefix bnl --emit cdylib --target android-arm64 -o "$lib/liblayout.so") &
layout=$!
(cd app && blood build bn_host --release --emit cdylib --target android-arm64 -o "$lib/libbloodapp.so")
wait "$layout"
"$bin/clang" --target=aarch64-linux-android29 -I"$kit/packages/blood-native/ios" -I"$kit/standalone/layout" -O2 -fPIC -shared -Wl,-z,max-page-size=16384 \
  "$kit/standalone/android/bridge.c" android/pixels.c "$kit/standalone/layout/adapter.c" -Wl,--no-undefined -L"$lib" -lbloodapp -llayout -lm -llog -o "$lib/libbloodnative.so"
"$bin/llvm-strip" --strip-unneeded "$lib"/*.so

read -r version code < <(python3 -c 'import json; p = json.load(open("app/plasma.json")); print(p["version"], p["build"])')
cp -R app/assets/. "$out/assets/"
cp "$kit/standalone/android/ZXing-LICENSE.txt" android/licenses/* "$out/assets/"
"$tools/aapt2" compile --dir android/res -o "$out/res.zip"
"$tools/aapt2" link -I "$platform" --manifest android/AndroidManifest.xml -0 .onnx -0 .bin --rename-manifest-package com.aquaticcalf.canvas --version-name "$version" --version-code "$code" \
  -A "$out/assets" -R "$out/res.zip" --auto-add-overlay -o "$out/unsigned.apk"
wait "$shrink"
(cd "$stage" && zip -qr "$out/unsigned.apk" classes*.dex lib)
"$tools/zipalign" -f -P 16 4 "$out/unsigned.apk" "$out/aligned.apk"
key="${CANVAS_KEYSTORE:-$out/debug.keystore}"
if [ ! -f "$key" ]; then "$java/keytool" -genkeypair -keystore "$key" -alias canvas -storepass android -keypass android -keyalg RSA -validity 10000 -dname "CN=Canvas" 2>/dev/null; fi
"$tools/apksigner" sign --ks "$key" --ks-pass "${CANVAS_KEYSTORE_PASS:-pass:android}" --out "$out/Canvas.apk" "$out/aligned.apk"
ls -lh "$out/Canvas.apk" | awk '{print $5, $9}'
if [ "${1:-apk}" = install ]; then
  adb=("$sdk/platform-tools/adb"); if [ -n "${2:-}" ]; then adb+=(-s "$2"); fi
  "${adb[@]}" install --no-incremental -r "$out/Canvas.apk"
  "${adb[@]}" shell am start -W -S -n com.aquaticcalf.canvas/dev.bloodnative.tour.MainActivity
fi
