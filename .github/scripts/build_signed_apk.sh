#!/usr/bin/env bash
# Only trusted builds call this script. Never upload an APK with an ephemeral debug certificate.
set -euo pipefail
: "${SIGNING_KEYSTORE_BASE64:?Missing signing keystore}"
: "${SIGNING_STORE_PASSWORD:?Missing keystore password}"
: "${SIGNING_KEY_ALIAS:?Missing key alias}"
: "${SIGNING_KEY_PASSWORD:?Missing key password}"
: "${ANDROID_HOME:?Missing Android SDK}"
umask 077
signing_dir="$(mktemp -d "${RUNNER_TEMP:?}/hti-sign.XXXXXXXX")"
trap 'rm -f -- "$signing_dir/release.p12"; rmdir -- "$signing_dir"' EXIT
export SIGNING_STORE_FILE="$signing_dir/release.p12"
printf '%s' "$SIGNING_KEYSTORE_BASE64" | base64 --decode > "$SIGNING_STORE_FILE"
unset SIGNING_KEYSTORE_BASE64
expected="4c54ee7af2eef52f7acfa869cbfe91706f35b26218222f81460d6aa269d59c48"
actual="$(keytool -exportcert -keystore "$SIGNING_STORE_FILE" -storepass:env SIGNING_STORE_PASSWORD -alias "$SIGNING_KEY_ALIAS" | sha256sum | cut -d' ' -f1)"
if [[ "$actual" != "$expected" ]]; then
  echo "::error::The configured signing certificate does not match this fork."
  exit 1
fi
./gradlew assembleRelease --no-daemon
unset SIGNING_STORE_PASSWORD SIGNING_KEY_PASSWORD
apk=app/build/outputs/apk/release/app-release.apk
apksigner="$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -n 1)"
signers="$("$apksigner" verify --print-certs "$apk" | awk '/^Signer #[0-9]+ certificate SHA-256 digest: / {print tolower($NF)}')"
if [[ "$signers" != "$expected" ]]; then
  echo "::error::APK certificate mismatch. Refusing to upload."
  exit 1
fi
echo 'Verified the pinned HyperTransitIsland signing certificate.'
