#!/usr/bin/env bash
# walk.sh app.apk eye.apk chapter...   installs the app on the running emulator and records chapters from walks.py ("crawl:..." presses every button instead)
# With LIVE=true the app talks to the real catalogue; otherwise tools/mock-api.mjs answers it.
set -uo pipefail
adb() { timeout 60 "$(type -P adb)" "$@"; }  # when an emulator dies, adb waits for it for ever
apk=$(realpath "$1"); eye=$(realpath "$2"); shift 2; cd "$(dirname "$0")"; export WALK_OUT="${WALK_OUT:-$PWD/../../build/walk}"; mkdir -p "$WALK_OUT"
adb shell settings put system screen_off_timeout 1800000; adb shell settings put secure show_ime_with_hard_keyboard 0; adb shell svc power stayon true
w=$(adb shell wm size | grep -oE '[0-9]+x' | tail -1 | tr -d x); adb shell wm density $((w * 420 / 1080))
# The first minute after a boot belongs to the system. A dialog of its own over the app would end the walk.
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 1
adb shell settings put secure immersive_mode_confirmations confirmed; adb shell cmd bluetooth_manager disable > /dev/null 2>&1
for p in com.google.android.apps.youtube.music com.google.android.youtube com.google.android.apps.photos com.google.android.googlequicksearchbox; do adb shell pm disable-user --user 0 $p > /dev/null 2>&1; done
if [ "${LIVE:-false}" != true ]; then
  [ -s "${WALK_CANVAS:-}" ] && export MOCK_CANVAS="$WALK_CANVAS"
  node ../mock-api.mjs > "$WALK_OUT/mock.txt" 2>&1 & sleep 1
fi
adb install -r -g "$apk" > /dev/null && adb install -r -g "$eye" > /dev/null || exit 1
[ -n "${WALK_HWUI:-}" ] && adb shell setprop debug.hwui.renderer "$WALK_HWUI"
# Wait until the phone has finished waking up, so that its own work is not mistaken for a slow app.
for i in $(seq 30); do load=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${load:-9}" -lt 4 ] && break; sleep 2; done; echo "settled after $((i * 2)) s, load $load"
for i in $(seq 20); do adb shell dumpsys connectivity | grep -c '&VALIDATED' > /dev/null && break; sleep 2; done; echo "on the network after $((i * 2)) s"
python3 walks.py "$@"; code=$?
timeout 10 "$(type -P adb)" shell true || { echo "the emulator hangs, its busiest threads:"; top -H -b -n 1 | sed -n 1,25p; exit 3; }
adb logcat -d > "$WALK_OUT/log.txt" 2>&1 || true; [ "${LIVE:-false}" = true ] && grep -v MessagingApp "$WALK_OUT/log.txt" | grep -E "ExoPlaybackException|PlaybackException|UnknownHost|SocketTimeout|Response code|HttpDataSource" | cut -c1-260 | sort | uniq -c | sort -rn | head -12
grep -A18 'FATAL EXCEPTION' "$WALK_OUT/log.txt" | cut -c1-240 | head -60
adb shell dumpsys gfxinfo com.peterish8.luvlyrics.next > "$WALK_OUT/gfx.txt" 2>&1 || true; grep -E 'Total frames|Janky frames:|th percentile' "$WALK_OUT/gfx.txt" | head -6
exit $code
