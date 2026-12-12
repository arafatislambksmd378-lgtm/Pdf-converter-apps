#!/usr/bin/env bash
set -euo pipefail
if [[ $DISTRIBUTE == true ]]; then
  [[ $GITHUB_REF == refs/heads/main && $GITHUB_EVENT_NAME != pull_request ]]
  pin=${ANDROID_CERT_SHA256:-}
  pin=${pin//:/}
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
python3 scripts/verify-apk.py previous.apk "${options[@]}" --version-code "$PREVIOUS_CODE" > /dev/null
echo "::notice::Previous versionCode $PREVIOUS_CODE verified with the same signing certificate."
sha256sum app.apk > app.apk.sha256
sha=$(cut -d' ' -f1 app.apk.sha256)
python3 scripts/verify-apk.py app.apk "${options[@]}" --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" --sha256 "$sha" --report verified.md
# Exercise the real SDK tools on negative controls as well. A renamed
# intermediate and an APK modified after signing must never verify.
reject() {
  if python3 scripts/verify-apk.py "$@" >/dev/null 2>&1; then
    echo "::error::Verifier accepted a negative control: $*"; exit 1
  fi
}
cp app-unsigned.apk renamed.apk
reject renamed.apk "${options[@]}"
cp app.apk modified.apk
python3 -c 'import zipfile; zipfile.ZipFile("modified.apk", "a").write("app.apk.sha256")'
reject modified.apk "${options[@]}"
reject app.apk "${options[@]}" --version-code "$PREVIOUS_CODE"
reject app.apk "${options[@]}" --sha256 "$(printf '%064d' 0)"
reject app.apk "${options[@]}" --cert-sha256 "$(printf '%064d' 0)"
if [[ $DISTRIBUTE != true ]]; then reject app.apk; fi
echo '::notice::Verifier rejected unsigned, modified, wrong version, wrong checksum and wrong signer APKs.'
cat verified.md >> "$GITHUB_STEP_SUMMARY"
{
  echo "sha=$sha"
  echo "code=$VERSION_CODE"
  echo "version=$VERSION_NAME"
} >> "$GITHUB_OUTPUT"
