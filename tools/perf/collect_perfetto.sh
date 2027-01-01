#!/usr/bin/env bash
# Records five comparable scroll runs of Spotify's Home tab on the attached device.
# Usage: collect_perfetto.sh baseline|module|idle [output-directory]
#
# Before running: unlock the phone, leave Spotify on the Home tab and do not touch it. For "module"
# and "idle", enable the module and its diagnostics toggle, then restart Spotify.
# It only swipes: no taps, no force-stop, so playback and account state are untouched.
set -euo pipefail
export MSYS_NO_PATHCONV=1

label=${1:?usage: collect_perfetto.sh baseline|module|idle [output-directory]}
out=${2:-perf-results}
runs=5
[ "$label" = idle ] && runs=1
here=$(cd "$(dirname "$0")" && pwd)
adb=${ADB:-adb}
remote=/data/misc/perfetto-traces/spotenhance.pftrace
mkdir -p "$out"

focused() { "$adb" shell dumpsys window | grep -m1 mCurrentFocus; }
require_spotify() {
    focused | grep -q com.spotify.music || { echo "Spotify is not in the foreground; stopping." >&2; exit 2; }
}

require_spotify
read -r width height < <("$adb" shell wm size | tail -1 | tr -d '\r' | sed -E 's/.* ([0-9]+)x([0-9]+)/\1 \2/')
x=$((width / 2)); low=$((height * 70 / 100)); high=$((height * 30 / 100))

{
    "$adb" shell getprop ro.product.model
    "$adb" shell dumpsys package com.spotify.music | grep -E 'versionName|versionCode' | head -2
    "$adb" shell dumpsys package io.github.igorcv88.spotenhance | grep -E 'versionName' | head -1 || true
} > "$out/$label-environment.txt"

for run in $(seq 1 $runs); do
    require_spotify
    "$adb" shell dumpsys thermalservice | grep 'Thermal Status' > "$out/$label$run-state.txt"
    "$adb" shell perfetto -c - --txt -o $remote < "$here/spotenhance.pbtx" &
    recorder=$!
    sleep 2
    if [ "$label" != idle ]; then
        for direction in up up up up down down down down; do
            if [ $direction = up ]; then from=$low; to=$high; else from=$high; to=$low; fi
            "$adb" shell input swipe $x $from $x $to 300
            sleep 1
        done
    fi
    wait $recorder
    require_spotify
    "$adb" pull $remote "$out/$label$run.pftrace" > /dev/null
    "$adb" shell rm -f $remote
    "$adb" shell dumpsys thermalservice | grep 'Thermal Status' >> "$out/$label$run-state.txt"
    "$adb" shell dumpsys meminfo com.spotify.music | grep -E 'TOTAL PSS|Graphics|GL mtrack|EGL mtrack' \
        >> "$out/$label$run-state.txt" || true
    echo "$label run $run recorded"
    sleep 30
done
