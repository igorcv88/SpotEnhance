#!/usr/bin/env sh
# SpotEnhance — Coleta read-only de baseline e diagnóstico (ADB shell ou Termux)
# Não altera SELinux, propriedades de segurança, permissões nem dados do Spotify.
# Saída redigida: registra apenas modelo, SDK, refresh rate, versão do Spotify e framestats.

set -eu

PKG="com.spotify.music"
MOD_PKG="io.github.igorcv88.spotenhance"
OUT="${1:-/sdcard/Download/spotenhance_baseline_redacted.txt}"

{
  echo "=== SPOTENHANCE READ-ONLY BASELINE ==="
  echo "timestamp_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)"
  echo "model=$(getprop ro.product.model 2>/dev/null || echo unknown)"
  echo "android_release=$(getprop ro.build.version.release 2>/dev/null || echo unknown)"
  echo "android_sdk=$(getprop ro.build.version.sdk 2>/dev/null || echo unknown)"
  echo "oneui_version=$(getprop ro.build.version.oneui 2>/dev/null || echo unknown)"

  echo "=== DISPLAY ==="
  wm size 2>/dev/null || true
  wm density 2>/dev/null || true

  echo "=== SPOTIFY PACKAGE ==="
  dumpsys package "$PKG" 2>/dev/null | grep -E 'versionName=|versionCode=|minSdk=|targetSdk=|splits=' | head -n 10 || echo "spotify_not_accessible"

  echo "=== MODULE PACKAGE ==="
  dumpsys package "$MOD_PKG" 2>/dev/null | grep -E 'versionName=|versionCode=' | head -n 4 || echo "module_not_installed"

  echo "=== GFXINFO FRAMESTATS (REDACTED) ==="
  dumpsys gfxinfo "$PKG" 2>/dev/null | grep -E 'Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Missed Vsync|Number High input latency|Number Slow UI thread|Number Slow bitmap uploads|Number Slow issue draw commands' || echo "gfxinfo_unavailable"
} > "$OUT"

echo "Diagnóstico read-only salvo em: $OUT"
