# Den launcher – implementation plan

> For agentic workers: each task below is a self-contained brief. Work only in the files your task owns, build
> and test as described, commit in your worktree, and report back. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Build Den, a Google TV–style home screen launcher for the Sony BRAVIA BF1, as the spec describes.

**Spec:** `docs/superpowers/specs/2026-12-05-den-launcher-design.md`. Read it first: it is the source of truth
for behaviour, layout, permissions and budgets.

**Architecture:** One Kotlin app module (`app/`), classic Android Views. The foundation (commit `f6fa5c8`)
already holds:
- the design system;
- the data models;
- the settings store;
- the Home row logic, with tests;
- the data-source interfaces;
- a stub of every class a task fills in, with its final signature.

Tasks fill in their own files in parallel git worktrees. The lead merges them, then installs and checks
everything on the TV.

**Tech stack:** Kotlin 2.0.21, AGP 8.5.2, Gradle 8.9, compileSdk/targetSdk 34, minSdk 28, RecyclerView 1.3.2,
core-ktx 1.13.1, coroutines 1.8.1, Coil 2.7.0, Palette 1.0.0, JUnit 4, org.json for JVM tests.

## Global constraints (every task)

- **Build and test** with
  `export ANDROID_HOME=$HOME/Android/Sdk && ./gradlew --no-daemon -q testDebugUnitTest assembleDebug`.
  It must pass with no test failures before you commit.
- **Shared files are read-only for tasks:**
  - `AndroidManifest.xml`, `app/build.gradle.kts`
  - `res/values/{colors,dimens,integers,styles,themes,strings}.xml`, every `res/drawable/den_*`, `res/color/den_*`,
    `res/layout/den_side_panel*.xml`
  - `DenApp.kt`, `store/*`, `home/*`
  - `media/MediaModels.kt`, `media/Sources.kt`
  - `system/{Shortcuts,NetworkWatcher,NetworkLabel}.kt`
  - `ui/FocusAnim.kt`, `ui/SidePanel.kt`, `images/DenImages.kt`

  If you need a change in one of them, don't make it: describe it in your report.
- **Resource names** are prefixed with your area (`home_`, `sys_`, `media_`, `dream_`, `search_`, `settings_`,
  `menu_`). Strings go in your own `res/values/strings_<area>.xml`. That way parallel work never collides.
- **Use the design system:** colours `@color/den_*`, sizes `@dimen/den_*`, motion `@integer/den_motion_*`, type
  styles `Den.Text.*`, pills `Den.Pill`, panels via `ui/SidePanel`, focus motion via `ui/FocusAnim`.
  - No hard-coded colours or sizes when a token exists.
  - The look is black, calm and high-contrast: a white focus ring, 1.06–1.08 focus scale, ~150 ms motion.
    No blur, no video, no shadows under tiles.
- **Performance:**
  - Never do disk, network, PackageManager or ContentResolver work on the main thread.
  - No polling, no background services, no work while Den is stopped.
  - Decode images at view size. Use DiffUtil (`ListAdapter`) and stable keys.
  - Don't allocate in `onBindViewHolder` hot paths beyond what binding needs.
- **The TV** (`10.160.27.206:5555`, via `adb -s 10.160.27.206:5555`) is shared.
  - Tasks may run only read-only queries: `shell dumpsys …`, `shell cmd package resolve-activity …`,
    `shell content query …`, `shell getprop …`.
  - No `input`, no `am start`, no `install`, no `pm`, no `settings put`, no screenshots. The lead does all
    on-TV interaction.
- **Privacy:** no analytics or logging of titles, accounts or URLs. Debug logs may print counts only.
- **Commits:** commit in your worktree with message `area: what changed` and end the message with
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Use
  `git -c user.name="Abisheik" -c user.email="noreply@localhost" commit …`.
- **Report:** files changed, test count, anything you could not do, and any change needed in a shared file.

## Phases

| Phase | Who | What |
|---|---|---|
| A | lead | Foundation (done, `f6fa5c8`) |
| B | 4 tasks in parallel | B1 Home shell, B2 System panels, B3 TV provider data, B4 Screensaver |
| C | lead | Merge B; wire the parts together; install on the TV; check D-pad, memory and start time; switch Home; reboot test |
| D | 3 tasks in parallel | D1 Hero + Continue watching + app rows UI, D2 Hold-OK menus + move + groups, D3 Search + Launcher settings |
| E | lead | Merge D; on-TV checks; screensaver switch-over; user checks with the real remote |

---

## Task B1: Home shell

**Owns:**
- `ui/home/HomeActivity.kt`, `ui/home/TopBar.kt`, `ui/home/RowsAdapter.kt`
- `ui/tiles/TileAdapter.kt`, `ui/apps/AllAppsActivity.kt`
- `res/layout/{activity_home,home_row,home_tile_app,activity_all_apps}.xml`
- `res/values/strings_home.xml`, `res/drawable/home_*`
- tests under `app/src/test/java/com/abisheik/den/ui/home/`

**Uses:** `DenApp` (`apps`, `store`, `art`), `RowBuilder.build(apps, data)`, `AppsRow`, `Recents.record`,
`Greeting.line`, `FocusRules.closest`, `NetworkWatcher`, `Shortcuts`, `InputsPanel(activity).show()`,
`QuickPanel(activity, onLauncherSettings).show()`, `FocusAnim`, `SearchActivity`, `LauncherSettingsActivity`.

**Build:**
- [ ] **Layout** (`activity_home.xml`), on a black window:
  1. **Top bar**, `den_edge` side margins, `den_top` top margin. Left: greeting (`Den.Text.Overline`), clock
     (`Den.Text.Clock`), date (`Den.Text.Overline`).
  2. **Pills**, right-aligned and vertically centred on the clock: Search (icon-only, `Den.Pill.Icon`,
     `den_ic_search`), Inputs (`den_ic_input`), Wi-Fi (`den_ic_wifi`, max width 200dp, text = network label),
     Bluetooth (`den_ic_bluetooth`), Settings (`den_ic_settings`).
  3. Under the top bar, an empty `FrameLayout` `@+id/heroContainer` (height 0, `visibility=gone`); D1 fills it.
  4. A vertical `RecyclerView` `@+id/rows` filling the rest, `clipChildren=false`, `clipToPadding=false`,
     bottom padding 48dp.
- [ ] **Rows:**
  - `RowsAdapter` is a `ListAdapter<HomeRow, …>` keyed by `HomeRow.id`. It renders `AppsRow` (`home_row.xml`:
    title in `Den.Text.RowTitle` at `den_edge`, then a horizontal RecyclerView with `den_edge` side padding).
  - Give it a `viewType` per row class, so D1 can add `ResumeRow` and `ProgramsRow` holders. Unknown types
    render nothing.
  - All horizontal lists share one `RecycledViewPool`; `itemAnimator = null`; `initialPrefetchItemCount = 7`.
- [ ] **App tile** (`home_tile_app.xml`, `TileAdapter`):
  - The tile is a `den_app_tile_w` × `den_app_tile_h` card (`den_card_bg`, `den_tile_focus` foreground,
    `clipToOutline`) showing the banner bitmap from `TileArt`.
  - An app with no banner shows its icon (centred) and its label in `Den.Text.Caption` instead.
  - Below the card, the app label (`Den.Text.Caption`, white) fades in only while the tile is focused.
  - Focus uses `FocusAnim.scale(view, focused)`.
  - Art loads off the main thread: use `art.cached()` first, else `art.load()` in a coroutine. Cancel it on
    rebind and recycle, and drop late results for a recycled holder.
  - `AppsRow.allAppsTile` adds a last tile with `den_ic_apps` and "All apps".
  - Callbacks: `onApp(app)`, `onAppLongPress(app, view)` (a no-op in HomeActivity for now; D2 fills it),
    `onAllApps()`.
- [ ] **Data:**
  - In `onStart`, load apps and `store.load()` on `Dispatchers.IO`, then submit `RowBuilder.build(apps, data)`.
  - Re-run on package added/removed/changed broadcasts (registered in `onStart`, unregistered in `onStop`,
    debounced 300 ms). Call `art.invalidate(pkg)` for the changed package.
  - Opening an app records it with
    `store.update { it.copy(recents = Recents.record(it.recents, pkg)) }` on IO.
  - A failed launch shows the `not_available` toast.
- [ ] **Top bar behaviour:**
  - The clock, date and greeting update on `ACTION_TIME_TICK`, `TIME_CHANGED` and `TIMEZONE_CHANGED`, while
    started. Use 12/24 h per `DateFormat.is24HourFormat`, no AM/PM, and the date pattern
    `getBestDateTimePattern(locale, "EEEEdMMMM")`. The greeting comes from `Greeting.line(hour, data.greetingName)`.
  - The Wi-Fi label comes from `NetworkWatcher` (start in `onStart`, stop in `onStop`).
  - Clicks:
    - Search opens `SearchActivity`.
    - Inputs: `InputsPanel(this).show()`.
    - Wi-Fi: `Shortcuts.wifi`; holding OK on it does the same.
    - Bluetooth: `Shortcuts.bluetooth`.
    - Settings: `QuickPanel(this) { open LauncherSettingsActivity }.show()`. Holding OK on Settings opens
      `LauncherSettingsActivity`.
  - Pills scale with `FocusAnim.PILL_SCALE`.
- [ ] **Remote** (`dispatchKeyEvent`), exactly as the spec's Remote table says:
  - Left/Right stop at both row ends and at both ends of the pill bar.
  - Up/Down move between rows to the tile whose on-screen centre is closest (`FocusRules.closest`). If the
    target row isn't laid out yet, scroll it into view and retry up to 3 times.
  - Up from the first row goes to the nearest pill; Up in the bar does nothing; Down from the bar goes back
    to the last focused tile.
  - A focused row scrolls so its top sits at the top of the rows list (`smoothScrollBy`).
  - Back, on both ACTION_DOWN and ACTION_UP, is consumed: on ACTION_UP it scrolls to the top and focuses the
    first tile of the first row.
  - `onNewIntent` (the Home key) does the same.
  - Every other key goes to `super`.
  - On the first load, focus the first tile of the first row.
- [ ] **All apps grid** (`AllAppsActivity`): title "All apps" (`Den.Text.Display`), then a 6-column
  `GridLayoutManager` of the same tiles with `RowBuilder.grid(apps, data)`. Focus starts on the first tile;
  Back closes the grid.
- [ ] **Unit test:** the pure helper you extract for the key handling, e.g. which row/column a move lands on
  (`ui/home/`).
- [ ] Build, test, commit `home: Home shell, top bar, app rows and All apps grid`.

## Task B2: System panels

**Owns:**
- `system/Inputs.kt`, `system/InputLabels.kt` (new, pure)
- `ui/panels/InputsPanel.kt`, `ui/panels/QuickPanel.kt`
- `res/values/strings_system.xml`, `res/drawable/sys_*`
- tests under `app/src/test/java/com/abisheik/den/system/`

**Uses:** `ui/SidePanel`, `system/Shortcuts`.

**Build:**
- [ ] **`Inputs.list()`:**
  - Take `TvInputManager.tvInputList` where `isPassthroughInput && !isHidden(context)`. Labels use
    `loadCustomLabel(context) ?: loadLabel(context)`.
  - A CEC device (an input with a `parentId`) shows as "<device> · <parent label>". Its parent HDMI input is
    then left out, so each port appears once. Keep the framework's order.
  - Append "Live TV" (`liveTv = true`) when `com.mediatek.tv.oneworld.tvcenter` has a leanback launch intent.
  - Put the labelling and parent-hiding rule in `InputLabels` (pure, takes simple data classes) and unit-test it.
- [ ] **`Inputs.open(source)`:**
  - Live TV: launch the tvcenter app.
  - Otherwise: `Intent(ACTION_VIEW).setDataAndType(TvContract.buildChannelUriForPassthroughInput(id), "vnd.android.cursor.item/channel")`.
    Try it with `setPackage("com.mediatek.tv.oneworld.tvcenter")` first, then without (`Shortcuts.tryStart` /
    `Shortcuts.start`).
- [ ] **`InputsPanel.show()`:** a `SidePanel` titled "Inputs", one row per source (icon `den_ic_input`; Live TV
  gets a TV icon `sys_ic_tv`). With no sources it shows `note("No inputs found")`.
- [ ] **`QuickPanel.show()`:**
  - A `SidePanel` titled "Settings" with the rows below. Each row has its own `sys_ic_*` Material icon
    (Apache 2.0 path data, white, 22dp).
  - Before adding a row, check its intent resolves with `PackageManager.resolveActivity`; a row that doesn't
    resolve is hidden. The manifest already has `QUERY_ALL_PACKAGES`.
  - The Launcher settings row calls `onLauncherSettings()`.
  - Check each intent resolves on the TV with read-only `adb shell cmd package resolve-activity --brief -a <action>`,
    and record the results in your report.

  | Row | Intent |
  |---|---|
  | Picture | `android.settings.DISPLAY_SETTINGS` |
  | Sound | `android.settings.SOUND_SETTINGS` |
  | Sound output | `android.settings.AUDIO_OUTPUT_SETTINGS` |
  | Sleep timer | `android.settings.oem.TIMER_SETTINGS` |
  | Power and energy | `android.settings.oem.POWER_SETTINGS` |
  | Start screensaver | component `com.android.systemui/.Somnambulator` |
  | All settings | `android.settings.SETTINGS` |
  | Launcher settings | callback |
- [ ] **Unit tests:** `InputLabels` (CEC child label, parent hidden, order kept, no children).
- [ ] Build, test, commit `system: Inputs and Quick panels`.

## Task B3: TV provider data

**Owns:**
- `media/TvProviderWatchNext.kt`, `media/TvProviderChannels.kt`, `media/TvProviderWatcher.kt`
- `media/ProviderMapping.kt` (new, pure)
- tests under `app/src/test/java/com/abisheik/den/media/`

**Uses:** `media/MediaModels.kt`, `media/Sources.kt`, `android.media.tv.TvContract` (framework constants;
no androidx.tvprovider dependency).

**Build:**
- [ ] **`ProviderMapping`:** pure functions from a row abstraction to models, so the logic is JVM-testable.
  Use `fun interface Row { fun get(column: String): Any? }`, or a `Map<String, Any?>`.
  - `toResumeItem(row): ResumeItem?`:
    - Returns null when the title or package is missing.
    - `key` = "<package>/<internal_provider_id or _id>".
    - `subtitle` = "S<season> E<episode> · <episode_title>", built from the parts that exist.
    - `posterUri` = poster_art_uri ?: thumbnail_uri; `heroUri` = thumbnail_uri ?: poster_art_uri.
    - Position, duration and last engagement come from their columns (0 when missing).
    - Only rows that are browsable (COLUMN_BROWSABLE ≠ 0, when present) count.
  - `toProgramItem(row)`: maps the poster aspect ratio constant to a float (16:9 = 1.78, 3:2, 4:3, 1:1,
    2:3 = 0.67; unknown 1.78).
  - `toChannelInfo(row)`: keeps only rows of TYPE_PREVIEW.
- [ ] **`TvProviderWatchNext.load()`:** query `TvContract.WatchNextPrograms.CONTENT_URI` with an explicit
  projection of only the needed columns and no selection. Map each row in its own try/catch (skip bad rows),
  and catch `SecurityException` or anything else to return an empty list. Log counts per package at debug level
  (no titles).
- [ ] **`TvProviderChannels`:**
  - `channels()` queries `TvContract.Channels.CONTENT_URI` and keeps preview channels, whatever their browsable
    flag.
  - `programs(id, limit)` queries `TvContract.buildPreviewProgramsUriForChannel(id)` with an explicit projection,
    skips rows where `browsable = 0`, keeps the provider's order (`weight` descending when present) and stops at
    `limit`.
  - Errors return empty, as in the Watch Next loader.
- [ ] **`TvProviderWatcher`:** a `ContentObserver` on `TvContract.AUTHORITY`'s base URI
  (`content://android.media.tv`, notifyForDescendants) on a main-thread Handler, debounced to 500 ms, active only
  between `start()` and `stop()`.
- [ ] **Unit tests:** mapping (missing title is skipped; subtitle variants; poster fallback; aspect mapping;
  non-preview channel ignored; non-browsable skipped).
- [ ] Build, test, commit `media: Watch Next and preview channel readers`.

## Task B4: Screensaver

**Owns:** `dream/*` (`DenDream.kt` plus new files), `res/layout/dream_*.xml`, `res/values/strings_dream.xml`,
`res/drawable/dream_*`, tests under `app/src/test/java/com/abisheik/den/dream/`.

**Uses:** spec section "Screensaver (`dream`)", the design system, Coil not required, `org.json` for parsing.

**Build:**
- [ ] **`DenDream`:** a `DreamService` with `isInteractive = false`, `isFullscreen = true`, `isScreenBright = true`.
  - Layout: two stacked `ImageView`s for crossfading. Bottom-left: date (28sp) above time (60sp,
    `sans-serif`, normal weight). Top-right: weather (28sp).
  - Pictures: every `.jpg/.jpeg/.png/.webp` in `getExternalFilesDir("screensaver")`, shuffled.
    - Decode on a background thread with `inSampleSize` to fit 1920x1080 and `Bitmap.Config.RGB_565`.
    - Only the current and next picture are in memory; recycle the old one after the crossfade.
    - Each picture shows for 20 s, with a 1.5 s crossfade and a slow zoom from 1.0 to 1.06 over its 20 s.
    - Each new picture moves the overlays (date/time and weather) to the opposite sides.
    - With no pictures, a black background with the overlays.
  - The clock updates on `ACTION_TIME_TICK` (registered while the dream is attached).
  - Stop every timer and coroutine in `onDetachedFromWindow` / `onDreamingStopped`.
- [ ] **`WeatherClient`:**
  - Use `HttpURLConnection` (no new dependency) with 10 s timeouts, on `Dispatchers.IO`, against
    `https://api.open-meteo.com/v1/forecast?latitude=13.08&longitude=80.27&current=temperature_2m,weather_code&timezone=auto`.
  - Parse `current.temperature_2m` and `current.weather_code` with org.json, in a pure `WeatherParser` that is
    unit-tested with a fixture string.
  - Fetch on dream start, then every 30 min while dreaming; never otherwise.
  - Cache the last result with its fetch time in SharedPreferences.
  - Show it as "30° <icon> Haze · Chennai"; hide it when there is no data or the data is over 3 hours old
    (`WeatherRules.isFresh(fetchedAt, now)`, unit-tested).
- [ ] **`WeatherCodes`:** a pure mapping of WMO codes to a short summary ("Clear", "Mainly clear",
  "Partly cloudy", "Overcast", "Fog", "Drizzle", "Rain", "Heavy rain", "Thunderstorm", …) and an icon drawable
  (`dream_ic_*` Material weather icons: sunny, partly cloudy, cloud, fog, rain, thunderstorm). Unit-test it for
  every code group.
- [ ] Build, test, commit `dream: Den screensaver with pictures, clock and weather`.

---

## Phase C (lead): merge and first install

1. Merge B1–B4 into `main` and resolve any conflicts. Run the full build and tests.
2. Write `install-den.sh` as the spec describes, with automatic switch-back if Den isn't in front after Home
   is pressed. Write the README (install, switch back, push the screensaver pictures).
3. Install, grant permissions (READ_TV_LISTINGS, ACCESS_FINE_LOCATION) and compile for speed.
   - Check: screenshots of Home, the panels and the grid; D-pad from every edge; `dumpsys meminfo` (< 80 MB);
     `am start -W` (< 1 s).
   - Run a provider probe: counts per package from Den's log.
4. Make Den Home, then do a reboot test. Keep `com.gathin.tvhome` installed as the fallback.

## Phase C results (lead, 2026-12-05)

- Merged B1–B4: 87 tests pass. Release APK ~600 KB.
- On the TV:
  - Home looks clean.
  - D-pad from every edge is correct.
  - Cold start is 995 ms; memory is 52.5 MB PSS after scrolling every row and opening the grid.
  - The Inputs panel lists HDMI 1–4 and Live TV, and switching works.
  - The Quick panel shows all 8 rows; Sleep timer, Bluetooth and Back return to Den.
  - The TV boots into Den when Den is Home.
- Fixed:
  - Blank tiles after a fast scroll (TileAdapter.onFailedToRecycleView).
  - Back from a settings page walked old Settings pages (`Shortcuts.settingsPage` adds CLEAR_TASK).
- **User requirement:** Den becomes Home only after every feature and every app has passed a full test, with
  the user's OK. Until then `com.gathin.tvhome` stays Home and Den is opened with `am start`.
- Provider probe, read by Den (counts only):
  - Watch Next: 43 rows (Nuvio 27, JioHotstar 10, Crunchyroll 3, Prime Video 3). **YouTube publishes none.**
  - Preview channels: 7 (Prime Video, JioHotstar, Crunchyroll, Nuvio, Stremio, VLC, TV Browser), with 9–27
    programmes each.

## Phase D global notes (on top of the global constraints)

- The user's foremost requirements: **everything looks clean, every feature is seamless, performance is the
  best, and nothing breaks.**
  - Test your logic with JVM tests.
  - Never drop focus.
  - Never block the main thread.
  - Never leak a Coil request or a coroutine.
- Shared additions in main (read-only for tasks):
  - `ui/TextPrompt.kt`: one text field in a panel.
  - `ui/menu/HomeMenus.kt`: a contract stub, owned and implemented by D2.
  - `ui/tiles/OpenApp.kt`: opens an app and records recents.
- `HomeActivity.kt` is edited by D1 (major) and D2 (small hooks only). D2 keeps its edits to clearly marked
  `// D2` blocks; the lead merges.

## Task D1: Hero, Continue watching and app rows

**Owns:**
- `ui/home/HomeActivity.kt` (data and hero wiring), `ui/home/RowsAdapter.kt` (new holders)
- new `ui/home/Hero.kt`, new `ui/posters/*` (PosterAdapter etc.), new `ui/home/OpenMedia.kt`
- `res/layout/home_hero.xml`, `home_poster*.xml`, `home_row_posters.xml`, `res/values/strings_media.xml`,
  `res/drawable/home_*`
- tests under `test/.../ui/posters/` and `test/.../ui/home/`

**Build:**
- [ ] **Data:**
  - Remove the `PROBE` lines in `HomeActivity.reload()`.
  - Load on IO in `reload()`: apps; store; `den.watchNext.load()`; `den.channels.channels()`; then
    `den.channels.programs(id)` **only for channels in `data.enabledChannels`**.
  - Build `ChannelPrograms` and submit `RowBuilder.build(apps, data, resume, channels)`.
  - `TvProviderWatcher(this) { reload() }`: start in `onStart`, stop in `onStop`.
- [ ] **Rows:**
  - `RowsAdapter` gets holders for `ResumeRow` and `ProgramsRow`, each a titled horizontal list using a new
    `PosterAdapter` (ListAdapter, stable keys = item key).
  - A `ProgramsRow` title is "<app label> · <channel name>", or just the app label when the name is blank.
- [ ] **Poster card:**
  - A 16:9 `den_poster_w` × `den_poster_h` card, or for programme posters with `aspect < 1`, height
    `den_poster_h` and width = height × aspect.
  - `den_card_bg` with the `den_tile_focus` ring, focus scale `FocusAnim.POSTER_SCALE`, and the title below the
    card fading in on focus (as tiles do).
  - Resume cards get a 3dp progress bar at the bottom (`den_progress` on `den_progress_track`).
  - The image loads with Coil (`imageLoader` from `DenApp`) **sized to the view** and RGB_565, with a ~150 ms
    crossfade. Dispose the request in `onViewRecycled`.
  - No image or a failed load: a coloured card with the app's small logo and the title (2 lines, ellipsized).
- [ ] **Hero** (`heroContainer`, `den_hero_h`):
  - Shows the focused Continue watching item:
    - the large image (`heroUri`, Coil, max 1280×720, RGB_565), with a left-to-right black gradient scrim over
      its left half;
    - the title (`Den.Text.Display`, 2 lines max);
    - the subtitle or "12 min left" (`Den.Text.Body`);
    - the app's small logo;
    - a non-focusable "▶ Resume" chip (OK on the card resumes).
  - Hero updates start 150 ms after focus settles; cancel the previous request.
  - When focus is on the Continue watching row or the top bar, the hero is expanded. When focus moves to rows
    below, it collapses to `den_hero_band_h`, keeping only the title, animated over `den_motion_move`.
  - With no Continue watching row, the hero is gone. **This differs from the spec:** banner art is too
    low-resolution for a hero.
  - Expanding and collapsing must keep the focused row in view and never move focus.
- [ ] **Glow:** a soft radial gradient behind the content (one GradientDrawable, no blur). Its colour is the
  Palette dominant colour of the focused poster's already-loaded small bitmap (computed off the main thread),
  animated over `den_motion_fade`, at about 35% alpha.
- [ ] **Open** (`OpenMedia`):
  - `Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME)` + `FLAG_ACTIVITY_NEW_TASK`.
  - If that throws or doesn't resolve, the publishing package's leanback launch intent.
  - Record recents through the store, as `OpenApp` does.
- [ ] **Hold OK:** on a resume card, `HomeMenus(this) { reload() }.forResume(item)`; on a programme card,
  `forProgram(row, item)`.
- [ ] **No permission:** when `READ_TV_LISTINGS` isn't granted (`checkSelfPermission`), the Continue watching
  row shows one card, "Allow TV listings", which opens Den's App info page.
- [ ] **Remote:**
  - D-pad rules and edge stops in the new rows are identical to the app rows. Reuse B1's navigation
    (`HomeNav`, the row/focus helpers) rather than writing a second system.
  - Up/Down between rows of different card widths lands on the closest card centre.
- [ ] **Unit tests:** row title rule, poster width for each aspect, the minutes-left text, intent fallback choice
  (pure helper), and the hero expand/collapse decision (pure helper).
- [ ] Build, test, commit `home: hero, Continue watching and app rows`.

## Task D2: Hold-OK menus, move mode and groups

**Owns:**
- `ui/menu/HomeMenus.kt` (implement it; keep the public signatures)
- new `ui/menu/*`, new `ui/home/MoveMode.kt`
- `ui/tiles/TileAdapter.kt` (move-mode look only)
- small `// D2` hooks in `ui/home/HomeActivity.kt`
- `res/values/strings_menu.xml`, `res/drawable/menu_*`
- tests under `test/.../ui/menu/`

**Uses:** `SidePanel`, `TextPrompt`, `Shortcuts.settingsPage`, `Store.update`, `StoreData` (`dock`, `pinned`,
`hidden`, `groups`, `enabledChannels`, `dismissed`).

**Build:**
- [ ] **`forApp(app, rowId, onMove)`:** a SidePanel titled with the app's label, with rows (each with its own
  white Material icon):
  - **Open**
  - **Move** (only in `RowBuilder.YOUR_APPS` and `group:*` rows)
  - **Pin to Your apps** / **Remove from Your apps** (pinned or dock apps; removing a dock app drops it from
    `dock`)
  - **Add to group** (a second panel: existing groups, plus "New group…" through `TextPrompt`)
  - **Remove from this group** (in `group:*` rows)
  - **Hide** (adds to `hidden`)
  - **App info** (`ACTION_APPLICATION_DETAILS_SETTINGS` + `package:` URI via `Shortcuts.settingsPage`)
  - **Uninstall** (only when `app.userInstalled`: `Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))`)

  Every store change goes through `store.update` on IO, then `onChanged()` on the main thread.
- [ ] **`forResume(item)`:** Open app (launch the package); Remove from Continue watching (puts
  `dismissed[item.key] = item.lastEngagementMs`).
- [ ] **`forProgram(row, item)`:** Open app; Hide this row (removes `row.channel.id` from `enabledChannels`).
- [ ] **Move mode** (`MoveMode` + TileAdapter look):
  - The chosen tile gets a distinct look: lifted, with a pulsing outline, or arrows on both sides, using design
    tokens.
  - Left/Right swap it with its neighbour live in the row (adapter move, no flicker; focus stays on the
    moving tile).
  - OK or Back ends move mode and saves the order:
    - in Your apps, the new order of the dock+pinned part is saved as `dock` = that order and `pinned` = empty
      (recents are not movable and stay after them);
    - in a group, the group's `packages`.
  - Up and Down are ignored while moving.
  - Home (`onNewIntent`) ends move mode and saves.
- [ ] **HomeActivity hooks** (`// D2` blocks only):
  - a `menus` field;
  - the `onAppLongPress` body (find the row id from the tile's row);
  - a move-mode check at the top of `dispatchKeyEvent` and in `onNewIntent`.
- [ ] **Unit tests (pure helpers):** the reorder result for Your apps and for groups; pin/unpin/remove-from-dock
  rules; add/remove group membership; creating a group with a duplicate name (reuse the existing group);
  dismiss and hide-row edits.
- [ ] Build, test, commit `menu: hold-OK menus, move mode and groups`.

## Task D3: Search and Launcher settings

**Owns:**
- `ui/search/*` (SearchActivity and helpers), new pure `search/SearchIndex.kt`
- `ui/settings/*` (LauncherSettingsActivity and helpers)
- `res/layout/search_*.xml`, `settings_*.xml`, `res/values/strings_search.xml`, `strings_settings.xml`,
  `res/drawable/search_*`, `settings_*`
- tests under `test/.../search/` and `test/.../ui/settings/`

**Uses:** `DenApp` (`apps`, `store`, `watchNext`, `channels`, `art`, `imageLoader`), `TileAdapter` (read-only),
`OpenApp`, `TextPrompt`, `SidePanel`, `RowBuilder.grid`.

**Build:**
- [ ] **Search:**
  - Layout: a query field at the top (`Den.Text.Display`-sized typed text, placeholder "Search your TV"), with the
    on-screen keyboard shown. Results update as you type, debounced 150 ms, computed off the main thread.
  - Result rows:
    - **Apps:** label matches, using TileAdapter tiles.
    - **Continue watching:** title matches.
    - **From your apps:** programme titles from **all** preview channels.
    - Media results use your own simple poster cards: Coil sized to the view, the title below. D1's
      PosterAdapter isn't available to you.
  - Matching (`SearchIndex`, pure): case- and accent-insensitive; whole-word prefix matches rank before
    substring matches; at most 20 per row.
  - Data loads once when Search opens; local only, no network search.
  - D-pad: Down from the field into the results, Up from the first result row back to the field.
  - OK opens an app (via `OpenApp`) or a media item (its intent URI, falling back to the app). Back closes Search.
- [ ] **Launcher settings:** a full-screen, D-pad-friendly list with section headers, in Den's look:
  - **App rows:** one toggle row per preview channel, "<app label> · <channel name>", on/off from
    `enabledChannels`. Changes are saved immediately.
  - **Groups:** each group with rename (`TextPrompt`), delete, and remove-an-app (a SidePanel of its apps).
  - **Hidden apps:** each hidden app with Unhide.
  - **Greeting name:** `TextPrompt`; blank shows the greeting without a name.
  - **About:** Den version, and the command to switch back to the previous launcher.
  - Store writes go through `store.update` on IO. Den's Home reloads in its own `onStart`, so nothing else is
    needed.
- [ ] **Unit tests:** `SearchIndex` ranking and normalisation; the channel toggle edit; the group rename/delete
  edits.
- [ ] Build, test, commit `search: search screen; settings: launcher settings`.

## Phase E (lead): merge D, full acceptance test, then the switch-over

Run a written checklist on the TV before Den becomes Home:
- every screen (screenshots);
- D-pad from every edge on every row type;
- **every installed app** opened from Den, then returning to Den;
- Continue watching resumes the right episode (Nuvio, JioHotstar, Crunchyroll, Prime Video);
- app rows open their items;
- panels and menus; move mode; groups; search; settings;
- memory (< 80 MB) and cold start (< 1 s);
- screensaver: push the pictures, select DenDream, run it;
- the user checks with the real remote: volume ramp, mic, Input, Netflix, Back, Home.

Then show the user and switch Home only with their OK.
