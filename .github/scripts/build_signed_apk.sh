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
trap 'rm -f -- "$signing_dir/release.p12" "$signing_dir/certs.pem"; rmdir -- "$signing_dir"' EXIT
export SIGNING_STORE_FILE="$signing_dir/release.p12"
printf '%s' "$SIGNING_KEYSTORE_BASE64" | base64 --decode > "$SIGNING_STORE_FILE"
unset SIGNING_KEYSTORE_BASE64
expected="4c54ee7af2eef52f7acfa869cbfe91706f35b26218222f81460d6aa269d59c48"
actual="$(keytool -exportcert -keystore "$SIGNING_STORE_FILE" -storepass:env SIGNING_STORE_PASSWORD -alias "$SIGNING_KEY_ALIAS" | sha256sum | cut -d' ' -f1)"
if [[ "$actual" != "$expected" ]]; then
  echo "::error::The configured signing certificate does not match this fork."
  exit 1
fi
out=app/build/outputs/apk/release
unsigned="$out/app-release-unsigned.apk"
apk="$out/app-release.apk"
apksigner="$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -n 1)"
"$apksigner" sign --ks "$SIGNING_STORE_FILE" --ks-type PKCS12 \
  --ks-pass env:SIGNING_STORE_PASSWORD --ks-key-alias "$SIGNING_KEY_ALIAS" \
  --key-pass env:SIGNING_KEY_PASSWORD --v4-signing-enabled false \
  --out "$apk" "$unsigned"
unset SIGNING_STORE_PASSWORD SIGNING_KEY_PASSWORD
"$apksigner" verify --print-certs-pem "$apk" > "$signing_dir/certs.pem"
python3 - "$signing_dir/certs.pem" "$expected" <<'PY'
from hashlib import sha256
from pathlib import Path
import re, ssl, sys

pem = Path(sys.argv[1]).read_text()
certs = re.findall(r"-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", pem, re.S)
digests = {sha256(ssl.PEM_cert_to_DER_cert(cert)).hexdigest() for cert in certs}
if digests != {sys.argv[2]}:
    sys.exit("APK signing certificate mismatch. Refusing to upload.")
PY
rm -f -- "$unsigned"
echo 'Verified the pinned HyperTransitIsland signing certificate.'
