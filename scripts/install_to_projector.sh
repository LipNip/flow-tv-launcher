#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <PROJECTOR_IP> [APK_PATH] [TestOnly|SoftOverride|FullReplace]"
  exit 1
fi

IP="$1"
APK="${2:-}"
MODE="${3:-TestOnly}"

if [[ -z "$APK" ]]; then
  for cand in \
    "$(dirname "$0")/../app/build/outputs/apk/release/app-release.apk" \
    "$(dirname "$0")/../app/build/outputs/apk/debug/app-debug.apk"; do
    if [[ -f "$cand" ]]; then APK="$cand"; break; fi
  done
fi

[[ -f "$APK" ]] || { echo "APK not found. Download from GitHub Releases or pass APK path as arg 2."; exit 1; }

TARGET=""
for PORT in 5555 3333; do
  OUT="$(adb connect "${IP}:${PORT}" 2>&1 || true)"
  echo "$OUT"
  if [[ "$OUT" == *"connected to"* || "$OUT" == *"already connected"* ]]; then
    TARGET="${IP}:${PORT}"
    break
  fi
done
[[ -n "$TARGET" ]] || { echo "Could not connect to ${IP} on ports 5555/3333."; exit 1; }

BACKUP="$(dirname "$0")/stock_launcher_backup.txt"
STOCK_PKGS="$(adb -s "$TARGET" shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME \
  | grep -oE '[a-zA-Z0-9._]+/' | tr -d '/' \
  | grep -vE '^(com\.flowtv\.launcher|com\.android\.tv\.settings|android)$' | sort -u || true)"

if [[ -n "$STOCK_PKGS" ]]; then
  echo "$STOCK_PKGS" > "$BACKUP"
  echo "Backed up stock HOME package(s): $STOCK_PKGS"
fi

adb -s "$TARGET" install -r -g "$APK"
adb -s "$TARGET" shell am start -n "com.flowtv.launcher/.ui.MainActivity" >/dev/null

if [[ "$MODE" == "SoftOverride" || "$MODE" == "FullReplace" ]]; then
  SVC="com.flowtv.launcher/com.flowtv.launcher.service.HomeInterceptService"
  adb -s "$TARGET" shell "settings put secure enabled_accessibility_services '$SVC'"
  adb -s "$TARGET" shell "settings put secure accessibility_enabled 1"
fi

if [[ "$MODE" == "FullReplace" && -n "$STOCK_PKGS" ]]; then
  adb -s "$TARGET" shell cmd package set-home-activity "com.flowtv.launcher/.ui.MainActivity"
  while IFS= read -r pkg; do
    [[ -n "$pkg" ]] && adb -s "$TARGET" shell pm disable-user --user 0 "$pkg"
  done <<< "$STOCK_PKGS"
fi

echo "Done! Mode=${MODE}."
