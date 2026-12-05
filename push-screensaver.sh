#!/usr/bin/env bash
# Copy the prepared screensaver pictures (1920x1080 JPEGs) into Den's own folder on the TV, replacing what's there.
#
#   ./push-screensaver.sh [folder] [tv-ip]     defaults: ~/tv-debloat/wallpapers-tv, 10.160.27.206
#
# Den reads /sdcard/Android/data/com.abisheik.den/files/screensaver/ (its own app folder: no storage permission).
# Make the pictures with: python3 -I ~/tv-debloat/scripts/prep_screensaver.py ~/Downloads/Wallpapers ~/tv-debloat/wallpapers-tv
set -euo pipefail
SRC="${1:-$HOME/tv-debloat/wallpapers-tv}"
DEV="${2:-10.160.27.206}:5555"
DST=/sdcard/Android/data/com.abisheik.den/files/screensaver
[ -d "$SRC" ] || { echo "No folder $SRC" >&2; exit 1; }
adb connect "$DEV" >/dev/null
adb -s "$DEV" shell "rm -rf $DST && mkdir -p $DST"
adb -s "$DEV" push "$SRC/." "$DST/" | tail -1
echo "$(adb -s "$DEV" shell "ls $DST | wc -l" | tr -d '\r') pictures on the TV."
