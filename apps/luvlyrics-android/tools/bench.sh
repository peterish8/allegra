#!/usr/bin/env bash
# bench.sh app.apk eye.apk [launch frames sound offline search]   measures the app on a running emulator against tools/mock-api.mjs.
# The numbers compare builds on one machine. They are never phone numbers. The table is written to WALK_OUT/bench.md.
set -uo pipefail
apk=$(realpath "$1"); eye=$(realpath "$2"); shift 2; cd "$(dirname "$0")/emulator"; export WALK_OUT="${WALK_OUT:-$PWD/../../build/bench}"; mkdir -p "$WALK_OUT"
adb() { timeout 90 "$(type -P adb)" "$@"; }
adb shell svc power stayon true; adb shell settings put global hide_error_dialogs 1; w=$(adb shell wm size | grep -oE '[0-9]+x' | tail -1 | tr -d x); adb shell wm density $((w * 420 / 1080))
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
[ -n "${WALK_HWUI:-}" ] && adb shell setprop debug.hwui.renderer "$WALK_HWUI"
node ../mock-api.mjs > "$WALK_OUT/mock.txt" 2>&1 & mock=$!; sleep 1
adb install -r -g "$apk" > /dev/null && adb install -r -g "$eye" > /dev/null || exit 1
adb shell cmd package compile -m speed-profile -f com.peterish8.luvlyrics.next   # as an app store phone would have it after a night
for i in $(seq 40); do load=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${load:-9}" -lt 2 ] && break; sleep 2; done; echo "settled after $((i * 2)) s, load $load"
python3 -B bench.py "$@"; code=$?; kill $mock; exit $code
