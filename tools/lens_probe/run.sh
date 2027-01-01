#!/usr/bin/env bash
# Runs the module's lens renderer off-screen on the attached device: compiles the AGSL shader on
# the real GPU, checks it blurs, and times frames with 0, 1 and 3 lenses. Installs nothing, touches
# no app, and removes its file afterwards. Run ./gradlew :app:assembleDebug first.
set -euo pipefail
export MSYS_NO_PATHCONV=1

native() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

here=$(cd "$(dirname "$0")" && pwd)
sdk=$(native "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}")
jar="$sdk/platforms/android-36/android.jar"
classes=$(native "$here/../../app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes")
tools=$(ls -d "$sdk"/build-tools/* | tail -1)
d8="$tools/d8"; [ -f "$d8.bat" ] && d8="$d8.bat"
adb=${ADB:-$sdk/platform-tools/adb}
work=$(mktemp -d); out=$(native "$work")
trap 'rm -rf "$work"' EXIT

javac -nowarn -d "$out" -classpath "$jar$(command -v cygpath > /dev/null && echo ';' || echo ':')$classes" \
    "$(native "$here/LensProbe.java")"
inputs=()
while IFS= read -r file; do inputs+=("$(native "$file")"); done < <(
    find "$work" -name '*.class'
    find "$here/../../app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes" -name '*.class' |
        grep -E '/spotenhance/(glass|telemetry|bootstrap/(ConfigSnapshot|FeatureHealth|ModuleLog))')
"$d8" --min-api 33 --lib "$jar" --output "$out" "${inputs[@]}"

"$adb" shell mkdir -p /data/local/tmp/se_probe
"$adb" push "$out/classes.dex" /data/local/tmp/se_probe/probe.dex > /dev/null
status=0
"$adb" shell 'CLASSPATH=/data/local/tmp/se_probe/probe.dex timeout 150 app_process /system/bin io.github.igorcv88.probe.LensProbe 2>&1' || status=$?
"$adb" shell rm -rf /data/local/tmp/se_probe
exit $status
