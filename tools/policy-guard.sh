#!/usr/bin/env bash
# OmniRead policy guard: no Python, no GMS/Firebase/ads, no androidx.car.app,
# single libonnxruntime.so, AGPLv3 + notices, release workflow markers, asset manifest.
# Canonical implementation: Rust CLI tools/omni-guard (built on demand). Pure-bash fallback below.
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT" || exit 1

if command -v cargo >/dev/null 2>&1 && [ -f tools/omni-guard/Cargo.toml ]; then
  BIN="tools/omni-guard/target/release/omni-guard.exe"
  [ -x "$BIN" ] || BIN="tools/omni-guard/target/release/omni-guard"
  if [ ! -x "$BIN" ] || [ tools/omni-guard/src/main.rs -nt "$BIN" ] || [ tools/omni-guard/Cargo.toml -nt "$BIN" ]; then
    echo "policy-guard: building tools/omni-guard (cargo)..."
    cargo build --release --quiet --manifest-path tools/omni-guard/Cargo.toml || { echo "FAIL [guard-build] cargo build failed"; exit 1; }
  fi
  "$BIN" all "$ROOT"
  exit $?
fi

echo "policy-guard: cargo not found, using bash fallback"
FAIL=0
fail() { echo "FAIL [$1] $2"; FAIL=$((FAIL+1)); }
EXCLUDES=(--exclude-dir=.git --exclude-dir=.gradle --exclude-dir=build --exclude-dir=target --exclude-dir=node_modules --exclude-dir=.kotlin --exclude-dir=dist --exclude-dir=third_party)

PY_FILES="$(find . -type f \( -name '*.py' -o -name '*.pyc' -o -name '*.ipynb' \) -not -path './.git/*' -not -path '*/build/*' -not -path '*/target/*' 2>/dev/null)"
[ -n "$PY_FILES" ] && fail no-python "Python files present: $PY_FILES"
for m in requirements.txt pyproject.toml setup.py Pipfile; do
  [ -f "$m" ] && fail no-python "Python manifest present: $m"
done

GMS="$(grep -rnE --include='*.kts' --include='*.gradle' --include='*.toml' --include='*.xml' --include='*.kt' --include='*.java' "${EXCLUDES[@]}" 'com\.google\.android\.gms|com\.google\.firebase|com\.google\.android\.play|androidx\.car\.app' . 2>/dev/null | grep -v '^\./docs/' | grep -v 'tools/omni-guard/src/' || true)"
[ -n "$GMS" ] && fail no-gms "$GMS"

PYCMD="$(grep -rnE "${EXCLUDES[@]}" --include='*.sh' --include='*.ps1' --include='*.yml' --include='*.yaml' --include='*.kts' --include='Dockerfile' '(^|[^A-Za-z0-9_.-])(python3?|pip3?|pytest)([^A-Za-z0-9_-]|$)' tools .github 2>/dev/null | grep -v 'tools/policy-guard' | grep -v '^\./docs/' || true)"
[ -n "$PYCMD" ] && fail no-python "python/pip invocation: $PYCMD"

ONNX_COUNT="$(find . -name 'libonnxruntime.so' -not -path './.git/*' -not -path '*/build/*' -not -path '*/target/*' 2>/dev/null | wc -l | tr -d ' ')"
[ "$ONNX_COUNT" -gt 1 ] && fail single-onnxruntime "multiple libonnxruntime.so copies found ($ONNX_COUNT)"

grep -q 'GNU AFFERO GENERAL PUBLIC LICENSE' LICENSE 2>/dev/null || fail license "LICENSE with GNU AGPLv3 text is missing"
[ -f THIRD_PARTY_NOTICES.md ] || fail license "THIRD_PARTY_NOTICES.md is missing"
if [ -f .github/workflows/release.yml ]; then
  for marker in OmniRead-arm64-v8a.apk OmniRead-eink-lite.apk OmniRead-universal.apk SHA256SUMS.txt; do
    grep -q "$marker" .github/workflows/release.yml || fail release-workflow "release.yml does not produce $marker"
  done
else
  fail release-workflow ".github/workflows/release.yml is missing"
fi

if [ -f assets/ASSETS_MANIFEST.json ] && command -v sha256sum >/dev/null 2>&1 && command -v node >/dev/null 2>&1; then
  node -e '
    const fs=require("fs"),crypto=require("crypto");const m=JSON.parse(fs.readFileSync("assets/ASSETS_MANIFEST.json","utf8"));let bad=0;
    for(const e of m){ if(!fs.existsSync(e.path)){console.log("FAIL [assets] missing "+e.path);bad++;continue;}
      const h=crypto.createHash("sha256").update(fs.readFileSync(e.path)).digest("hex");
      if(h!==String(e.sha256).toLowerCase()){console.log("FAIL [assets] sha256 mismatch "+e.path);bad++;} }
    process.exit(bad?1:0);' || FAIL=$((FAIL+1))
fi

if [ "$FAIL" -eq 0 ]; then echo "policy-guard: PASS"; exit 0; else echo "policy-guard: $FAIL violation(s)"; exit 1; fi
