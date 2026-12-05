package com.abisheik.den.ui.home

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.FocusRules
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.store.StoreData
import com.abisheik.den.ui.apps.AllAppsActivity
import com.abisheik.den.ui.menu.HomeMenus
import com.abisheik.den.ui.tiles.OpenApp
import com.abisheik.den.ui.tiles.TileCallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Den's Home: the top bar above rows of app tiles. Every D-pad move is decided by [HomeNav] (no system focus search),
 * so focus stops at row ends, keeps its column between rows and never jumps. Data reloads in [onStart] and on package
 * changes; rows diff in place, so a refresh neither flickers nor moves focus.
 */
class HomeActivity : Activity(), TileCallbacks {
    private val scope = MainScope()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var den: DenApp
    private lateinit var topBar: TopBar
    private lateinit var pillBar: ViewGroup
    private lateinit var rows: RecyclerView
    private lateinit var rowsAdapter: RowsAdapter

    private var loadJob: Job? = null
    private var firstFocusDone = false
    private var receiverOn = false

    /** The tile focus was last on: Down from the bar returns here, and a refresh that drops it restores near it. */
    private data class TileRef(val rowId: String, val column: Int, val itemId: Long)
    private var lastTile: TileRef? = null

    private class TileHit(val row: Int, val tiles: RecyclerView, val view: View, val column: Int)

    // D2: hold-OK menus and move mode.
    private val menus by lazy { HomeMenus(this) { reload() } }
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
        rowsAdapter = RowsAdapter(den.art, scope, this)
        rows.layoutManager = RowsLayoutManager(this)
        rows.itemAnimator = null
        rows.setHasFixedSize(true)
        rows.adapter = rowsAdapter
        rows.viewTreeObserver.addOnGlobalFocusChangeListener { _, now -> onFocusMoved(now) }
    }

    override fun onStart() {
        super.onStart()
        topBar.start()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
        receiverOn = true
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
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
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

    private fun reload() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val (apps, data) = withContext(Dispatchers.IO) {
                val apps = runCatching { den.apps.load() }.getOrDefault(emptyList<AppEntry>())
                val data = runCatching { den.store.load() }.getOrDefault(StoreData())
                // PROBE (temporary, removed when D1 wires these rows): the readers log counts per package only.
                runCatching { den.watchNext.load() }
                runCatching { den.channels.channels().forEach { den.channels.programs(it.id) } }
                apps to data
            }
            topBar.setName(data.greetingName)
            rowsAdapter.submitList(RowBuilder.build(apps, data)) { onRowsCommitted() }
        }
    }

    private fun onRowsCommitted() {
        if (!firstFocusDone) {
            firstFocusDone = true
            rows.post { goToTop() }
        } else {
            // Posted: runs after the layout that applies the change, once RecyclerView has recovered what it can.
            rows.post(ensureFocusRunnable)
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

    // ---- Remote ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (moveMode.onKey(event)) return true // D2: a moving tile owns Left/Right/Up/Down/OK/Back.
        when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                // Home never closes: Back goes to the first tile of the first row.
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) goToTop()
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
        const val RELOAD_DEBOUNCE_MS = 300L
        const val MAX_RETRIES = 3
    }
}
