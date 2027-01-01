#!/usr/bin/env bash
# reel.sh folder chapter...   films chapters of tools/emulator/walks.py on this computer, picture by picture, 60 a second, into folder/chapter.mp4.
# The app is the real one and so are its movements, but time stands still while each picture is drawn: such a film shows how it looks and never how fast it is.
# Needs the mock server on :9099 and ffmpeg. A minute of film takes about six; BOOTH_EVERY=2 keeps 30 a second and takes half.
set -euo pipefail
cd "$(dirname "$0")/.."; out=$(realpath -m "$1"); shift; mkdir -p "$out"; export WALK_OUT="$out/work"; mkdir -p "$WALK_OUT"
for c in "$@"; do
  r="$out/work/$c"; rm -rf "$r"; mkdir -p "$r"; python3 -B tools/emulator/walks.py --steps "$c" > "$r/steps.txt"
  text=1; phone=w411dp-h914dp-normal-long-notround-any-280dpi-keyshidden-nonav
  case $c in
    large) text=2;;
    tablet) phone=w720dp-h1152dp-large-notlong-notround-port-240dpi-keyshidden-nonav;;
    offline) echo "$c needs an emulator: this computer cannot cut the app off"; continue;;
  esac
  BOOTH_TEXT="$text" BOOTH="$r/steps.txt" BOOTH_REEL="$r" BOOTH_OUT="$r" BOOTH_PHONE="${BOOTH_PHONE:-$phone}" ./gradlew :app:testDebugUnitTest --tests '*Booth' -PapiUrl=http://127.0.0.1:${MOCK_PORT:-9099} --console=plain 2>&1 | grep -E '^e: |NOT FOUND|STEP FAILED|booth:|FAILED|went wrong|BUILD' || true
  ffmpeg -v error -y -framerate $((60 / ${BOOTH_EVERY:-1})) -i "$r/%06d.jpg" -vf "crop=trunc(iw/2)*2:trunc(ih/2)*2" -c:v libx264 -preset veryfast -crf 14 -pix_fmt yuv420p "$WALK_OUT/$c.raw.mp4"; cp "$r/reel.json" "$WALK_OUT/$c.json"; mkdir -p "$out/pages"; cp "$r"/*.png "$out/pages/" 2>/dev/null || true; rm -f "$r"/*.jpg
  python3 -B tools/emulator/cut.py "$out/$c.mp4" "$c"
done
