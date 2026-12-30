#!/bin/bash
# Builds tinyasr and android/ears.c into one library. It is kept in .build, so it is only slow once.
# usage: tools/ears.sh <aarch64|x86_64|host> <out.so>     needs cargo, and rustup for the phone
set -euo pipefail
cd "$(dirname "$0")/.."
root="$PWD"; for_="$1"; to="$2"
commit=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
src="$root/.build/tinyasr"
if [ ! -f "$src/ready" ] || [ "$(cat "$src/ready")" != "$commit" ]; then
  rm -rf "$src"; git init -q "$src"
  # The models in there are big and come from tools/models.sh.
  git -C "$src" fetch -q --depth 1 --filter=blob:none https://github.com/dkaraush/tinyasr "$commit"
  git -C "$src" sparse-checkout set --no-cone /Cargo.toml /LICENSE /src/ /include/
  git -C "$src" -c advice.detachedHead=false checkout -q FETCH_HEAD
  # With its own setting it skips whole sentences of quiet recordings. 0.3 misses fewest words, and still hears none in music.
  sed -i 's/parse_prob("vad_on")?.unwrap_or(0.5)/parse_prob("vad_on")?.unwrap_or(0.3)/; s/vad_on \* 0.7 } else { 0.35 }/vad_on * 0.7 } else { 0.21 }/' "$src/src/model.rs"
  grep -q 'unwrap_or(0.3)' "$src/src/model.rs" && grep -q 'else { 0.21 }' "$src/src/model.rs" || { echo "tinyasr looks different now" >&2; exit 1; }
  echo "$commit" > "$src/ready"
fi
made="$root/.build/ears/tiny-$for_"
if [ ! -f "$made/libears.so" ] || [ android/ears.c -nt "$made/libears.so" ] || [ tools/ears.sh -nt "$made/libears.so" ] || [ "$src/ready" -nt "$made/libears.so" ]; then
  mkdir -p "$made"
  if [ "$for_" = host ]; then target="$(rustc -vV | sed -n 's/^host: //p')"; cc=(cc "-I$JAVA_HOME/include" "-I$JAVA_HOME/include/linux"); link=(-lpthread -ldl)
  else
    target="$for_-linux-android"; rustup target add "$target" >/dev/null 2>&1 || { echo "rustup can't fetch $target" >&2; exit 1; }
    cc=("$(echo "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin/clang)" "--target=$for_-linux-android29"); link=(-llog -ldl -Wl,-z,max-page-size=16384 -Wl,-z,defs -s)
  fi
  cargo build -q --release --features c-api --manifest-path "$src/Cargo.toml" --target "$target" --target-dir "$made/make" >"$made/log.txt" 2>&1 || { tail -20 "$made/log.txt" >&2; exit 1; }
  "${cc[@]}" -shared -fPIC -O2 -I"$src/include" android/ears.c -Wl,--gc-sections -Wl,--exclude-libs,ALL "$made/make/$target/release/libtinyasr.a" "${link[@]}" -lm -o "$made/libears.so"
fi
cp "$made/libears.so" "$to"
