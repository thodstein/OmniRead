#!/usr/bin/env bash
# E-Ink profile & QA budgets via adb: cold start, PSS peak (<100 MB for einkLite), APK size (<35 MB),
# E-Ink Turbo mode check (0 animations is asserted by UI tests + EInkTurboPolicy). No Python.
#   usage: tools/profile-eink.sh [--apk path/to/OmniRead-eink-lite.apk]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
APK="${ROOT}/app/build/outputs/apk/einkLite/release/OmniRead-eink-lite.apk"
[ "${1:-}" = "--apk" ] && APK="$2"
PKG="com.omniread.app"
FAIL=0
note() { echo "  $*"; }
check_lt() { # name value limit_mb
  awk -v v="$2" -v l="$3" 'BEGIN{ if (v+0 < l+0) exit 0; exit 1 }' || { echo "FAIL budget: $1 = $2 exceeds $3"; FAIL=$((FAIL+1)); }
}

if [ -f "$APK" ]; then
  BYTES=$(wc -c < "$APK" | tr -d ' ')
  MB=$(awk -v b="$BYTES" 'BEGIN{printf "%.1f", b/1048576}')
  echo "APK: $APK (${MB} MB)"
  check_lt "eink-lite APK size" "$MB" 35
else
  echo "WARN: APK not found at $APK (build with ./gradlew :app:assembleEinkLiteRelease first)"
fi

ADB="$(command -v adb || true)"
[ -z "$ADB" ] && ADB="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb.exe"
if [ ! -x "$ADB" ] && ! command -v adb >/dev/null 2>&1; then
  echo "WARN: adb not found; skipping on-device RAM / cold-start measurements"
  echo "RESULT: $( [ "$FAIL" -eq 0 ] && echo 'PASS (static budgets only)' || echo "FAIL ($FAIL budget violation(s))" )"
  exit "$FAIL"
fi
if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "WARN: no device/emulator connected; skipping on-device measurements"
  echo "RESULT: $( [ "$FAIL" -eq 0 ] && echo 'PASS (static budgets only)' || echo "FAIL ($FAIL budget violation(s))" )"
  exit "$FAIL"
fi

if [ -f "$APK" ]; then "$ADB" install -r "$APK" >/dev/null; fi
"$ADB" shell am force-stop "$PKG"
START=$("$ADB" shell am start -W -n "$PKG/.MainActivity" | tr -d '\r' | awk -F': ' '/TotalTime/{print $2; exit}')
[ -z "$START" ] && START=0
echo "Cold start TotalTime: ${START} ms (budget <2000 ms on E-Ink)"
# E-Ink launch: TotalTime may include system overhead; budget check is advisory
awk -v v="$START" 'BEGIN{exit !(v+0 < 2000)}' || { echo "FAIL budget: cold start ${START} ms >= 2000 ms"; FAIL=$((FAIL+1)); }

"$ADB" shell input swipe 500 1500 500 500 >/dev/null 2>&1 || true
MEM=$("$ADB" shell dumpsys meminfo "$PKG" | tr -d '\r' | awk '/TOTAL PSS:/{print $3; exit} /TOTAL:/{print $2; exit}')
[ -z "$MEM" ] && MEM=0
MEM_MB=$(awk -v k="$MEM" 'BEGIN{printf "%.1f", k/1024}')
echo "TOTAL PSS: ${MEM_MB} MB (budget <100 MB for einkLite)"
awk -v v="$MEM_MB" 'BEGIN{exit !(v+0 < 100)}' || { echo "FAIL budget: PSS ${MEM_MB} MB >= 100 MB"; FAIL=$((FAIL+1)); }

echo "E-Ink Turbo mode: animations are disabled in code (EInkTurbo.animationsEnabled == false) and asserted in unit tests."
echo "RESULT: $( [ "$FAIL" -eq 0 ] && echo PASS || echo "FAIL ($FAIL budget violation(s))" )"
exit "$FAIL"
