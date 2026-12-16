#!/usr/bin/env bash
# Downloads the official Orekit reference data (leap seconds, Earth orientation parameters)
# into ./orekit-data. Run it once, then again every few months: Earth orientation data ages.
set -euo pipefail

cd "$(dirname "$0")/.."
TARGET="orekit-data"
URL="https://gitlab.orekit.org/orekit/orekit-data/-/archive/main/orekit-data-main.zip"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

echo "Downloading $URL"
curl --fail --location --silent --show-error --output "$tmp/orekit-data.zip" "$URL"
unzip -q "$tmp/orekit-data.zip" -d "$tmp"

rm -rf "$TARGET"
mv "$tmp/orekit-data-main" "$TARGET"
echo "Orekit data ready in $(pwd)/$TARGET"
