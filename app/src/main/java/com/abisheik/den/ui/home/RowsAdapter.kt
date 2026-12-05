package com.abisheik.den.ui.home

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.ImageLoader
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.apps.TileArt
import com.abisheik.den.home.AppsRow
import com.abisheik.den.home.HomeRow
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.home.ResumeRow
import com.abisheik.den.ui.posters.AppLogos
import com.abisheik.den.ui.posters.Poster
import com.abisheik.den.ui.posters.PosterAdapter
import com.abisheik.den.ui.posters.PosterCallbacks
import com.abisheik.den.ui.posters.PosterRules
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.ui.tiles.StableIds
import com.abisheik.den.ui.tiles.Tile
import com.abisheik.den.ui.tiles.TileAdapter
import com.abisheik.den.ui.tiles.TileCallbacks
import com.abisheik.den.ui.tiles.TileGaps
import kotlinx.coroutines.CoroutineScope

/**
 * Home's rows, keyed by [HomeRow.id]. One view type per row kind (app tiles, poster cards); a row class without a
 * holder renders nothing. Every horizontal list shares one view pool.
 */
class RowsAdapter(
    private val art: TileArt,
    private val artLarge: TileArt,
    private val scope: CoroutineScope,
    private val callbacks: TileCallbacks,
    private val logos: AppLogos,
    private val loader: ImageLoader,
    private val posterCallbacks: PosterCallbacks,
) : ListAdapter<HomeRow, RowsAdapter.RowHolder>(Diff) {
    private val ids = StableIds()
    private val pool = TileAdapter.newPool().apply {
        setMaxRecycledViews(PosterAdapter.VIEW_TYPE, PosterAdapter.POOL_SIZE)
    }
    private var recycler: RecyclerView? = null

    /** Installed apps by package, for app-row titles. Set before each submit. */
    var apps: Map<String, AppEntry> = emptyMap()

    init {
        setHasStableIds(true)
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        recycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (recycler === recyclerView) recycler = null
    }

    override fun getItemId(position: Int): Long = ids.of(getItem(position).id)

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is AppsRow -> if (getItem(position).id == RowBuilder.YOUR_APPS) TYPE_DOCK else TYPE_APPS
        is ResumeRow, is ProgramsRow -> TYPE_POSTERS
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_APPS -> AppsHolder(inflater.inflate(R.layout.home_row, parent, false), large = false)
            TYPE_DOCK -> AppsHolder(inflater.inflate(R.layout.home_row, parent, false), large = true)
            TYPE_POSTERS -> PostersHolder(inflater.inflate(R.layout.home_row_posters, parent, false))
            else -> EmptyHolder(View(parent.context).apply { layoutParams = RecyclerView.LayoutParams(0, 0) })
        }
    }

    override fun onBindViewHolder(holder: RowHolder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: RowHolder) = holder.recycle()

    /**
     * Tile counts per row, in adapter order (0 for a row without tiles). Only "has tiles" is exact: a bound row's own
     * list is the source of truth for its length.
     */
    fun tileCounts(): List<Int> = currentList.map { row ->
        when (row) {
            is AppsRow -> row.apps.size + if (row.allAppsTile) 1 else 0
            is ResumeRow -> row.items.size.coerceAtLeast(1) // no items: the "Allow TV listings" card
            is ProgramsRow -> row.items.size
        }
    }

    /** Home stopped: cancel the poster pictures still loading in the rows on screen. */
    fun pauseImages() = forEachPosterList { it.pauseImages() }

    /** Home started again: load what [pauseImages] cancelled. */
    fun resumeImages() = forEachPosterList { it.resumeImages() }

    private inline fun forEachPosterList(action: (PosterAdapter) -> Unit) {
        val list = recycler ?: return
        for (i in 0 until list.childCount) {
            (list.getChildViewHolder(list.getChildAt(i)) as? PostersHolder)?.let { action(it.posters) }
        }
    }

    fun positionOf(rowId: String): Int = currentList.indexOfFirst { it.id == rowId }

    /** A row on Home. [tiles] is its horizontal list, when it has one (focus moves between those). */
    abstract class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        open val tiles: RecyclerView? get() = null
        abstract fun bind(row: HomeRow)
        open fun recycle() {}
    }

    private class EmptyHolder(view: View) : RowHolder(view) {
        override fun bind(row: HomeRow) {}
    }

    private inner class AppsHolder(view: View, large: Boolean) : RowHolder(view) {
        private val title: TextView = view.findViewById(R.id.rowTitle)
        private val list: RecyclerView = view.findViewById(R.id.tiles)
        private val adapter = TileAdapter(if (large) artLarge else art, scope, callbacks, large)
        private var boundId: String? = null

        override val tiles: RecyclerView get() = list

        init {
            val res = view.resources
            val gap = res.getDimensionPixelSize(R.dimen.den_tile_gap)
            val tileW = res.getDimensionPixelSize(if (large) R.dimen.home_dock_tile_w else R.dimen.den_app_tile_w)
            list.layoutManager = TileRowLayoutManager(view.context, tileW + gap)
            list.setRecycledViewPool(pool)
            list.itemAnimator = null
            list.setHasFixedSize(true)
            list.addItemDecoration(TileGaps(gap))
            list.adapter = adapter
        }

        override fun bind(row: HomeRow) {
            row as AppsRow
            title.text = row.title
            val items = ArrayList<Tile>(row.apps.size + 1)
            // Stable ids must be unique within a row, so a package listed twice (e.g. in a group) shows once.
            row.apps.distinctBy { it.packageName }.mapTo(items) { Tile.App(it) }
            if (row.allAppsTile) items += Tile.AllApps
            if (boundId != row.id) {
                // Another row in this holder: clear at once (no diff against the old row's tiles) and start at the left.
                adapter.submitList(null)
                list.scrollToPosition(0)
                boundId = row.id
            }
            adapter.submitList(items)
        }

        override fun recycle() {
            // Off screen: stop its art loads now and let its tiles go back to the shared pool.
            for (i in 0 until list.childCount) {
                (list.getChildViewHolder(list.getChildAt(i)) as? TileAdapter.Holder)?.recycle()
            }
            adapter.submitList(null)
            boundId = null
        }
    }

    /** Continue watching and app rows: a title over a row of poster cards. */
    private inner class PostersHolder(view: View) : RowHolder(view) {
        private val title: TextView = view.findViewById(R.id.rowTitle)
        private val list: RecyclerView = view.findViewById(R.id.tiles)
        val posters = PosterAdapter(loader, logos, posterCallbacks)
        private var boundId: String? = null

        override val tiles: RecyclerView get() = list

        init {
            val res = view.resources
            val gap = res.getDimensionPixelSize(R.dimen.den_tile_gap)
            list.layoutManager = TileRowLayoutManager(view.context, res.getDimensionPixelSize(R.dimen.den_poster_w) + gap)
            list.setRecycledViewPool(pool)
            list.itemAnimator = null
            list.setHasFixedSize(true)
            list.addItemDecoration(TileGaps(gap))
            list.adapter = posters
        }

        override fun bind(row: HomeRow) {
            val text = when (row) {
                is ProgramsRow -> PosterRules.programsTitle(apps[row.channel.packageName]?.label, row.channel.name)
                else -> row.title
            }
            if (title.text.toString() != text) title.text = text
            posters.row = row
            val items = Poster.listFor(row)
            if (boundId != row.id) {
                // Another row in this holder: clear at once (no diff against the old row's cards) and start at the left.
                posters.recycleAll()
                posters.submitList(null)
                list.scrollToPosition(0)
                boundId = row.id
            }
            posters.submitList(items)
        }

        override fun recycle() {
            // Off screen: dispose its picture requests now and let its cards go back to the shared pool.
            posters.recycleAll()
            posters.submitList(null)
            posters.row = null
            boundId = null
        }
    }

    private object Diff : DiffUtil.ItemCallback<HomeRow>() {
        override fun areItemsTheSame(a: HomeRow, b: HomeRow) = a.id == b.id && a::class == b::class
        override fun areContentsTheSame(a: HomeRow, b: HomeRow) = a == b
        /** Rebind in place, never through a new holder, so focus and the row's scroll position stay. */
        override fun getChangePayload(a: HomeRow, b: HomeRow): Any = Unit
    }

    companion object {
        const val TYPE_NONE = 0
        const val TYPE_APPS = 1
        const val TYPE_POSTERS = 2
        const val TYPE_DOCK = 3
    }
}

/**
 * A horizontal row that lays out one extra tile beyond each edge, so the tile Left/Right moves to always exists
 * and focus can go straight to it.
 */
class TileRowLayoutManager(context: Context, private val extra: Int) :
    LinearLayoutManager(context, HORIZONTAL, false) {
    init {
        initialPrefetchItemCount = 7
    }

    override fun calculateExtraLayoutSpace(state: RecyclerView.State, extraLayoutSpace: IntArray) {
        extraLayoutSpace[0] = extra
        extraLayoutSpace[1] = extra
    }
}
