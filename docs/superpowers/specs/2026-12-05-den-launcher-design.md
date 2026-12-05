# Den – a home screen launcher for the Sony BRAVIA BF1

Design, approved 2026-12-05. Target: Sony BRAVIA BF1 (Google TV, Android 12 / SDK 31, MediaTek,
2.4 GB RAM, ~1 GB usually free, 1920x1080 UI). Built for this one TV; no store release.

## Goal

A home screen with a clean, Google TV–like layout, built around what is being watched. It must:

- keep every remote button working as it does now (volume ramp, mic / Assistant, Input, Netflix,
  number keys, Back, Home);
- keep the shortcuts the current launcher (`com.gathin.tvhome`) has: Inputs, Wi-Fi, Bluetooth, Settings;
- stay light: under 80 MB total memory (PSS) on Home and under 1 s from cold start to a usable Home.

APK size is not a constraint.

## Non-goals

- No accessibility service or remote-key helper. On this TV one broke held Volume Up ramping. The gear
  button stays unmapped, as now.
- No background service, scheduled job, polling, analytics or telemetry. No blur, no video backgrounds.
- No plugins, accounts, media-server integrations or phone remote (the things that make Lounge heavy).
- No change to the debloat state. Aerial Views stays the screensaver until Den's own screensaver (step 6)
  has been checked on the TV; uninstalling Aerial Views after that is the user's call.

## Decisions

| Topic | Decision |
|---|---|
| Name / package | Den, `com.abisheik.den`; project at `~/tv-debloat/home-launcher/` with its own git repo |
| Stack | Kotlin, classic Android Views (RecyclerView), minSdk 28, targetSdk 34, R8 release build |
| Images | Coil (View integration): 24 MB memory cache, 100 MB disk cache |
| Layout | "Big poster on top" (hero), Google TV style |
| Posters | Downloaded only when a title appears or changes; internet is used for nothing else |
| Extras | Hold-OK app menu, app rows from apps (preview channels), search, user groups |

## Permissions

| Permission | Why |
|---|---|
| `android.permission.READ_TV_LISTINGS` | Read other apps' Watch Next and preview-channel rows. Dangerous permission, granted at install with `pm grant`. Without it TvProvider returns only the caller's own rows. |
| `android.permission.INTERNET` | Poster and hero image downloads from the URIs apps publish; the screensaver's weather (Open-Meteo, while the screensaver is showing) |
| `android.permission.QUERY_ALL_PACKAGES` | List every launchable app |
| `android.permission.ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Wi-Fi pill state and label |
| `android.permission.ACCESS_FINE_LOCATION` | Only so Android reveals the Wi-Fi network name to the pill (granted with `pm grant`, as the current launcher does). No location is read. Without it the pill says "Wi-Fi". |

Nothing else. Specifically not: BLUETOOTH_*, SYSTEM_ALERT_WINDOW, accessibility, WRITE_SECURE_SETTINGS.

## Architecture

One Gradle app module. Packages, each with one job:

| Package | Job | Depends on |
|---|---|---|
| `apps` | Lists launchable apps (LEANBACK_LAUNCHER, then LAUNCHER). Listens for package added/removed/changed while Home is started. Resolves banners and icons. | PackageManager |
| `store` | One JSON file in app storage: app order, pinned apps, hidden apps, groups, enabled channel rows, dismissed Watch Next items (id + last engagement time), greeting name. Atomic write (temp file + rename). | – |
| `watchnext` | Queries `content://android.media.tv/watch_next_program` for Continue watching. Maps rows to `ResumeItem`; one malformed row is skipped, not the whole list. | ContentResolver |
| `channels` | Queries `content://android.media.tv/channel` (preview channels, `type = TYPE_PREVIEW`) and `preview_program` for app rows. | ContentResolver |
| `images` | Coil setup, size classes (tile and hero), cache limits, trim on `onTrimMemory`. | Coil |
| `system` | Shortcut intents: Inputs, Wi-Fi settings, Bluetooth / accessories, Settings. Input list and switching. | TvInputManager, PackageManager |
| `ui.home` | Top bar, hero, rows, focus rules, glow. | all of the above |
| `ui.menu` | Hold-OK menus. | apps, store |
| `ui.groups` | Create / rename / delete groups, add and remove apps. | store |
| `ui.search` | Search screen. | apps, watchnext, channels |
| `ui.settings` | Launcher settings screen. | store, channels |

Models are plain Kotlin data classes (`AppEntry`, `ResumeItem`, `ChannelRow`, `ProgramItem`), so mapping
and ordering logic can be unit-tested on the JVM without Android.

## Screens

### Home

Top to bottom:

1. **Top bar.** Greeting ("Good morning, Abisheik", name from the store) above the time; date below the
   time. On the right: [Search icon] [Inputs] [Wi-Fi: network name] [Bluetooth] [Settings].
2. **Hero** (~45 % of the height). Shows the focused Continue watching item: its large image with the
   left side darkened so the text stays readable, the title, the episode line or "12 min left", the
   publishing app's logo, and a **Resume** button. With an empty Continue watching row the hero shows the
   focused app's banner and name. When focus moves below the Continue watching row the hero collapses to a
   thin band that still shows the title; it expands again when focus returns.
3. **Continue watching.** Watch Next items, newest `last_engagement_time_utc_millis` first, at most 20.
   Poster with a progress bar (`last_playback_position_millis / duration_millis`), title below.
4. **Your apps.** Exactly 4 by default: YouTube, Prime Video, Nuvio, JioHotstar (user's choice, 2026-12-05),
   then any apps the user pins. Recently opened apps are not added to this row.
5. **App rows** the user enabled (e.g. YouTube recommendations), each titled with the channel's
   display name, at most 20 items.
6. **Groups**, in the user's order.
7. **All apps**: the remaining visible apps in one row; its last tile, "All apps", opens a full grid.

Empty rows are not shown.

### Remote

| Key | On Home |
|---|---|
| D-pad Left/Right | Move within the row; stop at both ends (no wrap, no jump to another row) |
| D-pad Up/Down | Move between rows, keeping the column as close as the row allows. Up from the first row goes to the top bar; Up in the top bar does nothing. Down from the top bar returns to the tile Up came from. |
| OK | Open the app; on a Continue watching or app-row item, open its deep link |
| Hold OK | App: Move, Hide, Add to group, App info, Uninstall. Continue watching item: Open app, Remove from row. App-row item: Open app, Hide this row. |
| Back | On Home: focus jumps to the first tile of the first row. It never leaves Home. In menus and screens: close them. |
| Home | Return to Home, scrolled to the top, focus on the first tile |
| Volume, Mute, Mic, Input, Netflix, numbers, channel, colour keys | Not consumed: they go to the system exactly as now |

Move mode (from the menu): Left/Right moves the tile, OK or Back drops it.

### Hold-OK menu

A small panel beside the tile, with dimmed surroundings. App info opens
`ACTION_APPLICATION_DETAILS_SETTINGS`. Uninstall opens the system uninstall dialog (`ACTION_DELETE`). It
is shown only for apps the user installed, never for system apps.

### Search

Opened from the search icon in the top bar. A text field with the on-screen keyboard. Results update as
you type, in rows: Apps (label match), Continue watching (title match), App rows (title match). Local
data only; no web search. The mic key keeps going to Google Assistant.

### Launcher settings

Opened by holding OK on the Settings pill (OK alone opens TV Settings). Contains: app rows (a toggle per preview channel), groups, hidden apps (show / unhide),
greeting name.

### Look

- Black background. A soft radial glow tinted with the focused image's dominant colour (Palette on the
  already-decoded small bitmap). The glow is drawn as one gradient drawable: no blur, no video.
- Focus: white outline and a 1.06× scale.
- Animations: fades and translations of about 150 ms. Hero image crossfade.
- Font: system sans (Roboto / Google Sans if present).

### Screensaver (`dream`)

A `DreamService` (`com.abisheik.den/.dream.DenDream`, `BIND_DREAM_SERVICE`), selected with
`settings put secure screensaver_components com.abisheik.den/.dream.DenDream`.

- **Pictures:** JPEGs in Den's own external folder, `/sdcard/Android/data/com.abisheik.den/files/screensaver/`
  (pushed with `adb push`; no storage permission needed). The 20 prepared 1920x1080 pictures from
  `~/tv-debloat/wallpapers-tv/` go there. Shuffled order. Each shows for 20 s, with a 1.5 s crossfade and a
  slow zoom (1.0→1.06 over the 20 s, one `ViewPropertyAnimator` per picture). Only the current and
  next picture are decoded (RGB_565, at the 1920x1080 screen size, about 4 MB each).
- **Overlay:** bottom-left: the full date (28sp) above the time (60sp, normal weight). Top-right: the
  weather, e.g. "30° ☁ Haze · Chennai" (28sp). Each new picture moves the overlay to the other side, to
  avoid burn-in.
- **Weather:** Open-Meteo's forecast API (no key or account) for Chennai's fixed coordinates
  (13.08, 80.27); `current=temperature_2m,weather_code`, Celsius. WMO weather codes are mapped to a short
  summary and an icon. Fetched when the screensaver starts and then every 30 minutes while it shows;
  never otherwise. The last result is cached with its time; if it is over 3 hours old it is hidden. A
  failed fetch hides the weather and keeps the clock.
- **Waking:** any key ends the screensaver (standard `DreamService` behaviour, not interactive).
- No pictures in the folder: black background with the clock and weather only.

## Data flow

**Opening Home (`onStart`):**

1. The app list comes from PackageManager on a background thread. Tiles show as soon as it is ready.
2. Watch Next and enabled channels are queried on a background thread (Dispatchers.IO), one query
   each, with an explicit column projection and no selection (the provider applies the caller filter).
3. Images: Coil loads from the memory and disk caches first. Misses download with at most 4 in parallel.

**While Home is in front:**

- A `ContentObserver` on `content://android.media.tv` (notifyForDescendants) triggers a re-query,
  debounced to 500 ms.
- A package broadcast receiver (registered in `onStart`) refreshes the app list.

**When another app is in front (`onStop`):** the observer and receiver are unregistered, in-flight image
requests are cancelled, and nothing runs. `onStart` always re-queries, which catches anything missed
(e.g. YouTube writing Watch Next as playback stops).

**Resume:** `Intent.parseUri(intent_uri, URI_INTENT_SCHEME)` plus `FLAG_ACTIVITY_NEW_TASK`. If that
throws or nothing resolves, the publishing package's leanback launch intent opens instead.

**Dismissed items:** "Remove from row" stores (id, last engagement time). The item stays hidden until
the app republishes it with a newer engagement time.

## Memory and performance budget

| Item | Budget |
|---|---|
| Total PSS on Home, idle, all rows scrolled once | < 80 MB target. Measured 2026-12-05: 62 MB at rest, 85 MB peak after scrolling every row, of which only ~41 MB is Den's own (private dirty); ~40 MB is clean, reclaimable mappings of shared libraries and other apps' APKs (opened to draw their banners) |
| Cold start (`am start -W`) to first frame | < 1 s; tiles before posters |
| Tile images | decoded at their view size (~300x170 posters, ~320x180 banners), RGB_565 where no alpha |
| Hero image | one at a time, ≤ 1280x720 |
| Coil memory cache | 16 MB cap (was 24; lowered 2026-12-05); cleared on `onTrimMemory(TRIM_MEMORY_UI_HIDDEN)` and above |
| Disk cache | 100 MB cap |
| Rows | RecyclerView with a shared view pool; an off-screen row clears its image requests |
| Items per row | ≤ 20; All apps grid is a separate screen |
| Hero load | starts 150 ms after focus settles, so fast scrolling doesn't fetch every hero |

Release build: R8 minify plus resource shrinking. After install: `cmd package compile -m speed -f`.

## System shortcuts (`system`)

| Pill | Opens |
|---|---|
| Inputs | Den's own input list from `TvInputManager.getTvInputList()` (HDMI ports, and the CEC devices behind them, which the framework lists as their own inputs labelled with the device name, via `TvInputInfo.loadCustomLabel` / `loadLabel`; plus Live TV). Selecting one sends `ACTION_VIEW` on `TvContract.buildChannelUriForPassthroughInput(inputId)`, handled by the Live TV app (`com.mediatek.tv.oneworld.tvcenter`). Live TV opens that app. The remote's Input key is not touched and keeps opening the TV's own input menu. |
| Wi-Fi | `Settings.ACTION_WIFI_SETTINGS`; label = current network name, else "Wi-Fi" |
| Bluetooth | `Settings.ACTION_BLUETOOTH_SETTINGS` if something resolves it; otherwise `android.settings.SLICE_SETTINGS` with extra `slice_uri` = `content://com.android.tv.settings.accessories.sliceprovider/general` (Remotes and accessories; verified on this TV) |
| Settings | OK opens the **Quick panel** (below). Hold OK opens Launcher settings. |

### Quick panel

A panel on the right, opened by the Settings pill, like Google TV's gear. Rows, each opening the TV's own page
(all verified to resolve on this TV with `cmd package resolve-activity`; a row whose intent doesn't resolve is
hidden):

| Row | Intent |
|---|---|
| Picture | `android.settings.DISPLAY_SETTINGS` |
| Sound | `android.settings.SOUND_SETTINGS` |
| Sound output (speakers / earphones / soundbar) | `android.settings.AUDIO_OUTPUT_SETTINGS` |
| Sleep timer | `android.settings.oem.TIMER_SETTINGS` |
| Power and energy | `android.settings.oem.POWER_SETTINGS` |
| Start screensaver | `com.android.systemui/.Somnambulator` |
| All settings | `android.settings.SETTINGS` |
| Launcher settings | Den's settings screen |

## Error handling

| Situation | Behaviour |
|---|---|
| READ_TV_LISTINGS not granted | Continue watching shows one tile, "Allow TV listings", which opens Den's App info page. The install script grants it, so this is a fallback. |
| A malformed provider row | Skipped and logged at debug level. The rest of the row stays. |
| Provider query throws (SecurityException, provider missing) | That row is hidden; Home still works |
| Image missing, no internet, bad URI | Coloured card (app's banner colour) with the title and the app logo |
| Deep link fails | Opens the publishing app instead; no toast unless that fails too |
| App removed while shown | Removed on the package broadcast, or on the next `onStart` |
| Store file corrupt | Renamed to `store.json.bad`; defaults used (dock order above) |

## Install and switch-over (`install-den.sh`)

1. Build the release APK (`./gradlew assembleRelease`, signed with a local release key kept outside git).
2. `adb install -r`, then `pm grant` for `android.permission.READ_TV_LISTINGS` and
   `android.permission.ACCESS_FINE_LOCATION`, then `cmd package compile -m speed -f com.abisheik.den`.
3. `cmd package set-home-activity --user 0 com.abisheik.den/.HomeActivity`.
4. Press Home, then check that `dumpsys activity activities | grep mFocusedApp` shows Den. Stop with an
   error if it doesn't.
5. The first time only: reboot and check that the TV boots into Den.

The current launcher `com.gathin.tvhome` stays installed and enabled. The script prints the switch-back
command: `adb shell cmd package set-home-activity --user 0 com.gathin.tvhome/.MainActivity`. No package
is disabled or uninstalled, and `restore-tv.sh` keeps working (it sets Google TV's launcher as Home).

Waking from standby currently lands on Home through the system itself (the current launcher has
`power_on_home` off). Den relies on the same behaviour. It is checked after the switch-over, and a
screen-on receiver is added only if the check fails.

## Testing

**JVM unit tests:**
- Watch Next cursor mapping (missing title, null duration, bad intent URI, ordering, the 20 cap)
- Dismissed-item rule (hidden until the engagement time is newer)
- Store round trip and corrupt-file fallback
- Row and group ordering
- Column-keeping rule for Up/Down
- Search matching
- Weather code to summary/icon mapping and the 3-hour staleness rule (step 6)

**On the TV, after each build step:**
- screenshots of each screen;
- D-pad from every edge of every row and the top bar;
- `dumpsys meminfo com.abisheik.den` idle and after scrolling all rows (< 80 MB);
- `am start -W` cold start (< 1 s);
- Continue watching: pause in YouTube and in Nuvio, return Home, check that the item appears and that
  Resume opens the same episode.

**Real remote, by the user:** volume ramp, mic, Input, Netflix, Back, Home; connect earphones from the
Bluetooth pill.

## Build order

Each step ends with on-TV checks and a screenshot.

1. Project skeleton, top bar with shortcuts, Your apps and All apps rows, focus rules and the remote. Then
   the install script and the Home switch (old launcher kept as fallback).
2. Continue watching and the hero.
3. App rows from preview channels, plus the setting to choose them.
4. Hold-OK menus, move mode, hide and groups.
5. Search, then the launcher settings screen.
6. Screensaver (`DenDream`), pictures pushed to Den's folder, selected as the TV's screensaver. Aerial
   Views stays installed until the user decides.

## Risks

- **YouTube may publish no Watch Next rows** on this TV; on similar sets it publishes only preview
  channels. Then YouTube items appear only in app rows, not in Continue watching. This can't be fixed
  from the launcher; step 2 checks it on the real provider first.
- **Nuvio** declares `INITIALIZE_PROGRAMS` and `WRITE_EPG_DATA`, but whether it writes Watch Next is
  unverified until step 2.
- **Poster URIs may need headers or expire.** Those posters fall back to coloured cards.
