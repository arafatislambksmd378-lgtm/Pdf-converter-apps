#!/usr/bin/env bash
# Called on the trusted main ref with owner secrets, or in an isolated
# rehearsal with the SDK's test signer. There is NO fallback on main.
set -euo pipefail
inputs=(app-unsigned.apk app.apk)
if [[ -f previous-unsigned.apk ]]; then inputs+=(previous-unsigned.apk previous.apk); fi
cert=$(scripts/sign-apk.sh "${inputs[@]}")
[[ $cert =~ ^[0-9a-f]{64}$ ]] || { echo '::error::No signing certificate'; exit 1; }
echo "SIGNER_SHA256=$cert" >> "$GITHUB_ENV"
