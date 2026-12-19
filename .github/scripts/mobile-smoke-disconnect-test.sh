#!/usr/bin/env bash
set -eu
script="$(dirname "$0")/mobile-android-smoke.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Exercise the script's actual step and finish functions with a disconnected emulator.
sed -n '/^step() {/,/^}/p; /^finish() {/,/^}/p' "$script" > "$tmp/functions.sh"
echo '[diag: fake live log' > "$tmp/logcat-live.txt"
set +e
OUT="$tmp" PKG=com.lyricflow.app MODE=full TOP_PID=99999999 bash -c '
  source "$1"
  alive() { return 1; }
  host_diag() { echo emulator-disconnected > "$OUT/host.txt"; }
  adb() { return 1; }
  step launch
' _ "$tmp/functions.sh"
status=$?
set -e
[ "$status" -eq 2 ] || { echo "Expected exit 2, got $status" >&2; exit 1; }
[ -s "$tmp/host.txt" ] && [ -s "$tmp/logcat.txt" ] && [ -s "$tmp/pid.txt" ] || {
  echo 'Expected diagnostics were not collected' >&2; exit 1;
}
cmp "$tmp/logcat-live.txt" "$tmp/logcat.txt" || { echo 'Live log fallback was not retained' >&2; exit 1; }
echo 'Emulator disconnect correctly fails after collecting diagnostics.'
