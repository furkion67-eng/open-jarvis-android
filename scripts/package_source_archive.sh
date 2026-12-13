#!/usr/bin/env bash
# Rebuild the distributable source ZIP from the committed source tree.
#
# The CI build compiles open-jarvis-main/ directly and verifies that this ZIP
# extracts to exactly the same files. Run this script after changing source so
# the distributed archive never drifts from the code that CI validated.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

ZIP="open-jarvis-apk-build-ready(2).zip"
SOURCE="open-jarvis-main"

test -f "$SOURCE/settings.gradle"
test -d "$SOURCE/app"

rm -f "$ZIP"
zip -qr "$ZIP" "$SOURCE" \
  -x "$SOURCE/build/*" \
     "$SOURCE/app/build/*" \
     "$SOURCE/.gradle/*" \
     "$SOURCE/app/.gradle/*" \
     "$SOURCE/local.properties" \
     '*/build/*' \
     '*/.gradle/*'

CHECK_DIR="$(mktemp -d)"
trap 'rm -rf "$CHECK_DIR"' EXIT
unzip -q "$ZIP" -d "$CHECK_DIR"
diff -r \
  --exclude=build \
  --exclude=.gradle \
  --exclude=local.properties \
  "$SOURCE" "$CHECK_DIR/$SOURCE"

echo "Packaged $ZIP and verified it matches $SOURCE"
