#!/usr/bin/env bash
# Copy the prepared screensaver pictures (1920x1080 JPEGs) into Den's own folder on the TV, replacing what's there.
#
#   ./push-screensaver.sh [folder] [tv-ip]     folder default: ./wallpapers; TV: <tv-ip> or TV_HOST
#
# Den reads /sdcard/Android/data/com.abisheik.den/files/screensaver/ (its own app folder: no storage permission).
# Make the pictures with: python3 -I tools/prep_screensaver.py <your-pictures-folder> ./wallpapers   (needs Pillow)
set -euo pipefail
SRC="${1:-./wallpapers}"
IP="${2:-${TV_HOST:-}}"
[ -n "$IP" ] || { echo "Usage: ./push-screensaver.sh [folder] <tv-ip>   (or set TV_HOST)" >&2; exit 1; }
DEV="$IP:5555"
DST=/sdcard/Android/data/com.abisheik.den/files/screensaver
[ -d "$SRC" ] || { echo "No folder $SRC" >&2; exit 1; }
adb connect "$DEV" >/dev/null
adb -s "$DEV" shell "rm -rf $DST && mkdir -p $DST"
adb -s "$DEV" push "$SRC/." "$DST/" | tail -1
echo "$(adb -s "$DEV" shell "ls $DST | wc -l" | tr -d '\r') pictures on the TV."
