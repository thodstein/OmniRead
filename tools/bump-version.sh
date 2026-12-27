#!/usr/bin/env bash
# Bump OmniRead version everywhere (gradle.properties, app/signing version metadata, package docs)
# and compute versionCode = major*1_000_000 + minor*1_000 + patch. No Python.
#   usage: tools/bump-version.sh 0.2.0          # set explicit version
#          tools/bump-version.sh --print        # print current version+code
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
PROPS="gradle.properties"
[ -f "$PROPS" ] || { echo "gradle.properties missing"; exit 1; }
CUR="$(grep -E '^omniread\.version=' "$PROPS" | cut -d= -f2 | tr -d '\r')"
code_of() { IFS=. read -r ma mi pa <<< "$1"; echo $(( 10#$ma * 1000000 + 10#$mi * 1000 + 10#$pa )); }
if [ "${1:-}" = "--print" ] || [ $# -eq 0 ]; then echo "version=$CUR versionCode=$(code_of "$CUR")"; exit 0; fi
NEW="$1"
[[ "$NEW" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "version must be x.y.z: $NEW"; exit 2; }
NEWCODE="$(code_of "$NEW")"
sed -i.bak -E "s/^omniread\.version=.*/omniread.version=$NEW/; s/^omniread\.versionCode=.*/omniread.versionCode=$NEWCODE/" "$PROPS" && rm -f "$PROPS.bak"
echo "bumped $CUR ($(code_of "$CUR")) -> $NEW ($NEWCODE)"
