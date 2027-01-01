#!/usr/bin/env bash
# Opens an APK on a running emulator three times without internet and fails when it crashes, hangs or never draws.
#   tools/launch-check.sh app.apk [folder for the picture and the log]
set -euo pipefail
apk="$1"; out="${2:-launch}"; pkg=com.peterish8.luvlyrics.next; page="$pkg/com.peterish8.luvlyrics.MainActivity"; mkdir -p "$out"
# Every call has a limit: when an emulator dies, adb waits for it for ever.
adb() { timeout 60 "$(type -P adb)" "$@"; }
keep() { adb logcat -d > "$out/log.txt" 2>&1 || true; adb exec-out screencap -p > "$out/screen.png" 2>/dev/null || true; }
fail() { echo "::error::$1"; keep; grep -A25 'FATAL EXCEPTION' "$out/log.txt" || true; exit 1; }

adb install -r "$apk" > /dev/null
# No internet: nothing real is called, and starting without a connection is what must always work.
adb shell cmd connectivity airplane-mode enable
for run in 1 2 3; do
  adb logcat -c; adb shell am force-stop "$pkg"
  adb shell am start -W -n "$page" | grep -q 'Status: ok' || fail "Launch $run did not start"
  for _ in $(seq 20); do adb logcat -d -s ActivityTaskManager:I | grep -q "Fully drawn $pkg" && break; sleep 1; done
  adb logcat -d -s ActivityTaskManager:I | grep "Fully drawn $pkg" || fail "Launch $run never finished drawing"
  # What starts after the first frame gets time to fail too.
  sleep 5
  adb shell pidof "$pkg" > /dev/null || fail "Launch $run closed by itself"
  if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $pkg"; then fail "Launch $run crashed"; fi
done
keep; echo "Three launches without internet: drawn, still open, no crash."
