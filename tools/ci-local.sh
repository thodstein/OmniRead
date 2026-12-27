#!/usr/bin/env bash
# Local mirror of .github/workflows/ci.yml: policy guard -> JVM tests -> catalog/asset checks -> optional Android build.
#   usage: tools/ci-local.sh [--android]
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT" || exit 1
FAIL=0
step() { echo; echo "=== $* ==="; }

step "policy-guard"; bash tools/policy-guard.sh || FAIL=$((FAIL+1))
step "verify-assets"; bash tools/verify-assets.sh || FAIL=$((FAIL+1))
step "JVM tests (all core modules + server)"
if [ -x ./gradlew ]; then ./gradlew test --console=plain -q; else cmd //c "gradlew.bat test --console=plain -q"; fi || FAIL=$((FAIL+1))
step "test-apis gate"; bash tools/test-apis.sh || FAIL=$((FAIL+1))
if [ "${1:-}" = "--android" ]; then
  step "Android debug + release assemblies"
  if [ -x ./gradlew ]; then ./gradlew :app:assembleFullDebug :app:assembleFullRelease :app:assembleEinkLiteRelease --console=plain; else cmd //c "gradlew.bat :app:assembleFullDebug :app:assembleFullRelease :app:assembleEinkLiteRelease --console=plain"; fi || FAIL=$((FAIL+1))
fi
echo; if [ "$FAIL" -eq 0 ]; then echo "ci-local: PASS"; exit 0; else echo "ci-local: FAIL ($FAIL step(s))"; exit 1; fi
