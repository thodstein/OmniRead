#!/usr/bin/env bash
# OmniRead environment doctor (bash; works in Git Bash on Windows and Linux CI). No Python.
set -u
FAIL=0
ok()   { printf '  [OK]   %-18s %s\n' "$1" "$2"; }
warn() { printf '  [WARN] %-18s %s\n' "$1" "$2"; }
fail() { printf '  [FAIL] %-18s %s\n' "$1" "$2"; FAIL=$((FAIL+1)); }

check() { # name cmd required args...
  local name="$1" cmd="$2" level="$3"; shift 3
  if command -v "$cmd" >/dev/null 2>&1; then
    local ver
    ver="$("$cmd" "$@" 2>&1 | head -n 1 | tr -d '\r')"
    ok "$name" "$ver"
  elif [ "$level" = "required" ]; then
    fail "$name" "not found ($cmd)"
  else
    warn "$name" "not found ($cmd)"
  fi
}

echo "== OmniRead env-doctor =="
check git git required --version
check gh gh required --version
check java java required -version
check keytool keytool optional -help
check cargo cargo required --version
check rustc rustc required --version
check cargo-ndk cargo required ndk --version
check node node optional --version

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -d "$LOCALAPPDATA/Android/Sdk" ]; then SDK="$LOCALAPPDATA/Android/Sdk"; fi
if [ -z "$SDK" ] && [ -d "$HOME/Android/Sdk" ]; then SDK="$HOME/Android/Sdk"; fi
if [ -n "$SDK" ] && [ -d "$SDK" ]; then
  ok "android-sdk" "$SDK"
  for part in platforms build-tools platform-tools ndk cmake; do
    if [ -d "$SDK/$part" ] && [ -n "$(ls -A "$SDK/$part" 2>/dev/null)" ]; then
      ok "sdk/$part" "$(ls "$SDK/$part" | tr '\n' ' ')"
    else
      warn "sdk/$part" "missing"
    fi
  done
else
  fail "android-sdk" "ANDROID_HOME / ANDROID_SDK_ROOT not set"
fi

if command -v gh >/dev/null 2>&1; then
  if gh auth status >/dev/null 2>&1; then ok "gh-auth" "$(gh auth status 2>&1 | grep -m1 'account' | sed 's/^[[:space:]]*//')"; else warn "gh-auth" "not logged in (gh auth login)"; fi
fi

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [ -f "$ROOT/gradle/wrapper/gradle-wrapper.properties" ]; then
  ok "gradle-wrapper" "$(grep distributionUrl "$ROOT/gradle/wrapper/gradle-wrapper.properties" | cut -d= -f2 | tr -d '\r')"
else
  fail "gradle-wrapper" "gradle/wrapper/gradle-wrapper.properties missing"
fi

if [ "$FAIL" -eq 0 ]; then echo "RESULT: PASS"; exit 0; else echo "RESULT: FAIL ($FAIL required check(s))"; exit 1; fi
