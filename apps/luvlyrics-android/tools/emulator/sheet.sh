#!/usr/bin/env bash
# sheet.sh out.jpg [a b c]   puts pictures from WALK_OUT on one sheet, 270 px wide each, at most twelve in a row. Without names: all of them.
set -euo pipefail
out=$1; shift; from="${WALK_OUT:-$(dirname "$0")/../../build/walk}"; [ $# = 0 ] && set -- $(cd "$from" && ls *.png | grep -v '^dot.png$' | sed 's/\.png$//')
in=(); f=""; l=""; n=0; for x in "$@"; do in+=(-i "$from/$x.png"); f+="[$n:v]scale=270:600:force_original_aspect_ratio=decrease,pad=276:606:(ow-iw)/2:(oh-ih)/2:color=0x333333,setsar=1[v$n];"; l+="[v$n]"; n=$((n+1)); done
[ $n = 0 ] && { echo "no pictures"; exit 0; }; c=$((n < 12 ? n : 12)); ffmpeg -v error -y "${in[@]}" -filter_complex "$f${l}concat=n=$n:v=1,tile=${c}x$(((n+c-1)/c))" -frames:v 1 -q:v 3 "$out"; echo "$n pictures on $out"
