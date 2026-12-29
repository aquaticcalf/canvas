#!/bin/bash
# Builds whisper.cpp and android/ears.c into one library. It is kept in .build, so it is only slow once.
# usage: [ARCH=armv8-a] tools/ears.sh <aarch64|x86_64|host> <out.so>
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"; for_="$1"; to="$2"; arch="${ARCH:-}"
commit=2eeeba56e9edd762b4b38467bab96c2517163158
src="$root/.build/whisper"
if [ ! -f "$src/CMakeLists.txt" ] || [ "$(git -C "$src" rev-parse HEAD)" != "$commit" ]; then
  rm -rf "$src"; git init -q "$src"
  git -C "$src" fetch -q --depth 1 https://github.com/ggml-org/whisper.cpp "$commit"
  git -C "$src" -c advice.detachedHead=false checkout -q FETCH_HEAD
fi
made="$root/.build/ears/$for_-${arch:-plain}"
if [ ! -f "$made/libears.so" ] || [ android/ears.c -nt "$made/libears.so" ] || [ tools/ears.sh -nt "$made/libears.so" ]; then
  mkdir -p "$made"
  flags=(-DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DWHISPER_BUILD_TESTS=OFF -DWHISPER_BUILD_SERVER=OFF -DWHISPER_BUILD_EXAMPLES=OFF -DGGML_OPENMP=OFF -DGGML_NATIVE=OFF -DGGML_LLAMAFILE=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON "-DCMAKE_C_FLAGS=${arch:+-march=$arch} -ffunction-sections -fdata-sections" "-DCMAKE_CXX_FLAGS=${arch:+-march=$arch} -ffunction-sections -fdata-sections")
  if [ "$for_" = host ]; then cc=(cc "-I$JAVA_HOME/include" "-I$JAVA_HOME/include/linux"); link=(-lstdc++ -lpthread)
  else
    abi=arm64-v8a; if [ "$for_" = x86_64 ]; then abi=x86_64; fi
    flags+=(-DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" -DANDROID_ABI=$abi -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static)
    cc=("$(echo "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/clang++)" "--target=$for_-linux-android29"); link=(-static-libstdc++ -llog -Wl,-z,max-page-size=16384 -Wl,-z,defs -s)
  fi
  cmake -S "$src" -B "$made/make" "${flags[@]}" >"$made/log.txt" 2>&1 || { tail -20 "$made/log.txt" >&2; exit 1; }
  # Emulators read a little too far in cvtps2pd, which the compiler makes of one loop in whisper.cpp.
  if [ "$for_" = x86_64 ]; then sed -i 's/ -O3 / -O1 /' "$made/make/src/CMakeFiles/whisper.dir/flags.make"; fi
  cmake --build "$made/make" -j "$(nproc)" >>"$made/log.txt" 2>&1 || { tail -20 "$made/log.txt" >&2; exit 1; }
  "${cc[@]}" -shared -fPIC -O2 -I"$src/include" -I"$src/ggml/include" -x c android/ears.c -x none -Wl,--gc-sections -Wl,--start-group $(find "$made/make" -name '*.a') -Wl,--end-group "${link[@]}" -lm -o "$made/libears.so"
fi
cp "$made/libears.so" "$to"
