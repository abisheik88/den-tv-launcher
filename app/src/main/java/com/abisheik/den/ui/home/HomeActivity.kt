package com.abisheik.den.ui.home

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.imageLoader
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.ChannelPrograms
import com.abisheik.den.home.FocusRules
import com.abisheik.den.home.HomeRow
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.home.ResumeRow
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.media.TvProviderWatcher
import com.abisheik.den.store.StoreData
import com.abisheik.den.system.Shortcuts
import com.abisheik.den.ui.apps.AllAppsActivity
import com.abisheik.den.ui.menu.HomeMenus
import com.abisheik.den.ui.posters.AppLogos
import com.abisheik.den.ui.posters.Poster
import com.abisheik.den.ui.tiles.TileAdapter
import com.abisheik.den.ui.FocusAnim
import android.widget.TextView
import com.abisheik.den.ui.posters.PosterAdapter
import com.abisheik.den.ui.posters.PosterCallbacks
import com.abisheik.den.ui.posters.PosterRules
import com.abisheik.den.ui.tiles.OpenApp
import com.abisheik.den.ui.tiles.TileCallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Den's Home: the top bar, the hero, then Continue watching, app tiles and app rows. Every D-pad move is decided by
 * [HomeNav] (no system focus search), so focus stops at row ends, keeps its column between rows and never jumps. Data
 * reloads in [onStart], on package changes and when apps write to the TV provider; rows diff in place, so a refresh
 * neither flickers nor moves focus.
 */
class HomeActivity : Activity(), TileCallbacks, PosterCallbacks {
    private val scope = MainScope()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var den: DenApp
    private lateinit var topBar: TopBar
    private lateinit var pillBar: ViewGroup
    private lateinit var rows: RecyclerView
    private lateinit var rowsAdapter: RowsAdapter
    private lateinit var hero: Hero
    private lateinit var glow: HeroGlow
    private lateinit var providerWatcher: TvProviderWatcher
    private var lastData: StoreData? = null

    /** Installed apps by package, from the last load. */
    private var appsByPkg: Map<String, AppEntry> = emptyMap()
    /** The last loaded app list, reused by TV provider refreshes; null after a package change. */
    private var appsCache: List<AppEntry>? = null

    private var loadJob: Job? = null
    private var firstFocusDone = false
    private var receiverOn = false

    /** The tile focus was last on: Down from the bar returns here, and a refresh that drops it restores near it. */
    private data class TileRef(val rowId: String, val column: Int, val itemId: Long)
    private var lastTile: TileRef? = null

    private class TileHit(val row: Int, val tiles: RecyclerView, val view: View, val column: Int)

    // D2: hold-OK menus and move mode.
    // A menu change can remove the focused tile (Hide, Remove from Your apps, ...): land on its neighbour instead
    // of wherever Android drops focus.
    private val menus by lazy { HomeMenus(this) { restoreOnCommit = lastTile; reload() } }
    private var restoreOnCommit: TileRef? = null
    private val moveMode by lazy { MoveMode(scope, den.store) { reload() } }
    // D2 end

    private val reloadRunnable = Runnable { reload() }
    private val ensureFocusRunnable = Runnable { ensureFocus() }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            intent.data?.schemeSpecificPart?.let { den.art.invalidate(it) }
            main.removeCallbacks(reloadRunnable)
            main.postDelayed(reloadRunnable, RELOAD_DEBOUNCE_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        den = application as DenApp
        topBar = TopBar(this, findViewById(R.id.topBar))
        pillBar = findViewById(R.id.pills)
        // The bar takes focus only when Up moves there on purpose, so nothing (first focus, a removed tile) lands
        // on a pill by accident.
        setBarFocusable(false)

        rows = findViewById(R.id.rows)
        val logos = AppLogos(den.art, scope) { appsByPkg[it] }
        rowsAdapter = RowsAdapter(den.art, den.artLarge, scope, this, logos, den.imageLoader, this)
        rows.layoutManager = RowsLayoutManager(this)
        rows.itemAnimator = null
        rows.setHasFixedSize(true)
        rows.adapter = rowsAdapter
        rows.viewTreeObserver.addOnGlobalFocusChangeListener { _, now -> onFocusMoved(now) }

        val heroContainer = findViewById<FrameLayout>(R.id.heroContainer)
        hero = Hero(heroContainer, rows.parent as View, den.imageLoader, logos)
        // The glow replaces the root's flat black (the window behind it is black too).
        glow = HeroGlow(heroContainer.parent as View, scope)
        // Provider changes matter only when Home shows something from the provider.
        providerWatcher = TvProviderWatcher(this) {
            val d = lastData
            if (d == null || d.showContinueWatching || d.enabledChannels.isNotEmpty()) reload(refreshApps = false)
        }
    }

    override fun onStart() {
        super.onStart()
        backPress.reset()
        topBar.start()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
        receiverOn = true
        providerWatcher.start()
        hero.start()
        rowsAdapter.resumeImages()
        reload()
    }

    override fun onStop() {
        super.onStop()
        moveMode.finish(notify = false) // D2: leaving Home drops a moving tile and saves; onStart reloads.
        topBar.stop()
        if (receiverOn) {
            runCatching { unregisterReceiver(packageReceiver) }
            receiverOn = false
        }
        main.removeCallbacks(reloadRunnable)
        loadJob?.cancel()
        // Nothing runs while another app is in front: no provider observer, timers or image loads.
        providerWatcher.stop()
        hero.stop()
        glow.stop()
        rowsAdapter.pauseImages()
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        hero.destroy()
        scope.cancel()
    }

    /** The Home key while Den is Home: back to the top, focus on the first tile. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        moveMode.finish() // D2: Home drops a moving tile and saves the order, then goes to the top.
        if (firstFocusDone) goToTop()
    }

    // ---- Data ----

    /** Everything Home shows, loaded together off the main thread. */
    private class HomeData(
        val apps: List<AppEntry>,
        val data: StoreData,
        val resume: List<ResumeItem>,
        val channels: List<ChannelPrograms>,
        val listingsAllowed: Boolean,
    )

    /**
     * Reloads everything Home shows. [refreshApps] = false (a TV provider change) reuses the app list of the last load,
     * when there is one: apps only change with a package broadcast, which reloads them.
     */
    private fun reload(refreshApps: Boolean = true) {
        loadJob?.cancel()
        if (refreshApps) appsCache = null
        val cached = appsCache
        loadJob = scope.launch {
            val home = withContext(Dispatchers.IO) { loadHome(cached) }
            appsCache = home.apps
            lastData = home.data
            topBar.setName(home.data.greetingName)
            appsByPkg = home.apps.associateBy { it.packageName }
            rowsAdapter.apps = appsByPkg
            val list = RowBuilder.build(home.apps, home.data, home.resume, home.channels)
            // The "Allow TV listings" card stands in for Continue watching, so only while that is on.
            val granted = home.listingsAllowed || !home.data.showContinueWatching
            rowsAdapter.submitList(PosterRules.withListingsPrompt(list, granted)) { onRowsCommitted() }
        }
    }

    /**
     * Apps, the store, Continue watching and the enabled app rows, with the provider queries in parallel. Programmes
     * are read only for the channels the user enabled. The readers never throw; a failure gives an empty row.
     */
    private suspend fun loadHome(cachedApps: List<AppEntry>?): HomeData = coroutineScope {
        val apps = async { cachedApps ?: runCatching { den.apps.load() }.getOrDefault(emptyList()) }
        val data = runCatching { den.store.load() }.getOrDefault(StoreData())
        val allowed = checkSelfPermission(READ_TV_LISTINGS) == PackageManager.PERMISSION_GRANTED
        val resume = async {
            // Not read at all while Continue watching is off.
            if (allowed && data.showContinueWatching) runCatching { den.watchNext.load() }.getOrDefault(emptyList())
            else emptyList<ResumeItem>()
        }
        val channels = if (allowed && data.enabledChannels.isNotEmpty()) {
            runCatching { den.channels.channels() }.getOrDefault(emptyList())
                .filter { it.id in data.enabledChannels }
                .map { channel ->
                    async {
                        ChannelPrograms(channel, runCatching { den.channels.programs(channel.id) }.getOrDefault(emptyList()))
                    }
                }
                .awaitAll()
        } else {
            emptyList()
        }
        HomeData(apps.await(), data, resume.await(), channels, allowed)
    }

    private fun onRowsCommitted() {
        if (!firstFocusDone) {
            firstFocusDone = true
            // The hero appears with the first rows, in the same frame (no jump once they are on screen).
            bindHero(animate = false)
            rows.post { goToTop() }
        } else {
            // Posted: runs after the layout that applies the change, once RecyclerView has recovered what it can.
            val restore = restoreOnCommit
            restoreOnCommit = null
            if (restore != null) rows.post { restoreNear(restore) } else rows.post(ensureFocusRunnable)
            rows.removeCallbacks(bindHeroRunnable)
            rows.post(bindHeroRunnable)
        }
    }

    // ---- Tiles ----

    override fun onApp(app: AppEntry) = OpenApp.open(this, scope, app)

    override fun onAppLongPress(app: AppEntry, view: View) {
        // D2: the hold-OK menu for the tile's row; its Move starts move mode on that tile.
        if (moveMode.active) return
        val rowId = tileOf(view)?.let { rowsAdapter.currentList.getOrNull(it.row)?.id } ?: return
        menus.forApp(app, rowId) {
            // Found again by row id: a refresh while the menu was open may have rebound the row.
            val row = rowsAdapter.positionOf(rowId)
            val tiles = (rows.findViewHolderForAdapterPosition(row) as? RowsAdapter.RowHolder)?.tiles
            if (tiles != null) moveMode.start(tiles, rowId, app.packageName)
        }
        // D2 end
    }

    override fun onAllApps() {
        startActivity(Intent(this, AllAppsActivity::class.java))
    }

    // ---- Posters (Continue watching, app rows) ----

    override fun onPoster(row: HomeRow, poster: Poster) {
        when (poster) {
            is Poster.Resume -> OpenMedia.open(this, scope, poster.item.packageName, poster.item.intentUri)
            is Poster.Program -> OpenMedia.open(this, scope, poster.item.packageName, poster.item.intentUri)
            Poster.AllowListings -> Shortcuts.settingsPage(
                this,
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
    }

    override fun onPosterLongPress(row: HomeRow, poster: Poster, view: View) {
        when (poster) {
            is Poster.Resume -> menus.forResume(poster.item)
            is Poster.Program -> (row as? ProgramsRow)?.let { menus.forProgram(it, poster.item) }
            Poster.AllowListings -> Unit
        }
    }

    override fun onPosterArt(holder: PosterAdapter.Holder) {
        if (holder.itemView.isFocused) glow.follow(holder.glowKey, holder.art, holder.fallbackColor)
    }

    // ---- Hero and glow ----

    private val bindHeroRunnable = Runnable { bindHero(animate = true) }

    /** After the rows changed: the hero follows the Continue watching row (gone without one). */
    private fun bindHero(animate: Boolean) {
        val resume = (rowsAdapter.currentList.firstOrNull() as? ResumeRow)?.items.orEmpty()
        val focused = (posterOf(tileOf(currentFocus)) as? Poster.Resume)?.item?.key
        hero.bind(resume, focused, animate)
        hero.setExpanded(HeroRules.expanded(heroFocus(currentFocus), hero.expanded), animate)
    }

    /** Tints the glow from [pkg]'s banner. Right after Home opens the banner may still be drawing: try again shortly. */
    private fun followAppGlow(pkg: String, attempt: Int) {
        val art = (den.artLarge.cached(pkg) ?: den.art.cached(pkg))?.bitmap
        glow.follow("app:$pkg", art, null)
        if (art == null && attempt < GLOW_TRIES) {
            rows.postDelayed({
                val focusedApp = tileOf(currentFocus)?.let { (it.tiles.adapter as? TileAdapter)?.appAt(it.column) }
                if (focusedApp?.packageName == pkg) followAppGlow(pkg, attempt + 1)
            }, GLOW_WAIT_MS)
        }
    }



    /** Focus moved: expand or collapse the hero, show the focused item in it, and tint the glow. */
    private fun onHeroFocus(now: View?, hit: TileHit?) {
        hero.setExpanded(HeroRules.expanded(heroFocus(now, hit), hero.expanded), animate = true)
        if (hit == null) return // The bar or nowhere: hero and glow stay as they are.
        // An app tile: its banner's colour as the glow, like the old launcher (its name shows under the tile).
        (hit.tiles.adapter as? TileAdapter)?.let { tiles ->
            val app = tiles.appAt(hit.column)
            if (app == null) glow.clear() else followAppGlow(app.packageName, 0)
            return
        }
        val holder = hit.tiles.getChildViewHolder(hit.view) as? PosterAdapter.Holder
        val poster = holder?.poster
        if (poster is Poster.Resume) hero.focusOn(poster.item)
        if (holder != null && poster != null) {
            glow.follow(holder.glowKey, holder.art, holder.fallbackColor)
        } else {
            glow.clear() // An app tile: no picture to glow with.
        }
    }

    private fun heroFocus(view: View?, hit: TileHit? = tileOf(view)): HeroRules.Focus = when {
        hit != null ->
            if (rowsAdapter.currentList.getOrNull(hit.row) is ResumeRow) HeroRules.Focus.RESUME_ROW
            else HeroRules.Focus.OTHER_ROW
        view != null && view in topBar.pills -> HeroRules.Focus.BAR
        else -> HeroRules.Focus.NONE
    }

    private fun posterOf(hit: TileHit?): Poster? =
        hit?.let { (it.tiles.getChildViewHolder(it.view) as? PosterAdapter.Holder)?.poster }

    // ---- Remote ----

    private val backPress = com.abisheik.den.system.KeyPress(KeyEvent.KEYCODE_BACK)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (moveMode.onKey(event)) return true // D2: a moving tile owns Left/Right/Up/Down/OK/Back.
        // The remote's gear button opens the TV's Settings.
        if (com.abisheik.den.system.RemoteKeys.isSettingsKey(event.keyCode, event.scanCode)) {
            if (event.action == KeyEvent.ACTION_UP) com.abisheik.den.system.Shortcuts.settings(this)
            return true
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                // Home never closes. Like Google TV: Back goes to the first tile of the first row; Back again there
                // starts the screensaver (the TV's own power settings then turn it off after its idle time).
                // Only a Back pressed here counts: leaving another app with Back must not start the screensaver.
                if (backPress.onKey(event.keyCode, event.action, event.repeatCount, event.isCanceled)) {
                    if (atFirstTile()) startScreensaver() else goToTop()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> if (onDpad(event, HomeNav.Dir.LEFT)) return true
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (onDpad(event, HomeNav.Dir.RIGHT)) return true
            KeyEvent.KEYCODE_DPAD_UP -> if (onDpad(event, HomeNav.Dir.UP)) return true
            KeyEvent.KEYCODE_DPAD_DOWN -> if (onDpad(event, HomeNav.Dir.DOWN)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** True when the key is handled here. */
    private fun onDpad(event: KeyEvent, dir: HomeNav.Dir): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (!firstFocusDone) return true
        val focused = currentFocus
        val pills = topBar.pills
        val pill = pills.indexOf(focused)
        val hit = tileOf(focused)
        val focus = when {
            pill >= 0 -> HomeNav.Focus.Bar(pill, pills.size)
            hit != null -> {
                val counts = rowsAdapter.tileCounts().toMutableList()
                hit.tiles.adapter?.let { counts[hit.row] = it.itemCount }
                HomeNav.Focus.Tile(hit.row, hit.column, counts)
            }
            focused == null || focused is RecyclerView || rows.findContainingItemView(focused) != null -> {
                // Focus is nowhere useful (e.g. on a list itself mid-refresh): put it back on a tile.
                restoreLastTile()
                return true
            }
            else -> return false // A view another part of Home owns: let it handle the key.
        }
        when (val target = HomeNav.move(focus, dir)) {
            HomeNav.Target.Stay -> Unit
            is HomeNav.Target.Pill -> pills[target.index].requestFocus()
            HomeNav.Target.NearestPill -> {
                val x = centreX(hit ?: return true)
                val best = FocusRules.closest(pills.map { screenCentreX(it) }, x)
                if (best >= 0) {
                    setBarFocusable(true)
                    pills[best].requestFocus()
                }
            }
            HomeNav.Target.LastTile -> restoreLastTile()
            is HomeNav.Target.Column -> focusColumn(hit ?: return true, target.column)
            is HomeNav.Target.Row -> focusNearestIn(target.row, centreX(hit ?: return true), 0)
        }
        return true
    }

    /** Back and Home: scroll to the top and focus the first tile of the first row. */
    private fun goToTop() {
        val first = HomeNav.firstRow(rowsAdapter.tileCounts()) ?: return
        focusTile(first, 0, RecyclerView.NO_ID, 0)
    }

    private fun focusColumn(hit: TileHit, column: Int) {
        val target = hit.tiles.findViewHolderForAdapterPosition(column)?.itemView
        if (target != null) {
            target.requestFocus()
            return
        }
        // Not laid out (only when keys outrun layout): bring it in, then focus it.
        hit.tiles.scrollToPosition(column)
        hit.tiles.post { hit.tiles.findViewHolderForAdapterPosition(column)?.itemView?.requestFocus() }
    }

    /** Up/Down: the tile of [row] whose on-screen centre is closest to [x]. Retries while the row lays out. */
    private fun focusNearestIn(row: Int, x: Int, attempt: Int) {
        val holder = rows.findViewHolderForAdapterPosition(row) as? RowsAdapter.RowHolder
        val tiles = holder?.tiles
        val views = tiles?.let { laidOutTiles(it) }.orEmpty()
        if (views.isEmpty()) {
            if (attempt >= MAX_RETRIES) return
            if (holder == null) rows.scrollToPosition(row)
            rows.post { focusNearestIn(row, x, attempt + 1) }
            return
        }
        val best = FocusRules.closest(views.map { screenCentreX(it, tiles!!) }, x)
        views[best].requestFocus()
    }

    /** Focuses tile [itemId] of [row], else its tile at [column] (clamped). Retries while the row lays out. */
    private fun focusTile(row: Int, column: Int, itemId: Long, attempt: Int) {
        val retry = {
            if (attempt < MAX_RETRIES) rows.post { focusTile(row, column, itemId, attempt + 1) }
        }
        val holder = rows.findViewHolderForAdapterPosition(row) as? RowsAdapter.RowHolder
        if (holder == null) {
            rows.scrollToPosition(row)
            retry()
            return
        }
        val tiles = holder.tiles ?: return
        val count = tiles.adapter?.itemCount ?: 0
        if (count == 0) {
            retry()
            return
        }
        val byId = if (itemId != RecyclerView.NO_ID) tiles.findViewHolderForItemId(itemId) else null
        val col = column.coerceIn(0, count - 1)
        val target = byId ?: tiles.findViewHolderForAdapterPosition(col)
        if (target == null) {
            tiles.scrollToPosition(col)
            retry()
            return
        }
        target.itemView.requestFocus()
    }

    /** After a menu change: the same row and column, or the nearest tile left in that row. */
    private fun restoreNear(ref: TileRef, attempt: Int = 0) {
        val row = rowsAdapter.positionOf(ref.rowId)
        // The row's own list diffs after the rows list commits: wait until the removed tile is really gone, or focus
        // would land on it and Android would move it again when it goes.
        val tiles = (rows.findViewHolderForAdapterPosition(row) as? RowsAdapter.RowHolder)?.tiles
        if (row >= 0 && tiles?.findViewHolderForItemId(ref.itemId) != null && attempt < RESTORE_TRIES) {
            rows.postDelayed({ restoreNear(ref, attempt + 1) }, RESTORE_WAIT_MS)
            return
        }
        val count = if (row >= 0) rowsAdapter.tileCounts()[row] else 0
        if (row >= 0 && count > 0) focusTile(row, ref.column.coerceAtMost(count - 1), ref.itemId, 0) else restoreLastTile()
    }

    /** Focus is on the first tile of the first row (where Back takes you). */
    private fun atFirstTile(): Boolean {
        val hit = tileOf(currentFocus) ?: return false
        return hit.row == 0 && hit.column == 0
    }

    /** Starts the TV's screensaver now, as Google TV's home does on a second Back. */
    private fun startScreensaver() {
        if (!Shortcuts.startScreensaver(this)) goToTop()
    }

    private fun restoreLastTile() {
        val counts = rowsAdapter.tileCounts()
        val ref = lastTile
        val row = ref?.let { rowsAdapter.positionOf(it.rowId) } ?: -1
        if (ref != null && row >= 0 && counts[row] > 0) {
            focusTile(row, ref.column, ref.itemId, 0)
        } else {
            goToTop()
        }
    }

    // ---- Focus bookkeeping ----

    private fun onFocusMoved(now: View?) {
        val hit = tileOf(now)
        onHeroFocus(now, hit)
        if (hit != null) {
            rowsAdapter.currentList.getOrNull(hit.row)?.let {
                lastTile = TileRef(it.id, hit.column, hit.tiles.getChildItemId(hit.view))
            }
            setBarFocusable(false)
            alignRow(hit.row)
            return
        }
        if (firstFocusDone && (now == null || now is RecyclerView)) {
            rows.removeCallbacks(ensureFocusRunnable)
            rows.post(ensureFocusRunnable)
        }
    }

    /** After a refresh: if focus fell off the tiles and the bar, put it back where it was. */
    private fun ensureFocus() {
        if (!firstFocusDone) return
        val f = currentFocus
        if (f != null && (f in topBar.pills || tileOf(f) != null)) return
        if (f != null && f !is RecyclerView && rows.findContainingItemView(f) == null) return
        restoreLastTile()
    }

    /** The focused row's top sits at the top of the rows list. */
    private fun alignRow(row: Int) {
        val view = rows.layoutManager?.findViewByPosition(row) ?: return
        val dy = view.top - rows.paddingTop
        if (dy != 0) rows.smoothScrollBy(0, dy)
    }

    private fun setBarFocusable(focusable: Boolean) {
        pillBar.descendantFocusability =
            if (focusable) ViewGroup.FOCUS_AFTER_DESCENDANTS else ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }

    private fun tileOf(view: View?): TileHit? {
        if (view == null) return null
        val rowView = rows.findContainingItemView(view) ?: return null
        val holder = rows.getChildViewHolder(rowView) as? RowsAdapter.RowHolder ?: return null
        val row = holder.bindingAdapterPosition
        if (row == RecyclerView.NO_POSITION) return null
        val tiles = holder.tiles ?: return null
        val tile = tiles.findContainingItemView(view) ?: return null
        val column = tiles.getChildAdapterPosition(tile)
        if (column == RecyclerView.NO_POSITION) return null
        return TileHit(row, tiles, tile, column)
    }

    private fun laidOutTiles(tiles: RecyclerView): List<View> =
        (0 until tiles.childCount).map { tiles.getChildAt(it) }
            .filter { tiles.getChildAdapterPosition(it) != RecyclerView.NO_POSITION }

    private val location = IntArray(2)

    private fun centreX(hit: TileHit): Int = screenCentreX(hit.view, hit.tiles)

    /** A tile's centre on screen, from its layout position (not its focus scale). */
    private fun screenCentreX(tile: View, list: RecyclerView): Int {
        list.getLocationOnScreen(location)
        return location[0] + tile.left + tile.width / 2
    }

    private fun screenCentreX(view: View): Int {
        view.getLocationOnScreen(location)
        return location[0] + view.width / 2
    }

    /**
     * Rows scroll only as [alignRow] says (never by RecyclerView's own focus scrolling), and half a screen of rows
     * beyond each edge stays laid out so Up/Down find their target at once.
     */
    private class RowsLayoutManager(context: Context) : LinearLayoutManager(context) {
        override fun requestChildRectangleOnScreen(
            parent: RecyclerView,
            child: View,
            rect: Rect,
            immediate: Boolean,
            focusedChildVisible: Boolean,
        ): Boolean = false

        override fun calculateExtraLayoutSpace(state: RecyclerView.State, extraLayoutSpace: IntArray) {
            val extra = height / 2
            extraLayoutSpace[0] = extra
            extraLayoutSpace[1] = extra
        }
    }

    private companion object {
        const val GLOW_TRIES = 6
        const val GLOW_WAIT_MS = 120L
        const val RESTORE_TRIES = 8
        const val RESTORE_WAIT_MS = 40L
        const val RELOAD_DEBOUNCE_MS = 300L
        const val MAX_RETRIES = 3
        /** Not in the public SDK constants; granted at install with pm grant. */
        const val READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
    }
}
