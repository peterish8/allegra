#!/usr/bin/env bash
set -eu
script="$(dirname "$0")/mobile-android-smoke.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Exercise the script's actual step function with a disconnected emulator.
sed -n '/^step() {/,/^}/p' "$script" > "$tmp/step.sh"
set +e
DIAGNOSTICS="$tmp/diagnostics" bash -c 'source "$1"; alive() { return 1; }; finish() { echo diagnostics > "$DIAGNOSTICS"; }; step launch' _ "$tmp/step.sh"
status=$?
set -e
[ "$status" -eq 2 ] || { echo "Expected exit 2, got $status" >&2; exit 1; }
[ -s "$tmp/diagnostics" ] || { echo 'Diagnostics were not collected' >&2; exit 1; }
echo 'Emulator disconnect correctly fails after collecting diagnostics.'
