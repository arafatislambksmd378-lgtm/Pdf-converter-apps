#!/usr/bin/env bash
# Prepare one release intermediate. For the first update test ONLY, also build
# a genuine lower-version package. Thereafter use the last shipped APK, as-is.
set -euo pipefail
previous=1
if [[ $DISTRIBUTE == true ]]; then
  published=$(gh api --paginate "repos/$GITHUB_REPOSITORY/releases?per_page=100" \
    --jq '.[] | select(.draft == false and .prerelease == false) | .tag_name' \
    | sed -n 's/^android-\([1-9][0-9]*\)$/\1/p' | sort -n | tail -1)
  if [[ -n $published ]]; then
    previous=$published
    gh release download "android-$previous" --pattern app.apk --output previous.apk
    expected=$(gh api "repos/$GITHUB_REPOSITORY/releases/tags/android-$previous" \
      --jq '.assets[] | select(.name == "app.apk") | .digest')
    [[ "sha256:$(sha256sum previous.apk | cut -d' ' -f1)" == "$expected" ]] || {
      echo '::error::Published APK digest mismatch'; exit 1;
    }
  fi
fi
unset GH_TOKEN
code=$((previous + 1))
name=$(sed -n 's/^apkVersionName=//p' gradle.properties)
[[ $name =~ ^[0-9]+(\.[0-9]+)+$ ]]
{
  echo "PREVIOUS_CODE=$previous"
  echo "VERSION_CODE=$code"
  echo "VERSION_NAME=$name"
} >> "$GITHUB_ENV"

assemble() {
  local status=0
  ./gradlew --console=plain --stacktrace -PapkVersionCode="$1" :app:assembleRelease > "$2.log" 2>&1 || status=$?
  python3 scripts/ci-report.py "$2.log" "$status" "release compile (code $1)"
  if (( status )); then exit "$status"; fi
  cp app/build/outputs/apk/release/app-release-unsigned.apk "$2-unsigned.apk"
}
if [[ ! -f previous.apk ]]; then
  echo "::notice::No prior distribution for this test. Building a versionCode $previous update fixture; it will not be published."
  assemble "$previous" previous
fi
assemble "$code" app
