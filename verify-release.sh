#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
for module in core connect; do
  id=kr.chae.korean.lab
  if [[ "$module" == connect ]]; then id=kr.chae.connect.lab; fi
  file="CHAE-$module-$1.apk"
  fingerprint=$(apksigner verify --print-certs "$file" | awk '/Signer #1 certificate SHA-256 digest:/ {print $NF}')
  test -n "$fingerprint" && test "$fingerprint" = "$(cat signing.sha256)" || exit 1
  manifest=$(aapt dump badging "$file")
  grep -Fq "package: name='$id' " <<< "$manifest"
  version=$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<< "$manifest" | head -1)
  test "$version" -gt "$2"
  echo "$id signature verified, version $version"
done
