#!/usr/bin/env bash
# Records five scroll runs of LocalMixLab on the attached device.
# Usage: collect_perfetto.sh baseline|playing [output-directory]
#
# Before running: unlock the phone, set the display to 120 Hz, open LocalMixLab with a transition
# loaded and do not touch it. For "playing", press Play transition first and use tracks long enough
# to last about three minutes. The script only swipes.
set -euo pipefail
export MSYS_NO_PATHCONV=1

label=${1:?usage: collect_perfetto.sh baseline|playing [output-directory]}
case $label in baseline | playing) ;; *) echo "unknown label $label" >&2; exit 2 ;; esac
out=${2:-perf-results}
here=$(cd "$(dirname "$0")" && pwd)
adb=${ADB:-adb}
app=io.github.igorcv88.localmixlab
remote=/data/misc/perfetto-traces/localmixlab.pftrace
mkdir -p "$out"

require_state() {
    local pid playing=baseline
    "$adb" shell dumpsys window | grep -m1 mCurrentFocus | grep -q "$app" \
        || { echo "LocalMixLab is not in the foreground; stopping." >&2; exit 2; }
    pid=$("$adb" shell pidof "$app" | tr -d '\r')
    if "$adb" shell dumpsys audio | grep 'AudioPlaybackConfiguration' | grep "/$pid " | grep -q 'state:started'; then
        playing=playing
    fi
    [ "$playing" = "$label" ] || { echo "Expected a $label run, but the app is $playing; stopping." >&2; exit 2; }
}

record_state() {
    "$adb" shell dumpsys thermalservice | grep -m1 'Thermal Status' || true
    "$adb" shell dumpsys battery | grep -E 'level|temperature|powered: true' || true
    "$adb" shell dumpsys display | grep -m1 -oE 'renderFrameRate [0-9.]+' || true
    "$adb" shell dumpsys meminfo "$app" | grep -m1 'TOTAL PSS' || true
}

read -r width height < <("$adb" shell wm size | tail -1 | tr -d '\r' | sed -E 's/.* ([0-9]+)x([0-9]+)/\1 \2/')
x=$((width / 2)); low=$((height * 70 / 100)); high=$((height * 30 / 100))

for run in 1 2 3 4 5; do
    require_state
    record_state > "$out/$label$run-state.txt"
    "$adb" shell perfetto -c - --txt -o $remote < "$here/localmixlab.pbtx" &
    recorder=$!
    sleep 2
    for direction in up down up down up down up down; do
        if [ $direction = up ]; then from=$low; to=$high; else from=$high; to=$low; fi
        "$adb" shell input swipe $x $from $x $to 300
        sleep 1
    done
    wait $recorder
    require_state
    "$adb" pull $remote "$out/$label$run.pftrace" > /dev/null
    "$adb" shell rm -f $remote
    record_state >> "$out/$label$run-state.txt"
    echo "$label run $run recorded"
    sleep 15
done
