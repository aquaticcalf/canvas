#!/bin/bash
# Tries videos, sounds, exports and stickers with the codecs of a real Android: a phone on USB or an emulator.
# Nothing is installed. The code runs from /data/local/tmp.
# usage: tests/device/run.sh [out-folder] [test,test...]    needs ffmpeg and a tools/build.sh apk from before
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$PWD"; out="$root/.build/device"; to="${1:-$out/out}"; far=/data/local/tmp/canvas
adb="$ANDROID_HOME/platform-tools/adb"; tools="$ANDROID_HOME/build-tools/36.0.0"; platform="$ANDROID_HOME/platforms/android-36/android.jar"
kit="$root/.build/blood-native"; rm -rf "$out/classes"; mkdir -p "$out/classes" "$out/in" "$out/dex" "$to"
exec 2> >(grep -v "^Picked up\|pushed, 0 skipped" >&2)
"$JAVA_HOME/bin/javac" --release 17 -nowarn -Xlint:-options -cp "$platform:.build/ort/classes.jar:.build/zxing.jar:.build/classes" -d "$out/classes" android/src/*.java tests/device/Device.java 2>&1 | { grep -v '^Note' || true; }
"$JAVA_HOME/bin/java" -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 29 --lib "$platform" --classpath .build/classes --output "$out/dex" $(find "$out/classes" .build/classes -name '*.class' | awk -F/classes/ '!seen[$2]++') .build/zxing.jar .build/ort/classes.jar >/dev/null
# Only the loops over pixels are needed, not the whole app.
abi="$("$adb" shell getprop ro.product.cpu.abi | tr -d '\r')"
if [ "$abi" = x86_64 ]; then blood=x86_64-unknown-linux-musl; cc=x86_64-linux-android29; else blood=aarch64-unknown-linux-musl; cc=aarch64-linux-android29; fi
(cd app && BLOOD_CPU=generic blood build bn_host --release --emit staticlib --target "$blood" -o "$out/pixels.a" >/dev/null)
echo '#include <errno.h>
int *__errno_location(void) { return &errno; }' > "$out/errno.c"
"$(ls -d "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin | head -1)/$cc-clang" -shared -fPIC -O2 -Wl,--gc-sections,--exclude-libs,ALL,-z,defs android/pixels.c "$out/errno.c" "$out/pixels.a" -lm -ldl -o "$out/libpixels.so"
tools/ears.sh "${cc%%-*}" "$out/libears.so"
if [ ! -f "$out/in/done" ]; then
  f="ffmpeg -v error -y"; cd "$out/in"
  $f -f lavfi -i "color=black:s=320x180:r=30:d=2,format=yuv420p,geq=lum='16+(40+3*N)*219/255':cb=128:cr=128" -c:v libx264 -g 30 -bf 2 -crf 8 grey.mp4
  $f -f lavfi -i "color=red:s=320x180:r=15:d=1,format=rgb24,geq=r='if(lt(X,160),255,0)':g=0:b='if(lt(X,160),0,255)',format=yuv420p" -c:v libx264 flat.mp4
  $f -display_rotation 270 -i flat.mp4 -c copy turned.mp4
  $f -f lavfi -i "sine=440:r=44100:d=3" -ac 2 tone.mp3
  $f -f lavfi -i "testsrc2=s=640x360:r=30:d=3" -f lavfi -i "sine=880:r=48000:d=3" -c:v libx264 -pix_fmt yuv420p -c:a aac talk.mp4
  $f -f lavfi -i "color=0x00000000:s=120x120:r=10:d=1,format=rgba,geq=r=255:g=120:b=0:a='if(lt(hypot(X-60-30*sin(N*PI/5),Y-60),25),255,0)'" -vf "split[a][b];[a]palettegen[p];[b][p]paletteuse" ball.gif
  $f -f lavfi -i "color=0x00b140:s=320x180:r=30:d=2,format=rgb24,geq=r='if(lt(hypot(X-80-60*T,Y-90),40),255,0)':g='if(lt(hypot(X-80-60*T,Y-90),40),120,177)':b='if(lt(hypot(X-80-60*T,Y-90),40),80,64)',format=yuv420p" -c:v libx264 -crf 12 green.mp4
  touch done; cd "$root"
fi
photos="${PHOTOS:-tests/photos}"
if [ ! -f "$out/in/cat.mp4" ]; then
  # A cat in a round window that goes over a cup of coffee, and someone who speaks clearly.
  ffmpeg -v error -y -loop 1 -t 4 -r 24 -i "$photos/coffee.png" -loop 1 -t 4 -r 24 -i "$photos/chelsea.png" -filter_complex "[0]scale=640:480,setsar=1[a];[1]scale=240:160,format=rgba,geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='if(lt(hypot((X-120)/90,(Y-80)/70),1),255,0)'[b];[a][b]overlay=x='60+80*t':y='160+60*sin(2*t)',format=yuv420p" -c:v libx264 -crf 16 "$out/in/cat.mp4"
  cp .build/whisper/samples/jfk.wav "$out/in/said.wav"
fi
cp tests/device/film.json tests/device/looks.json "$out/in/"
# The runtime of the models for this kind of phone. The app only brings the one for arm64.
if [ ! -f "$out/ort/$abi/libonnxruntime.so" ]; then
  mkdir -p "$out/ort/$abi"
  unzip -qoj .build/onnxruntime-android-*.aar "jni/$abi/*.so" -d "$out/ort/$abi"
fi
# Some tests only, and they may need what the others made.
[ -n "${2:-}" ] || "$adb" shell rm -rf "$far"
"$adb" shell mkdir -p "$far/in"
"$adb" push "$out/dex/classes.dex" .build/Canvas.apk "$out/libpixels.so" "$out/libears.so" "$out/ort/$abi/"*.so "$far/" >/dev/null 2>&1
(cd "$out/in" && "$adb" push grey.mp4 turned.mp4 tone.mp3 talk.mp4 ball.gif green.mp4 cat.mp4 said.wav film.json looks.json "$far/in/" >/dev/null 2>&1)
"$adb" shell "cd $far && CLASSPATH=$far/classes.dex LD_LIBRARY_PATH=$far app_process -Djava.library.path=$far $far dev.bloodnative.tour.Device $far $far/Canvas.apk $far/libpixels.so ${2:-}" | tee "$to/said.txt"
for f in out.mp4 chip.mp4 hand.mp4 out.gif pack looks matte; do "$adb" pull "$far/in/$f" "$to/" >/dev/null 2>&1 || true; done
grep -q "all good" "$to/said.txt"
