#!/usr/bin/env bash
# Builds LatinIME's native engine for this computer, from the same sources the app uses
# (ime/src/main/cpp/CMakeLists.txt), with -DHOST_TOOL. Usage: build-host-jni.sh OUTPUT.so
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
latinime="$root/third_party/latinime/native/jni"
out="$1"
java_home="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
mapfile -t sources < <(grep -oE '\$\{LATINIME\}/[^ )]+\.cpp' "$root/ime/src/main/cpp/CMakeLists.txt" \
    | sed "s|\${LATINIME}|$latinime|")
mkdir -p "$(dirname "$out")"
clang++ -std=c++17 -O2 -fPIC -shared -DHOST_TOOL -w \
    -I"$latinime" -I"$latinime/src" -I"$java_home/include" -I"$java_home/include/linux" \
    "${sources[@]}" -o "$out"
