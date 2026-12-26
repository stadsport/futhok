#!/usr/bin/env bash
# Checks on a phone or emulator that Android lets only FlowType's ":models" process use the
# internet, and lists any internet socket the app holds right now, such as during dictation
# (docs/GUARDRAILS.md). Reads process and socket tables only; needs a debug build.
# Usage: tools/privacy/check-network.sh [PACKAGE]   (ANDROID_SERIAL picks the device)
set -euo pipefail
package="${1:-dev.flowtype.app}"
inet=3003 # the Linux group Android gives processes that may open internet sockets
adb="$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")"
processes="$("$adb" shell ps -A -o PID,NAME | tr -d '\r' | awk -v p="$package" '$2 == p || index($2, p ":") == 1 {print $1, $2}')"
[ -n "$processes" ] || { echo "$package is not running"; exit 2; }
failed=0
while read -r pid name; do
    groups=" $("$adb" shell run-as "$package" cat "/proc/$pid/status" </dev/null | tr -d '\r' | awk '/^Groups:/ {$1 = ""; print}') "
    [ -n "${groups// /}" ] || { echo "FAIL $name: could not read its groups"; failed=1; continue; }
    if [[ "$groups" == *" $inet "* ]]; then may=yes; else may=no; fi
    if [[ "$name" == *:models ]]; then want=yes; else want=no; fi
    if [ "$may" = "$want" ]; then echo "ok   $name: internet $may"; else echo "FAIL $name: internet $may"; failed=1; fi
done <<< "$processes"
# Internet sockets of the app's user ID, open or listening, from the kernel's tables.
uid="$("$adb" shell run-as "$package" id -u </dev/null | tr -d '\r')"
sockets="$("$adb" shell cat /proc/net/tcp /proc/net/tcp6 /proc/net/udp /proc/net/udp6 </dev/null | tr -d '\r' \
    | awk -v u="$uid" '$1 ~ /^[0-9]+:$/ && $8 == u' | wc -l | tr -d ' ')"
if [ "$sockets" = 0 ]; then echo "ok   internet sockets of uid $uid: 0"; else echo "FAIL internet sockets of uid $uid: $sockets"; failed=1; fi
exit $failed
