#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0:$PATH"
debug=app/build/outputs/apk/debug/app-debug.apk
release=app/build/outputs/apk/release/app-release-unsigned.apk
artifacts=("$debug" "$release")
apksigner verify --print-certs "$debug"
if [ "$#" -gt 0 ]; then
  apksigner verify --print-certs "$1"
  artifacts+=("$1")
fi
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT
for apk in "${artifacts[@]}"; do
  echo "$apk"
  unzip -qt "$apk"
  zipalign -c -P 16 4 "$apk"
  aapt dump badging "$apk" > "$tmp/info"
  grep -F "package: name='dev.aetherflow.launcher'" "$tmp/info"
  grep -Fx "sdkVersion:'29'" "$tmp/info"
  grep -Fx "targetSdkVersion:'35'" "$tmp/info"
  aapt dump xmltree "$apk" AndroidManifest.xml > "$tmp/manifest"
  grep -F 'android.intent.category.HOME' "$tmp/manifest"
  for abi in arm64-v8a armeabi-v7a x86_64; do
    echo "$abi"
    lib="$abi/libaetherflow_core.so"
    unzip -p "$apk" "lib/$lib" >"$tmp/library"
    cmp "$tmp/library" "app/src/main/jniLibs/$lib"
    readelf -Ws "$tmp/library" >"$tmp/symbols"
    grep -F 'Java_dev_aetherflow_bridge_AetherNative_exchange' "$tmp/symbols"
    if [ "$abi" != armeabi-v7a ]; then
      readelf -lW "$tmp/library" | awk '/LOAD/ && $NF !~ /^0x(4000|8000|10000)$/ {exit 1}'
    fi
  done
done
sha256sum "${artifacts[@]}"
