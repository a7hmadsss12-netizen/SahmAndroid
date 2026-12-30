#!/usr/bin/env bash
set -euo pipefail
: "${VERSION:?VERSION missing}"
tools="$(find -L "${ANDROID_HOME:?}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
"$tools/apksigner" verify --print-certs --verbose Sahm.apk | tee verified.txt
grep -Exq '(Signer #1|V3[.]0 Signer:) certificate SHA-256 digest: c8d35887bf44073c4e046eb38b22d5d5df3207ce033f2d4c1455ff938e7aaf04' verified.txt
grep -Fxq 'Number of signers: 1' verified.txt
"$tools/zipalign" -c -P 16 4 Sahm.apk
"$tools/aapt" dump badging Sahm.apk > package.txt
grep -F "package: name='com.sahm.download.v8'" package.txt | grep -F "versionName='$VERSION'"
grep -F "native-code: 'arm64-v8a'" package.txt
if grep -q 'application-debuggable' package.txt; then exit 1; fi
sha256sum Sahm.apk > Sahm.apk.sha256
