#!/usr/bin/env bash
# One-command OmniRead release: bump version, commit only version files, tag vX.Y.Z, push.
# GitHub Actions release.yml then builds signed APKs + omnisync-server + SHA256SUMS.txt and publishes the Release.
#   usage: tools/release.sh 0.2.0 [--notes "text"] [--no-push] [--dry-run]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
VERSION=""; NOTES=""; NOPUSH=0; DRY=0
while [ $# -gt 0 ]; do case "$1" in --notes) NOTES="$2"; shift 2;; --notes-file) NOTES="$(cat "$2" 2>/dev/null || true)"; shift 2;; --no-push) NOPUSH=1; shift;; --dry-run) DRY=1; shift;; *) VERSION="$1"; shift;; esac; done
[ -n "$VERSION" ] || { echo "usage: tools/release.sh X.Y.Z [--notes text] [--no-push] [--dry-run]"; exit 2; }
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[a-z0-9.]+)?$ ]] || { echo "bad version: $VERSION"; exit 2; }
TAG="v$VERSION"
CODE="$(bash tools/bump-version.sh "$VERSION" | sed -E 's/.*\(([0-9]+)\)$/\1/')"
echo "[release] version $VERSION (versionCode $CODE), tag $TAG"
if [ "$DRY" = "1" ]; then echo "[release] dry-run: nothing committed"; git status --short; exit 0; fi

# Seed changelog entry for release notes if not provided
if [ -z "$NOTES" ]; then NOTES="$( [ -f docs/ITERATION_LOG.md ] && grep -m1 -A6 "## $TAG" docs/ITERATION_LOG.md || true )"; fi
[ -n "$NOTES" ] || NOTES="OmniRead $TAG release."
printf '%s\n' "$NOTES" > "docs/releases/$TAG.md" 2>/dev/null || { mkdir -p docs/releases; printf '%s\n' "$NOTES" > "docs/releases/$TAG.md"; }

git add gradle.properties "docs/releases/$TAG.md"
[ -f app/signing-fingerprint.txt ] && git add app/signing-fingerprint.txt || true
git commit -m "release: $TAG" || echo "[release] nothing to commit"
git tag -a "$TAG" -m "OmniRead $TAG"
if [ "$NOPUSH" = "1" ]; then echo "[release] tag $TAG created locally (--no-push)"; exit 0; fi
git push origin HEAD
git push origin "$TAG"
echo "[release] pushed $TAG — release.yml is building; check: gh run watch  /  gh release view $TAG"
