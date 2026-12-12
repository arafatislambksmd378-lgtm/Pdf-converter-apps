#!/usr/bin/env bash
# Run *after* Gradle. No signing secrets in Gradle, its caches or command-line arguments.
# Usage: scripts/sign-apk.sh unsigned.apk app.apk [unsigned-baseline.apk previous.apk]
# stdout is the SHA-256 fingerprint of the keystore's public signing certificate.
set -euo pipefail
umask 077
if [[ $# != 2 && $# != 4 ]]; then
  echo 'Expected one or two input/output APK pairs' >&2
  exit 2
fi
if [[ -z ${ANDROID_KEYSTORE_BASE64:-} || -z ${ANDROID_KEYSTORE_PASSWORD:-} ]]; then
  echo '::error title=Signing blocked::Owner: set ANDROID_KEYSTORE_BASE64 and ANDROID_KEYSTORE_PASSWORD in Settings → Secrets and variables → Actions. See README for alias/password overrides. Never send the key in chat.' >&2
  exit 1
fi
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
printf '%s' "$ANDROID_KEYSTORE_BASE64" | tr -d '[:space:]' | base64 --decode > "$work/store"
unset ANDROID_KEYSTORE_BASE64
alias=${ANDROID_KEY_ALIAS:-pdfcreator}
export ANDROID_KEY_PASSWORD=${ANDROID_KEY_PASSWORD:-$ANDROID_KEYSTORE_PASSWORD}
keytool -exportcert -keystore "$work/store" -alias "$alias" -storepass:env ANDROID_KEYSTORE_PASSWORD > "$work/cert.der"
while (( $# )); do
  zipalign -f -P 16 4 "$1" "$work/aligned.apk"
  apksigner sign --ks "$work/store" --ks-key-alias "$alias" \
    --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEY_PASSWORD \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --v4-signing-enabled false --out "$2" "$work/aligned.apk"
  shift 2
done
sha256sum "$work/cert.der" | cut -d' ' -f1
