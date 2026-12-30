#!/usr/bin/env bash
set -euo pipefail
: "${VERSION:?}" "${TARGET:?}" "${GH_REPO:?}"
notes="سهم $VERSION لأجهزة أندرويد 10 فأحدث بمعالج ARM64. افتح ملف Sahm.apk للتثبيت."
if [[ "$VERSION" == '8.0.0' ]]; then
  notes="$(cat release/8.0.0.md)"
fi
gh release create "v$VERSION" Sahm.apk Sahm.apk.sha256 \
  --target "$TARGET" --latest --title "سهم $VERSION • Android" --notes "$notes"

