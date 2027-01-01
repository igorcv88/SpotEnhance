#!/usr/bin/env bash
# Checks the lab's decoder, analyzer and mixer with the attached device's own codecs. Silent and
# off-screen: installs nothing, opens no app and removes its files afterwards.
# First run ./gradlew :lab:assembleDebug in localmixlab.
set -euo pipefail
export MSYS_NO_PATHCONV=1

native() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

here=$(cd "$(dirname "$0")" && pwd)
sdk=$(native "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}")
jar="$sdk/platforms/android-36/android.jar"
classes="$here/../../../localmixlab/lab/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"
d8="$sdk/build-tools/36.0.0/d8"; [ -f "$d8.bat" ] && d8="$d8.bat"
adb=${ADB:-adb}
remote=/data/local/tmp/lab_probe
work=$(mktemp -d); out=$(native "$work")
trap 'rm -rf "$work"' EXIT

separator=:; command -v cygpath > /dev/null && separator=';'
javac -nowarn -d "$out" -classpath "$jar$separator$(native "$classes")" "$(native "$here/Probe.java")"
inputs=()
while IFS= read -r file; do inputs+=("$(native "$file")"); done < <(
    find "$work" -name '*.class'
    find "$classes" -name '*.class' | grep -E '/localmixlab/(AtomicFiles|analysis/|audio/|mix/)')
"$d8" --min-api 33 --lib "$jar" --output "$out" "${inputs[@]}"

"$adb" shell mkdir -p $remote
"$adb" push "$out/classes.dex" $remote/probe.dex > /dev/null
status=0
"$adb" shell "CLASSPATH=$remote/probe.dex timeout 90 app_process /system/bin io.github.igorcv88.localmixlab.probe.Probe $remote 2>&1" || status=$?
"$adb" shell rm -rf $remote
exit $status
