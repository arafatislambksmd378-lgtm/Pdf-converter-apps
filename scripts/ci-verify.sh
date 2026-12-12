#!/usr/bin/env bash
set -euo pipefail
if [[ $DISTRIBUTE == true ]]; then
  [[ $GITHUB_REF == refs/heads/main && $GITHUB_EVENT_NAME != pull_request ]]
  pin=${ANDROID_CERT_SHA256//:/}
  if [[ -n $pin && ${pin,,} != "$SIGNER_SHA256" ]]; then
    echo '::error::Key does not match ANDROID_CERT_SHA256'; exit 1
  fi
  options=()
else
  options=(--emulator-only)
fi
options+=(--cert-sha256 "$SIGNER_SHA256")
# No re-signing of previous releases. This detects a replacement key even
# if a maintainer changes the signing secrets and the optional pin together.
python3 scripts/verify-apk.py previous.apk "${options[@]}" --version-code "$PREVIOUS_CODE"
sha256sum app.apk > app.apk.sha256
sha=$(cut -d' ' -f1 app.apk.sha256)
python3 scripts/verify-apk.py app.apk "${options[@]}" --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" --sha256 "$sha" --report verified.md
# Negative controls: neither changing a filename nor presenting a different
# certificate can satisfy the gate. Only exercise these on throwaway copies.
cp app-unsigned.apk renamed.apk
if python3 scripts/verify-apk.py renamed.apk "${options[@]}" > /dev/null 2>&1; then
  echo '::error::Verifier accepted an unsigned APK'; exit 1
fi
if python3 scripts/verify-apk.py app.apk "${options[@]}" --cert-sha256 "$(printf '%064d' 0)" > /dev/null 2>&1; then
  echo '::error::Verifier accepted a wrong certificate'; exit 1
fi
cat verified.md >> "$GITHUB_STEP_SUMMARY"
{
  echo "sha=$sha"
  echo "code=$VERSION_CODE"
  echo "version=$VERSION_NAME"
} >> "$GITHUB_OUTPUT"
