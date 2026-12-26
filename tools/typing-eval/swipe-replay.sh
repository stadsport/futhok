#!/usr/bin/env bash
# Decodes swipes recorded on the phone's swipe practice screen (docs/TYPING_EVAL.md, "Real swipes").
# Usage: tools/typing-eval/swipe-replay.sh RECORDINGS DICT [--errors]
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
(cd "$root" && ./gradlew -q :typing-eval:installDist)
exec java -Djava.library.path="$root/tools/typing-eval/build/host-jni" --enable-native-access=ALL-UNNAMED \
    ${JAVA_OPTS:-} -cp "$root/tools/typing-eval/build/install/typing-eval/lib/*" dev.flowtype.typingeval.SwipeReplay "$@"
