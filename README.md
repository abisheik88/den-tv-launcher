# Den

A Google TV–style home screen for the Sony BRAVIA BF1: one big picture of what you were watching, Continue
watching, your apps, the rows apps publish, your own groups, and search. Plus its own screensaver.
Kotlin, classic Android Views, no background services; the internet is used only for posters and the
screensaver's weather.

Design: `docs/superpowers/specs/2026-12-05-den-launcher-design.md`.
Plan: `docs/superpowers/plans/2026-12-05-den-launcher.md`.

## Install or update

Needs ADB on the TV (Developer options, USB debugging), JDK 17+, the Android SDK in `~/Android/Sdk`, and the
signing key (`keystore.properties`, which points to `~/tv-debloat/keys/den-release.jks`; both are kept out of
git, so keep a copy, because updates must be signed with the same key).

```
./install-den.sh [tv-ip]          # default 10.160.27.206
```

It runs the unit tests, builds, installs, grants Den's two runtime permissions, compiles it for speed, makes it
the Home and checks that it really opens. If it doesn't, the previous launcher is made Home again.

## Switch back to the previous launcher

The previous launcher (`com.gathin.tvhome`) stays installed:

```
adb -s <tv-ip>:5555 shell cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity
```

## Screensaver pictures

```
python3 -I ~/tv-debloat/scripts/prep_screensaver.py ~/Downloads/Wallpapers ~/tv-debloat/wallpapers-tv
./push-screensaver.sh
adb -s <tv-ip>:5555 shell settings put secure screensaver_components com.abisheik.den/.dream.DenDream
```

## Build and test only

```
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew testDebugUnitTest assembleDebug
```
