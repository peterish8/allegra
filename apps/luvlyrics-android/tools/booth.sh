#!/usr/bin/env bash
# booth.sh folder "step;step;..."   opens the real app on this computer, without an emulator, and takes pictures of it.
#   tools/booth.sh /tmp/a "shot:stream;tap:Search;shot:search;film:open|40|2|tap:Calm"
# Steps: tap: hold: xy: swipe:x1,y1,x2,y2,ms turn:x,y,radius,from,to,ms text: clear: back: wait:seconds shot:name film:name|frames|every|step list: contrast:name app:trick (Tricks.kt)
# BOOTH_TEXT=2 is the largest text, BOOTH_PHONE is a set of resource qualifiers (w360dp-h740dp-...). The mock server has to run on :9099 (or MOCK_PORT).
# It shows how things look and move, never how fast they are, and nothing makes a sound.
set -euo pipefail
cd "$(dirname "$0")/.."; export BOOTH_OUT="$(realpath -m "$1")" BOOTH="$2"; mkdir -p "$BOOTH_OUT"
curl -sf --noproxy 127.0.0.1 http://127.0.0.1:${MOCK_PORT:-9099}/api/health > /dev/null || { echo "Start the mock server first: node tools/mock-api.mjs"; exit 1; }
./gradlew :app:testDebugUnitTest --tests '*Booth' -PapiUrl=http://127.0.0.1:${MOCK_PORT:-9099} --console=plain 2>&1 | grep -E '^e: |CONTRAST|NOT FOUND|STEP FAILED|booth:|^ *\[|FAILED|error:|Exception|BUILD|went wrong|^> |at com.peterish8' | head -60
