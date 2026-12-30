#!/usr/bin/env bash
# walk.sh app.apk chapter   installs the app on the running emulator and records one chapter from walks.py
# With LIVE=true the app talks to the real catalogue; otherwise tools/mock-api.mjs answers it.
set -uo pipefail
apk=$(realpath "$1"); cd "$(dirname "$0")"; export WALK_OUT="${WALK_OUT:-$PWD/../../build/walk}"; mkdir -p "$WALK_OUT"
adb shell settings put system screen_off_timeout 1800000; adb shell settings put secure show_ime_with_hard_keyboard 0; adb shell svc power stayon true
# The first minute after a boot belongs to the system. A dialog of its own over the app would end the walk.
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0
if [ "${LIVE:-false}" != true ]; then
  ffmpeg -v error -y -f lavfi -i "gradients=s=720x960:d=6:speed=0.03" -an -pix_fmt yuv420p "$WALK_OUT/canvas.mp4" 2>/dev/null || true
  [ -s "$WALK_OUT/canvas.mp4" ] && export MOCK_CANVAS="$WALK_OUT/canvas.mp4"
  node ../mock-api.mjs > "$WALK_OUT/mock.txt" 2>&1 & sleep 1
fi
adb install -r -g "$apk" > /dev/null || exit 1
python3 walks.py "$2"; code=$?
adb logcat -d > "$WALK_OUT/$2.log.txt" 2>&1 || true
adb shell dumpsys gfxinfo com.peterish8.luvlyrics.next > "$WALK_OUT/$2.gfx.txt" 2>&1 || true
rm -f "$WALK_OUT/canvas.mp4"; exit $code
