#!/usr/bin/env bash
# sheet.sh out.jpg a b c   puts pictures from WALK_OUT side by side, 400 px wide each
set -euo pipefail
out=$1; shift; from="${WALK_OUT:-$(dirname "$0")/../../build/walk}"
in=(); f=""; l=""; n=0; for x in "$@"; do in+=(-i "$from/$x.png"); f+="[$n:v]scale=400:-1[v$n];"; l+="[v$n]"; n=$((n+1)); done
ffmpeg -v error -y "${in[@]}" -filter_complex "$f${l}concat=n=$n:v=1,tile=${n}x1" -frames:v 1 -q:v 3 "$out"
