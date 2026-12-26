#!/usr/bin/env bash
# Measures typing quality with LatinIME's engine on this computer (docs/TYPING_EVAL.md).
# Usage: tools/typing-eval/typing-eval.sh SENTENCES LIMIT SEED DICT...
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
(cd "$root" && ./gradlew -q :typing-eval:installDist)
JAVA_OPTS="-Djava.library.path=$root/tools/typing-eval/build/host-jni --enable-native-access=ALL-UNNAMED" \
    exec "$root/tools/typing-eval/build/install/typing-eval/bin/typing-eval" "$@"
