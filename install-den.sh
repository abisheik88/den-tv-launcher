#!/usr/bin/env bash
# Build Den and make it the TV's Home.
#
#   ./install-den.sh <tv-ip>            or: TV_HOST=<tv-ip> ./install-den.sh
#
# Steps: unit tests + release build, install, grant permissions (TV listings for Continue watching; location only
# so Android shows the Wi-Fi name), turn on the hold-Home-for-Wi-Fi service, compile ahead of time, make Den the Home, press Home and check Den is really
# in front. If it isn't, the old launcher (com.gathin.tvhome) is made Home again and the script stops.
# Nothing is disabled or uninstalled. The old launcher stays installed as the fallback. Switch back any time:
#   adb -s <tv-ip>:5555 shell cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity
set -euo pipefail
IP="${1:-${TV_HOST:-}}"
[ -n "$IP" ] || { echo "Usage: ./install-den.sh <tv-ip>   (or set TV_HOST)" >&2; exit 1; }
DEV="$IP:5555"
PKG=com.abisheik.den
DEN_HOME="$PKG/.ui.home.HomeActivity"
OLD_HOME=com.gathin.tvhome/.MainActivity
HERE="$(cd "$(dirname "$0")" && pwd)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
cd "$HERE"

[ -f keystore.properties ] || { echo "keystore.properties is missing: release builds need the signing key (see README)." >&2; exit 1; }
adb connect "$DEV" >/dev/null
[ "$(adb -s "$DEV" get-state 2>/dev/null)" = device ] || {
  echo "Cannot reach the TV at $DEV. Turn on USB debugging and accept the prompt on the TV." >&2; exit 1; }
tv() { adb -s "$DEV" shell "$@"; }

echo "== build"
./gradlew --no-daemon -q testReleaseUnitTest assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
echo "APK: $(stat -c %s "$APK") bytes"

echo "== install"
adb -s "$DEV" install -r "$APK"
tv pm grant "$PKG" android.permission.READ_TV_LISTINGS
tv pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION
# Hold Home for two seconds to open the Wi-Fi picker (an accessibility service that watches only Home).
# Added to any services already on, never replacing them.
SVC="$PKG/$PKG.system.HomeHoldService"
ON="$(tv settings get secure enabled_accessibility_services | tr -d '\r')"
case ":$ON:" in
  *":$SVC:"*) ;;
  ":null:"|"::") tv settings put secure enabled_accessibility_services "$SVC" ;;
  *) tv settings put secure enabled_accessibility_services "$ON:$SVC" ;;
esac
tv settings put secure accessibility_enabled 1
tv cmd package compile -m speed -f "$PKG" >/dev/null

echo "== make Den the Home"
tv cmd package set-home-activity --user 0 "$DEN_HOME"
tv input keyevent HOME
sleep 3
FOCUSED="$(tv dumpsys activity activities | grep -m1 mFocusedApp || true)"
if [[ "$FOCUSED" == *"$PKG"* ]]; then
  echo "Den is Home."
else
  echo "Den did not come to the front ($FOCUSED). Making the old launcher Home again." >&2
  tv cmd package set-home-activity --user 0 "$OLD_HOME"
  tv input keyevent HOME
  exit 1
fi
echo "Switch back any time: adb -s $DEV shell cmd package set-home-activity --user 0 $OLD_HOME"
