#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
expected=$(cat signing.sha256)
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
verify(){
  local apk=$1 id=$2 floor=$3 report manifest version
  report=$(apksigner verify --print-certs "$apk")
  [[ $(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}' <<<"$report") == "$expected" ]] || { echo "BLOCK: incompatible signer ($apk)" >&2; exit 10; }
  manifest=$(aapt dump badging "$apk")
  grep -Fq "package: name='$id' " <<<"$manifest" || exit 11
  version=$(sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p" <<<"$manifest")
  [[ "$floor" =~ ^[0-9]+$ && "$version" =~ ^[0-9]+$ ]] && ((version>floor)) || { echo 'BLOCK: version must increase' >&2; exit 12; }
  if [[ $id == kr.chae.korean.lab ]]; then
    if grep -Fq android.permission.INTERNET <<<"$manifest";then exit 13;fi
  fi
  echo "$id $version verified"
}
verify "$1" kr.chae.korean.lab "$3"
verify "$2" kr.chae.connect.lab "$3"
