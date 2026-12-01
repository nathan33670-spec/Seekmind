#!/usr/bin/env bash
# Signs Android App Bundles with the upload key, then checks each signature (ticket M11-05, docs/04-prerequis.md
# §3). The key comes from the environment only: UPLOAD_KEYSTORE_B64 (PKCS12, base64), UPLOAD_KEYSTORE_PASSWORD,
# UPLOAD_KEY_ALIAS, UPLOAD_KEY_PASSWORD. No secret is printed; the keystore lives in a temporary file deleted
# on exit, outside the repository and outside any artifact.
#   scripts/sign-bundle.sh <aab> [<aab>…]
set -euo pipefail

[ "$#" -gt 0 ] || { echo "usage: sign-bundle.sh <aab> [<aab>…]" >&2; exit 2; }
for name in UPLOAD_KEYSTORE_B64 UPLOAD_KEYSTORE_PASSWORD UPLOAD_KEY_ALIAS UPLOAD_KEY_PASSWORD; do
  [ -n "${!name:-}" ] || { echo "sign-bundle: $name is not set" >&2; exit 2; }
done

keystore="$(mktemp "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/upload.XXXXXX.p12")"
report="$(mktemp)"
trap 'rm -f "$keystore" "$report"' EXIT
printf '%s' "$UPLOAD_KEYSTORE_B64" | base64 -d > "$keystore"

for aab in "$@"; do
  [ -f "$aab" ] || { echo "sign-bundle: $aab is missing" >&2; exit 2; }
  jarsigner -keystore "$keystore" -storetype PKCS12 \
    -storepass:env UPLOAD_KEYSTORE_PASSWORD -keypass:env UPLOAD_KEY_PASSWORD \
    -sigalg SHA256withRSA -digestalg SHA-256 "$aab" "$UPLOAD_KEY_ALIAS" > /dev/null
  # -strict: an unsigned or partly signed bundle fails. The keystore makes the upload certificate the trusted
  # one: a bundle signed by any other key fails too.
  if ! jarsigner -verify -strict -keystore "$keystore" -storetype PKCS12 -storepass:env UPLOAD_KEYSTORE_PASSWORD \
    "$aab" > "$report" || ! grep -q "jar verified" "$report"; then
    echo "sign-bundle: $(basename "$aab") is not signed by the upload key" >&2
    exit 1
  fi
  echo "sign-bundle: $(basename "$aab") signed by the upload key."
done
