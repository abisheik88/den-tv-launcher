package com.abisheik.den.ui.apps

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.ui.menu.HomeMenus
import com.abisheik.den.store.StoreData
import com.abisheik.den.ui.home.HomeNav
import com.abisheik.den.ui.tiles.OpenApp
import com.abisheik.den.ui.tiles.Tile
import com.abisheik.den.ui.tiles.TileAdapter
import com.abisheik.den.ui.tiles.TileCallbacks
import com.abisheik.den.ui.tiles.TileGaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every visible app in a 6-column grid of the Home tiles. Focus starts on the first tile; Back closes it. */
class AllAppsActivity : Activity(), TileCallbacks {
    private val scope = MainScope()
    private lateinit var den: DenApp
    private lateinit var grid: RecyclerView
    private lateinit var adapter: TileAdapter
    private var loadJob: Job? = null
    private var firstFocusDone = false
    private var lastIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_all_apps)
        den = application as DenApp
        grid = findViewById(R.id.grid)
        adapter = TileAdapter(den.art, scope, this)

        val res = resources
        val gap = res.getDimensionPixelSize(R.dimen.den_tile_gap)
        val edge = res.getDimensionPixelSize(R.dimen.den_edge)
        // Every cell carries a trailing gap, so the right padding is one gap short of the edge: the last column's
        // tiles then end on the same margin the first column starts on.
        grid.setPaddingRelative(edge, grid.paddingTop, (edge - gap).coerceAtLeast(0), grid.paddingBottom)
        grid.layoutManager = GridLayout(this, COLUMNS)
        grid.itemAnimator = null
        grid.setHasFixedSize(true)
        grid.addItemDecoration(TileGaps(gap, rowGap = gap, grid = true))
        grid.adapter = adapter
        grid.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            val index = indexOf(now)
            if (index != RecyclerView.NO_POSITION) lastIndex = index
            else if (firstFocusDone && (now == null || now is RecyclerView)) grid.post { ensureFocus() }
        }
    }

    override fun onStart() {
        super.onStart()
        reload()
    }

    /** Loads the grid; after a menu change (Hide, ...) focus stays at the same place via [ensureFocus]. */
    private fun reload() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val tiles = withContext(Dispatchers.IO) {
                val apps = runCatching { den.apps.load() }.getOrDefault(emptyList())
                val data = runCatching { den.store.load() }.getOrDefault(StoreData())
                RowBuilder.grid(apps, data).map { Tile.App(it) }
            }
            adapter.submitList(tiles) {
                if (!firstFocusDone) {
                    firstFocusDone = true
                    grid.post { focusIndex(0, 0) }
                } else {
                    grid.post { ensureFocus() }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        loadJob?.cancel()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onApp(app: AppEntry) = OpenApp.open(this, scope, app)

    /** The same hold-OK menu as on Home (no Move: the grid is alphabetical). */
    private val menus by lazy { HomeMenus(this) { reload() } }

    override fun onAppLongPress(app: AppEntry, view: View) = menus.forApp(app, RowBuilder.ALL_APPS) {}

    override fun onAllApps() = Unit

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The remote's gear button opens the TV's Settings.
        if (com.abisheik.den.system.RemoteKeys.isSettingsKey(event.keyCode, event.scanCode)) {
            if (event.action == KeyEvent.ACTION_UP) com.abisheik.den.system.Shortcuts.settings(this)
            return true
        }
        val dir = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> HomeNav.Dir.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> HomeNav.Dir.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> HomeNav.Dir.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> HomeNav.Dir.DOWN
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val index = indexOf(currentFocus)
        if (index == RecyclerView.NO_POSITION) {
            ensureFocus()
            return true
        }
        HomeNav.grid(index, adapter.itemCount, COLUMNS, dir)?.let { focusIndex(it, 0) }
        return true
    }

    private fun indexOf(view: View?): Int {
        val tile = view?.let { grid.findContainingItemView(it) } ?: return RecyclerView.NO_POSITION
        return grid.getChildAdapterPosition(tile)
    }

    private fun ensureFocus() {
        if (indexOf(currentFocus) != RecyclerView.NO_POSITION || adapter.itemCount == 0) return
        focusIndex(lastIndex.coerceIn(0, adapter.itemCount - 1), 0)
    }

    /** Focuses tile [index], scrolling it in first when it isn't laid out. */
    private fun focusIndex(index: Int, attempt: Int) {
        val view = grid.findViewHolderForAdapterPosition(index)?.itemView
        if (view != null) {
            view.requestFocus()
            return
        }
        if (attempt >= MAX_RETRIES) return
        grid.scrollToPosition(index)
        grid.post { focusIndex(index, attempt + 1) }
    }

    /** Keeps one row beyond each edge laid out, so Up/Down land at once. */
    private class GridLayout(context: Context, columns: Int) : GridLayoutManager(context, columns) {
        override fun calculateExtraLayoutSpace(state: RecyclerView.State, extraLayoutSpace: IntArray) {
            val extra = height / 4
            extraLayoutSpace[0] = extra
            extraLayoutSpace[1] = extra
        }
    }

    private companion object {
        const val COLUMNS = 6
        const val MAX_RETRIES = 3
    }
}
