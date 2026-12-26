#!/usr/bin/env bash
# Measures swipe typing with LatinIME's engine on this computer (docs/TYPING_EVAL.md).
# Usage: tools/typing-eval/swipe-eval.sh SENTENCES LIMIT SEED DICT...
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
(cd "$root" && ./gradlew -q :typing-eval:installDist)
exec java -Djava.library.path="$root/tools/typing-eval/build/host-jni" --enable-native-access=ALL-UNNAMED \
    ${JAVA_OPTS:-} -cp "$root/tools/typing-eval/build/install/typing-eval/lib/*" dev.flowtype.typingeval.SwipeMain "$@"
