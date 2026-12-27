#!/usr/bin/env bash
# One-time OmniRead release keystore setup (deterministic signing for in-app auto-update).
# Generates omniread-release.jks (RSA 4096, 10000 days), uploads 4 GitHub Secrets via `gh`,
# writes the public certificate SHA-256 fingerprint to app/signing-fingerprint.txt.
# The keystore itself is NEVER committed (.gitignore: *.jks, .signing/).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
ALIAS="${OMNIREAD_KEY_ALIAS:-omniread}"
STORE="${OMNIREAD_KEYSTORE_FILE:-.signing/omniread-release.jks}"
REPO="${GH_REPO:-thodstein/OmniRead}"
DAYS=10000
BASE="$(printf '%s' "$ROOT" | sha256sum | cut -c1-16)"
STORE_PASS="${OMNIREAD_KEYSTORE_PASSWORD:-OmniRead-$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)!7}"
KEY_PASS="${OMNIREAD_KEY_PASSWORD:-$STORE_PASS}"

command -v keytool >/dev/null || { echo "keytool not found (install JDK 17+)"; exit 1; }
mkdir -p "$(dirname "$STORE")"

if [ -f "$STORE" ] && [ "${OMNIREAD_FORCE:-0}" != "1" ]; then
  echo "Keystore already exists: $STORE (set OMNIREAD_FORCE=1 to regenerate — breaks updates for installed users!)"
else
  keytool -genkeypair -v -keystore "$STORE" -alias "$ALIAS" -keyalg RSA -keysize 4096 -validity "$DAYS" \
    -storepass "$STORE_PASS" -keypass "$KEY_PASS" -dname "CN=OmniRead, OU=OmniRead, O=OmniRead, L=Local, ST=Local, C=RU" 2>/dev/null
  echo "Generated keystore: $STORE (alias $ALIAS, RSA 4096, $DAYS days)"
fi

FPR="$(keytool -list -v -keystore "$STORE" -alias "$ALIAS" -storepass "$STORE_PASS" 2>/dev/null | grep -i 'SHA256:' | head -n1 | sed 's/.*SHA256: //' | tr -d ':\r ' | tr 'A-Z' 'a-z')"
[ -n "$FPR" ] || { echo "Could not read certificate fingerprint"; exit 1; }
mkdir -p app
printf '%s\n' "$FPR" > app/signing-fingerprint.txt
echo "Certificate SHA-256 fingerprint: $FPR"

if [ "${OMNIREAD_NO_UPLOAD:-0}" = "1" ]; then
  echo "OMNIREAD_NO_UPLOAD=1: skipping GitHub secrets upload"
  exit 0
fi
if ! command -v gh >/dev/null || ! gh auth status >/dev/null 2>&1; then
  echo "gh is not authenticated; saving keystore only. Upload manually:"
  echo "  base64 -w0 '$STORE' | gh secret set KEYSTORE_BASE64 --repo $REPO"
  exit 0
fi
B64="$(base64 -w0 "$STORE" 2>/dev/null || base64 "$STORE" | tr -d '\n')"
printf '%s' "$B64" | gh secret set KEYSTORE_BASE64 --repo "$REPO"
printf '%s' "$STORE_PASS" | gh secret set KEYSTORE_PASSWORD --repo "$REPO"
printf '%s' "$ALIAS" | gh secret set KEY_ALIAS --repo "$REPO"
printf '%s' "$KEY_PASS" | gh secret set KEY_PASSWORD --repo "$REPO"
echo "Uploaded secrets KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD to $REPO"
echo "Keystore saved locally at $STORE (gitignored). Back it up securely."
