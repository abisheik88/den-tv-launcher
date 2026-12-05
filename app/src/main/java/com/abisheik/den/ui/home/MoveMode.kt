package com.abisheik.den.ui.home

import android.view.KeyEvent
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.R
import com.abisheik.den.store.Store
import com.abisheik.den.ui.menu.MenuEdits
import com.abisheik.den.ui.tiles.Tile
import com.abisheik.den.ui.tiles.TileAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * Move mode on Home (hold OK, Move): the chosen tile lifts, and Left/Right swap it with its neighbour, live in its
 * row. Up/Down do nothing; OK, Back, Home (or Home going away) drop it and save the order on IO.
 *
 * Focus never leaves the moving tile: a swap is an adapter move of the same view holder. The row keeps its scroll
 * position across each swap (RecyclerView would otherwise anchor on the focused tile and slide the row under it), and
 * scrolls, as a normal focus move does, only when the tile reaches an edge.
 */
class MoveMode(
    private val scope: CoroutineScope,
    private val store: Store,
    private val onSaved: () -> Unit,
) {
    private var list: RecyclerView? = null
    private var adapter: TileAdapter? = null
    private var rowId = ""
    private var key = ""
    /** The row's tiles in their current order; the first [movable] are the ones that move. */
    private var tiles = ArrayList<Tile>()
    private var movable = 0
    private var initial: List<String> = emptyList()
    /** False until the store says which tiles move; keys are swallowed meanwhile. */
    private var ready = false
    private var loadJob: Job? = null
    private var animator: DefaultItemAnimator? = null

    val active: Boolean get() = list != null

    /** Starts moving the tile [key] (its Tile.key, i.e. the package) in [list], the tiles of row [rowId]. */
    fun start(list: RecyclerView, rowId: String, key: String) {
        finish()
        val adapter = list.adapter as? TileAdapter ?: return
        val index = adapter.currentList.indexOfFirst { it.key == key }
        if (index < 0) return
        this.list = list
        this.adapter = adapter
        this.rowId = rowId
        this.key = key
        ready = false
        list.findViewHolderForAdapterPosition(index)?.itemView?.let { if (!it.isFocused) it.requestFocus() }
        loadJob = scope.launch {
            val data = withContext(Dispatchers.IO) { runCatching { store.load() }.getOrNull() }
            if (data == null || this@MoveMode.list !== list) {
                finish()
                return@launch
            }
            tiles = ArrayList(adapter.currentList)
            val pkgs = tiles.map { (it as? Tile.App)?.app?.packageName }.takeWhile { it != null }.map { it!! }
            movable = MenuEdits.movableCount(rowId, pkgs, data)
            if (tiles.indexOfFirst { it.key == key } !in 0 until movable) {
                finish()
                return@launch
            }
            initial = order()
            list.itemAnimator = animatorFor(list)
            adapter.setMoving(key, movable)
            ready = true
        }
    }

    /** True when move mode took the key. Call first in dispatchKeyEvent. */
    fun onKey(event: KeyEvent): Boolean {
        if (!active) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (event.action == KeyEvent.ACTION_DOWN) step(-1)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) step(1)
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BACK -> {
                // Dropped on release, so the release can't reach the tile (and open the app) afterwards.
                if (event.action == KeyEvent.ACTION_UP) finish()
                true
            }
            else -> false
        }
    }

    /**
     * Ends move mode and saves the order if it changed, then calls onSaved unless [notify] is false (Home is stopping
     * and reloads in onStart anyway). Safe to call when not moving.
     */
    fun finish(notify: Boolean = true) {
        val list = list ?: return
        loadJob?.cancel()
        loadJob = null
        adapter?.setMoving(null, 0)
        releaseAnimator(list)
        val order = if (ready) order() else null
        val rowId = rowId
        this.list = null
        adapter = null
        ready = false
        tiles = ArrayList()
        movable = 0
        if (order == null || order == initial) return
        // Undispatched: the write is under way even if Home is destroyed right after (e.g. finish from onStop).
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val saved = withContext(Dispatchers.IO) {
                runCatching { store.update { MenuEdits.applyMove(it, rowId, order) } }.isSuccess
            }
            if (saved && notify) onSaved()
        }
    }

    private fun step(delta: Int) {
        if (!ready) return
        val list = list ?: return
        val adapter = adapter ?: return
        val from = tiles.indexOfFirst { it.key == key }
        val to = MenuEdits.step(from, delta, movable) ?: return
        Collections.swap(tiles, from, to)
        adapter.submitList(ArrayList(tiles)) { onMoved(list, adapter, to) }
    }

    /** The swap is in the adapter but not laid out yet. */
    private fun onMoved(list: RecyclerView, adapter: TileAdapter, to: Int) {
        if (this.list !== list) return
        adapter.refreshMoveLook()
        keepRowInPlace(list, to)
        list.findViewHolderForAdapterPosition(to)?.itemView?.let { if (!it.isFocused) it.requestFocus() }
    }

    /**
     * Lays the row out again from the slot it shows now, so the moving tile and its neighbour trade places on screen.
     * Every tile in a row has the same width and gap, so slot positions don't change with the order. Then, if the tile's new slot
     * is past an edge, scroll it in as RecyclerView does for a focus move.
     */
    private fun keepRowInPlace(list: RecyclerView, to: Int) {
        val lm = list.layoutManager as? LinearLayoutManager ?: return
        val first = lm.findFirstVisibleItemPosition()
        if (first == RecyclerView.NO_POSITION) return
        val firstView = lm.findViewByPosition(first) ?: return
        val res = list.resources
        // The row's own tile width: Your apps has larger tiles than the other rows.
        val tileW = firstView.width
        val gap = res.getDimensionPixelSize(R.dimen.den_tile_gap)
        val left = firstView.left + (to - first) * (tileW + gap)
        val decoratedLeft = left - if (to > 0) gap else 0
        val start = list.paddingLeft
        val end = list.width - list.paddingRight
        val dx = when {
            left + tileW > end -> left + tileW - end
            decoratedLeft < start -> decoratedLeft - start
            else -> 0
        }
        lm.scrollToPositionWithOffset(first, lm.getDecoratedLeft(firstView) - start)
        if (dx != 0) list.smoothScrollBy(dx, 0)
    }

    private fun order(): List<String> = tiles.take(movable).mapNotNull { (it as? Tile.App)?.app?.packageName }

    /** Swaps slide over the focus motion's duration. Tile rows have no animator otherwise. */
    private fun animatorFor(list: RecyclerView): DefaultItemAnimator =
        animator ?: DefaultItemAnimator().apply {
            moveDuration = list.resources.getInteger(R.integer.den_motion_focus).toLong()
            supportsChangeAnimations = false
            animator = this
        }

    /** Back to no animator once the last slide has finished, unless move mode started again on this row. */
    private fun releaseAnimator(list: RecyclerView) {
        val anim = list.itemAnimator ?: return
        if (anim !== animator) return
        anim.isRunning {
            if (list.itemAnimator === anim && this.list !== list) list.itemAnimator = null
        }
    }
}
