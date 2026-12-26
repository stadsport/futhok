#!/usr/bin/env bash
# Runs AOSP's dicttool on this computer (docs/DICTIONARY.md). Builds it on first use: the Java
# tool with Gradle, and LatinIME's native library, which dicttool needs to read dictionaries,
# with the system's clang++ from the same sources the app uses (ime/src/main/cpp/CMakeLists.txt).
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
out="$root/tools/dicttool/build"
jni="$out/host-jni"
latinime="$root/third_party/latinime/native/jni"

if [[ ! -x "$out/install/dicttool/bin/dicttool" ]]; then
    (cd "$root" && ./gradlew -q :dicttool:installDist)
fi
if [[ ! -f "$jni/libjni_latinime.so" ]]; then
    "$root/tools/dicttool/build-host-jni.sh" "$jni/libjni_latinime.so"
fi
JAVA_OPTS="-Djava.library.path=$jni --enable-native-access=ALL-UNNAMED" \
    exec "$out/install/dicttool/bin/dicttool" "$@"
