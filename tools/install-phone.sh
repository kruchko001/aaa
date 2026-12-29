#!/bin/bash
# Puts the app and its OBB file on the phone that is connected by USB: tools/install-phone.sh [folder, client/Builds/Android if you name none]
# Needs adb (Android's platform tools) and USB debugging on the phone. Without the OBB file the game has no pictures and no sounds and only says so.
set -euo pipefail
folder=${1:-$(dirname "$0")/../client/Builds/Android}
adb=${ADB:-adb}
shopt -s nullglob
obbs=("$folder"/main.*.obb)
[ -f "$folder/Astra.apk" ] && [ ${#obbs[@]} = 1 ] || { echo "there must be one Astra.apk and one main.*.obb in $folder" >&2; exit 1; }
name=$(basename "${obbs[0]}")
id=${name#main.*.}; id=${id%.obb}
$adb install -r "$folder/Astra.apk"
to=/sdcard/Android/obb/$id
$adb shell mkdir -p "$to"
for old in $($adb shell ls "$to" | tr -d '\r'); do # those of older versions would only take room
  case $old in "$name") ;; main.*."$id".obb) $adb shell rm "$to/$old" ;; esac
done
$adb push "${obbs[0]}" "$to/$name"
echo "installed: $id with $name"
