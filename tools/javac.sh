#!/bin/bash
# Quick compile check of the Java side. usage: javac.sh <host checkout with patch> <zxing.jar> <onnxruntime classes.jar> <out>
set -euo pipefail
cd "$(dirname "$0")/.."
rm -rf "$4"; mkdir -p "$4"
javac --release 11 -nowarn -Xlint:-options -cp "$ANDROID_HOME/platforms/android-36/android.jar:$2:$3" -d "$4" "$1"/standalone/android/src/dev/bloodnative/tour/*.java android/src/*.java 2>&1 | grep -v -E '^Picked|^Note' || true
