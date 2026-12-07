<h1 align="center">Den</h1>

<p align="center">
  <b>A fast, clean home screen for Android TV / Google TV.</b><br>
  Your apps up front, a glow that follows what you choose, search that looks into your apps, and a screensaver with your own pictures.
</p>

<p align="center">
  <img src="docs/screenshots/home.jpg" width="90%" alt="Den's home screen: greeting and clock, Search, Inputs, Wi-Fi, Bluetooth and Settings buttons, four large app tiles under 'Your apps', and the All apps row, on a red glow from the focused YouTube tile">
</p>

<p align="center">
  <img alt="Android TV 9+" src="https://img.shields.io/badge/Android%20TV-9%2B-1f1f1f?style=flat-square">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white">
  <img alt="Classic Views" src="https://img.shields.io/badge/UI-classic%20Views-3DDC84?style=flat-square">
  <img alt="Unit tests" src="https://img.shields.io/badge/unit%20tests-179%20passing-2ea44f?style=flat-square">
  <img alt="Memory" src="https://img.shields.io/badge/memory-~60%20MB-555?style=flat-square">
</p>

---

## Why Den

The stock Google TV home is heavy, ad-driven and slow on modest TV hardware. Den is the opposite. It is a small Kotlin app
made with plain Android Views, no background services and no telemetry, built to feel instant with a remote.

- **Opens in under half a second** (cold start ~0.4 s) and uses **~60 MB** of memory at rest on a 2.4 GB MediaTek TV.
- **Never loses focus.** Every D-pad move is decided by Den itself: rows stop at their ends, Up and Down land on the
  closest tile, and Back always does the obvious thing.
- **Does nothing in the background.** It reads app rows only while Home is on screen, and it fetches the screensaver's
  weather only while the screensaver runs.

## Features

| | |
|---|---|
| **Your apps** | Four large tiles (configurable) with the app's name always shown below. Hold OK to move, pin, group, hide or uninstall. |
| **Glow** | A soft background glow in the focused app's own colour: YouTube red, Prime Video blue, and so on. |
| **All apps** | One row on Home plus a full grid. Every installed app is there, and hidden apps can be brought back in settings. |
| **Search** | Apps, titles from the rows your apps publish (grouped by app), a **Nuvio** row from the Cinemeta catalogue, and **Search in your apps**: one press hands your words to YouTube, JioHotstar, Play Store and any app that accepts a search. Voice typing works in the search box. |
| **Quick panel** | The Settings button opens Picture, Sound, Sound output, Sleep timer, Power and energy, Start screensaver, All settings and Launcher settings. Rows the TV doesn't support are hidden. |
| **Inputs** | HDMI ports in order (with CEC device names when available) and Live TV, one press to switch. |
| **Bluetooth** | One press to the TV's Remotes and accessories page, to connect earphones and speakers. |
| **Continue watching** *(optional)* | A big poster of what you were watching, with a Resume button and a row of everything in progress, from apps that publish Watch Next. Off by default; you choose which apps take part. |
| **App rows** *(optional)* | Rows that apps publish to the TV (e.g. "JioHotstar · Top Picks For You"), each switched on or off in Launcher settings. |
| **Groups** | Your own rows of apps, e.g. "Anime". |
| **Screensaver** | Your pictures with a slow cinematic zoom and crossfade, a large clock and date, and the current weather (with a moon at night). The text swaps sides with each picture so nothing burns in. |
| **Like Google TV** | Back on Home goes to the first tile; Back again starts the screensaver. The TV's own power settings then turn it off. |
| **Wi-Fi in two seconds** | Hold Home for two seconds, in any app, to open the TV's Wi-Fi picker and switch networks. |

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/glow.jpg" alt="Prime Video focused, with a blue glow behind the home screen"><br><sub>The glow follows the focused app's colour.</sub></td>
    <td width="50%"><img src="docs/screenshots/all-apps.jpg" alt="The All apps grid with every installed app in six columns"><br><sub>All apps, alphabetical, with names under every tile.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/search.jpg" alt="Search for 'you': YouTube and YouTube Music under Apps, then Search in your apps tiles for YouTube, JioHotstar, Crunchyroll, Play Store, Sony Pictures Core and VLC"><br><sub>Search: your apps, then one press to search inside them.</sub></td>
    <td><img src="docs/screenshots/settings.jpg" alt="Launcher settings: on/off switches for app rows and for Continue watching per app"><br><sub>Launcher settings: everything is a switch.</sub></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src="docs/screenshots/quick-panel.jpg" width="28%" alt="The Settings quick panel: Picture, Sound, Sound output, Sleep timer, Power and energy, Start screensaver, All settings, Launcher settings"><br><sub>The quick panel on the Settings button.</sub></td>
  </tr>
</table>

## Remote

| Button | On Home |
|---|---|
| ◀ ▶ | Move within a row; stops at both ends |
| ▲ ▼ | Move between rows, to the closest tile. Up from the first row reaches the top bar |
| OK | Open the app, title or button |
| Hold OK | The tile's menu: Open, Move, Pin to Your apps, Add to group, Hide, App info, Uninstall |
| Back | Jump to the first tile; Back again starts the screensaver |
| Home | Back to Home, at the top |
| Hold Home 2 s | The TV's Wi-Fi picker, from any app. Pick a network; Back closes it |
| Volume, mute, mic, Input, Netflix, numbers | Untouched: they go to the TV as usual |

Move mode (from the menu): ◀ ▶ move the tile live, OK or Back drops it.

## Install

You need a TV with **ADB** turned on (Settings → System → About → click *Build* 7 times, then Developer options →
USB or Network debugging), a computer with **JDK 17+** and the **Android SDK** (platform 34).

**1. Create your own signing key, once.** Keep it safe: every update must be signed with the same key.

```bash
keytool -genkeypair -keystore ~/den-release.jks -alias den -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Den"
cat > keystore.properties <<EOF
storeFile=$HOME/den-release.jks
storePassword=<your password>
keyAlias=den
keyPassword=<your password>
EOF
```

`keystore.properties` and `*.jks` are in `.gitignore`.

**2. Build, install and make Den the Home.**

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./install-den.sh <tv-ip>          # or: TV_HOST=<tv-ip> ./install-den.sh
```

The script runs the unit tests, builds the release APK, installs it, grants its two runtime permissions, compiles it
ahead of time, makes it the Home and **checks that it really opens**. If it doesn't, the previous Home is restored.

> **Google TV note.** A built-in Home screen always outranks an installed one. On Google TV, Den becomes the Home only
> after the stock home (`com.google.android.apps.tv.launcherx`) and the setup wizard's recovery screen
> (`com.google.android.tungsten.setupwraith`) are disabled with `pm disable-user --user 0` (never uninstalled). Check that
> the setup wizard doesn't own your saved Wi-Fi network first (`dumpsys wifi | grep -o 'cname=[^ ]*'`). If it does,
> forget and re-join the network, or the TV will drop off Wi-Fi. Keep another launcher installed as a fallback.

**Switch back** any time:

```bash
adb shell cmd package set-home-activity --user 0 <other.launcher.package>/<.HomeActivity>
```

## Screensaver

```bash
python3 -I tools/prep_screensaver.py ~/Pictures/wallpapers ./wallpapers   # 1920×1080, slightly darkened, no EXIF (needs Pillow)
./push-screensaver.sh ./wallpapers <tv-ip>                                # into Den's own folder: no storage permission
adb shell settings put secure screensaver_components com.abisheik.den/.dream.DenDream
```

Each picture shows for 20 s, with a 1.5 s crossfade and a slow zoom. Only two pictures are ever in memory.

## Configure

| What | Where |
|---|---|
| Weather city and coordinates | `app/src/main/res/values/den_config.xml` (rebuild after changing) |
| Greeting name | On the TV: hold OK on **Settings** → Launcher settings → Greeting name |
| App rows, Continue watching, groups, hidden apps | Launcher settings on the TV |
| Default *Your apps* | `StoreData.DEFAULT_DOCK` (package names, in order); afterwards hold OK on a tile to move, pin or remove |

Settings live in one small JSON file in Den's storage. A corrupt file is set aside and defaults are used.

## Privacy and permissions

Den has **no analytics, no accounts and no background services**. Network use is limited to three things:

| Request | When | What is sent |
|---|---|---|
| Poster and banner images | When a row with pictures is on screen | The image URLs your apps published |
| Weather ([Open-Meteo](https://open-meteo.com)) | When the screensaver starts, then every 30 min while it runs | The coordinates from `den_config.xml` |
| Nuvio search ([Cinemeta](https://v3-cinemeta.strem.io)) | 0.5 s after you stop typing in Search, only if Nuvio is installed | The words you typed |

| Permission | Why |
|---|---|
| `READ_TV_LISTINGS` | Read the rows apps publish to the TV (app rows, Continue watching) |
| `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | The requests above; the Wi-Fi button's network name |
| `ACCESS_FINE_LOCATION` | Only so Android reveals the Wi-Fi network name to the Wi-Fi button. No location is read |
| `QUERY_ALL_PACKAGES` | List every installed app |
| Accessibility service *Den: hold Home for Wi-Fi* | Notice Home held for two seconds. It sees key presses only, never the screen, consumes no key and sends nothing anywhere. `install-den.sh` turns it on; turn it off in Settings → Accessibility |

**Why an accessibility service?** Android sends a held Home to the stock Google TV home's dashboard and lets no other app
take it over. Watching key presses is the only way for a launcher to notice the hold everywhere.

## Performance

Measured on a Sony BRAVIA BF1 (Google TV, Android 12, MediaTek ARMv7, 2.4 GB RAM):

| | |
|---|---|
| Cold start to Home | 0.37–0.49 s |
| Memory, at rest | ~60 MB PSS |
| Memory, peak after scrolling everything | ~85 MB PSS, of which ~41 MB is Den's own (the rest is shared, reclaimable mappings) |
| Janky frames while scrolling | ~1 % |
| Screensaver | ~35 MB |

How: banners are drawn once at tile size and cached; posters are decoded at card size in RGB_565 through
[Coil](https://coil-kt.github.io/coil/) with a 16 MB memory cap; every list uses DiffUtil with stable ids; nothing runs
while Home is stopped.

## Known limitations

- **The remote's ⚙ button** does nothing on some Google TV sets. On the BRAVIA it arrives as `KEYCODE_NOTIFICATION`, which
  the system sends only to the stock Google TV home. Use Den's **Settings** button instead.
- **Voice search for titles from the Home screen** (remote mic → Google Assistant) needs the stock Google TV home to show
  its results. Use Den's Search and hold the mic while the keyboard is open: your words are typed into the box.
- **YouTube** publishes no Watch Next or app rows on Google TV, so it doesn't appear in Continue watching. *Search YouTube*
  works.
- **Switching Wi-Fi** goes through the TV's own picker: Android lets only system apps join a network, so Den opens the
  picker rather than drawing its own list.
- **Opening a title in an app** (Nuvio, JioHotstar) may show that app's own "Who's watching?" screen first.
- Tested on one TV, a Sony BRAVIA BF1. Other Android TV / Google TV sets should work, but vendor details (inputs, Quick
  panel pages) can differ.

## Build and test

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew testDebugUnitTest      # 179 JVM unit tests
./gradlew assembleRelease        # needs keystore.properties for a signed APK
```

Kotlin 2.0, AGP 8.5, compileSdk 34, minSdk 28. Dependencies: AndroidX Core, RecyclerView, Palette, Kotlin coroutines,
Coil. Unit tests cover the row building, store and settings edits, search ranking, focus rules, provider mapping, weather
parsing and colour rules.

## Project layout

```
app/src/main/java/com/abisheik/den/
├── apps/        installed apps, launch intents, banner cache
├── home/        rows on Home (pure logic: RowBuilder, ResumeRules, FocusRules, ChannelRules, …)
├── media/       TV provider readers: Watch Next, preview channels, change watcher
├── search/      search index, Cinemeta client, "search in your apps"
├── store/       settings JSON (StoreData, StoreCodec, Store)
├── system/      Inputs, Wi-Fi, Bluetooth, settings shortcuts, remote keys
├── dream/       the screensaver: pictures, clock, weather
├── images/      the image loader
└── ui/          home, tiles, posters, panels, menus, search, settings, all apps
```

Design and history: [`docs/superpowers/specs/2026-12-05-den-launcher-design.md`](docs/superpowers/specs/2026-12-05-den-launcher-design.md)
and [`docs/superpowers/plans/2026-12-05-den-launcher.md`](docs/superpowers/plans/2026-12-05-den-launcher.md).

## Credits

- Icons: [Material Design icons](https://fonts.google.com/icons) (Apache 2.0).
- Weather: [Open-Meteo](https://open-meteo.com) (free, no key). Catalogue: [Cinemeta](https://v3-cinemeta.strem.io), the
  public Stremio catalogue.
- Ideas: [cleanyourtv](https://github.com/Gathin23/cleanyourtv) (debloating and launcher safety rules) and
  [Lounge](https://github.com/gingerbreadfork/lounge) (reading Watch Next with `READ_TV_LISTINGS`). No code from either
  project is used.

App names and logos shown in the screenshots belong to their owners.

## License

No license has been chosen yet, so all rights are reserved by the author. Open an issue if you'd like to use the code.
