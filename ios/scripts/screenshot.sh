#!/bin/zsh
# Takes a screenshot of a booted iPhone 18 Pro simulator and puts the Simulator's own device frame
# around it, for the README: ios/scripts/screenshot.sh <simulator udid> <name>
# writes docs/screenshots/<name>.png at half size (681 x 1362).
# Before shooting: xcrun simctl status_bar <udid> override --time 9:41 --batteryState charged \
#   --batteryLevel 100 --cellularBars 4 --wifiBars 3 --dataNetwork wifi --operatorName ""
set -euo pipefail
here=${0:A:h}
out=$here/../../docs/screenshots
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$out"
xcrun simctl io "$1" screenshot "$tmp/raw.png" >/dev/null 2>&1
swift "$here/frame-screenshot.swift" "$tmp/raw.png" "$tmp/framed.png"
sips -Z 1362 "$tmp/framed.png" --out "$out/$2.png" >/dev/null
echo "docs/screenshots/$2.png"
