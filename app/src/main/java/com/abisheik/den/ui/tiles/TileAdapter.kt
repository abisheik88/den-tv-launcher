package com.abisheik.den.ui.tiles

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.apps.TileArt
import com.abisheik.den.ui.FocusAnim
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One tile in an app row or the All apps grid. [key] is stable across refreshes. */
sealed interface Tile {
    val key: String

    data class App(val app: AppEntry) : Tile {
        override val key: String get() = app.packageName
    }

    /** Ends a row and opens the full All apps grid. */
    data object AllApps : Tile {
        override val key: String get() = "#all_apps"
    }
}

/** What a tile does when chosen. */
interface TileCallbacks {
    fun onApp(app: AppEntry)
    fun onAppLongPress(app: AppEntry, view: View)
    fun onAllApps()
}

/** Collision-free stable ids for string keys. Main thread only. */
internal class StableIds {
    private val ids = HashMap<String, Long>()
    fun of(key: String): Long = ids.getOrPut(key) { ids.size.toLong() }
}

/**
 * App banner tiles. Art comes from [TileArt]: the cached bitmap when there is one, else rendered off the main thread.
 * A load is cancelled when its holder is rebound or recycled, and a late result for a reused holder is dropped.
 */
class TileAdapter(
    private val art: TileArt,
    private val scope: CoroutineScope,
    private val callbacks: TileCallbacks,
) : ListAdapter<Tile, TileAdapter.Holder>(Diff) {
    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = ids.of(getItem(position).key)

    override fun getItemViewType(position: Int): Int = VIEW_TYPE

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.home_tile_app, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) = holder.recycle()

    /**
     * A tile still animating its focus look can't be recycled. Only stop the animation here: RecyclerView may keep
     * this holder in its cache and show it again at the same position without rebinding, so it must keep its tile
     * and art (blanking it here left tiles empty after a fast scroll).
     */
    override fun onFailedToRecycleView(holder: Holder): Boolean {
        holder.stopAnimations()
        return true
    }

    /** Safety net: a tile that comes back on screen without its art (and no load running) loads it again. */
    override fun onViewAttachedToWindow(holder: Holder) = holder.ensureArt()

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.card)
        private val banner: ImageView = view.findViewById(R.id.banner)
        private val fallback: View = view.findViewById(R.id.fallback)
        private val icon: ImageView = view.findViewById(R.id.icon)
        private val fallbackLabel: TextView = view.findViewById(R.id.fallbackLabel)
        private val label: TextView = view.findViewById(R.id.label)
        private var tile: Tile? = null
        private var job: Job? = null
        /** The package whose art is on screen, so a refresh of the same tile keeps it until new art is ready. */
        private var shownArt: String? = null

        init {
            view.setOnClickListener {
                when (val t = tile) {
                    is Tile.App -> callbacks.onApp(t.app)
                    Tile.AllApps -> callbacks.onAllApps()
                    null -> Unit
                }
            }
            view.setOnLongClickListener {
                (tile as? Tile.App)?.let { callbacks.onAppLongPress(it.app, view) }
                true
            }
            view.setOnFocusChangeListener { _, focused ->
                FocusAnim.scale(card, focused)
                label.animate().alpha(if (focused) 1f else 0f).setDuration(FocusAnim.duration(label)).start()
            }
        }

        fun bind(t: Tile) {
            tile = t
            job?.cancel()
            job = null
            // A rebound holder must not keep the previous tile's focus look.
            if (!itemView.isFocused) resetFocusLook()
            when (t) {
                is Tile.App -> bindApp(t.app)
                Tile.AllApps -> bindAllApps()
            }
        }

        private fun bindApp(app: AppEntry) {
            label.text = app.label
            itemView.contentDescription = app.label
            val cached = art.cached(app.packageName)
            if (cached != null) {
                show(app, cached, fade = false)
                return
            }
            if (shownArt != app.packageName) showBlank()
            job = scope.launch {
                val loaded = withContext(artDispatcher) { art.load(app) }
                if ((tile as? Tile.App)?.app?.packageName != app.packageName) return@launch
                if (loaded != null) show(app, loaded, fade = true) else showIconless(app)
            }
        }

        private fun bindAllApps() {
            val text = itemView.context.getString(R.string.home_all_apps)
            label.text = text
            itemView.contentDescription = text
            showBlank()
            fallback.visibility = View.VISIBLE
            icon.setImageResource(R.drawable.den_ic_apps)
            icon.visibility = View.VISIBLE
            fallbackLabel.text = text
        }

        private fun show(app: AppEntry, a: TileArt.Art, fade: Boolean) {
            shownArt = app.packageName
            val target: View
            if (a.isBanner) {
                banner.setImageBitmap(a.bitmap)
                banner.visibility = View.VISIBLE
                fallback.visibility = View.GONE
                icon.setImageDrawable(null)
                target = banner
            } else {
                banner.setImageDrawable(null)
                banner.visibility = View.GONE
                icon.setImageBitmap(a.bitmap)
                icon.visibility = View.VISIBLE
                fallbackLabel.text = app.label
                fallback.visibility = View.VISIBLE
                target = fallback
            }
            target.animate().cancel()
            if (fade) {
                target.alpha = 0f
                target.animate().alpha(1f).setDuration(FocusAnim.duration(target)).start()
            } else {
                target.alpha = 1f
            }
        }

        /** Nothing to draw yet: the empty card. */
        private fun showBlank() {
            shownArt = null
            banner.animate().cancel()
            fallback.animate().cancel()
            banner.alpha = 1f
            fallback.alpha = 1f
            banner.setImageDrawable(null)
            banner.visibility = View.GONE
            fallback.visibility = View.GONE
            icon.setImageDrawable(null)
        }

        /** No banner and no icon could be loaded: the name on the card. */
        private fun showIconless(app: AppEntry) {
            showBlank()
            shownArt = app.packageName
            icon.visibility = View.GONE
            fallbackLabel.text = app.label
            fallback.visibility = View.VISIBLE
        }

        private fun resetFocusLook() {
            card.animate().cancel()
            card.scaleX = 1f
            card.scaleY = 1f
            card.translationZ = 0f
            label.animate().cancel()
            label.alpha = 0f
        }

        fun stopAnimations() {
            banner.animate().cancel()
            fallback.animate().cancel()
            banner.alpha = 1f
            fallback.alpha = 1f
            resetFocusLook()
        }

        fun ensureArt() {
            val app = (tile as? Tile.App)?.app ?: return
            if (shownArt != app.packageName && job?.isActive != true) bindApp(app)
        }

        fun recycle() {
            job?.cancel()
            job = null
            tile = null
            showBlank()
            resetFocusLook()
        }
    }

    private object Diff : DiffUtil.ItemCallback<Tile>() {
        override fun areItemsTheSame(a: Tile, b: Tile) = a.key == b.key
        override fun areContentsTheSame(a: Tile, b: Tile) = a == b
        override fun getChangePayload(a: Tile, b: Tile): Any = Unit
    }

    companion object {
        const val VIEW_TYPE = 1

        /** Shared by every tile list, so a tile keeps its id when its row moves to another holder. Main thread only. */
        private val ids = StableIds()
        /** Enough held views for every row's visible tiles to swap through one pool. */
        const val POOL_SIZE = 32

        /** Banner rendering is PackageManager work: two at a time is plenty and keeps IO threads free. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val artDispatcher = Dispatchers.IO.limitedParallelism(2)

        fun newPool(): RecyclerView.RecycledViewPool =
            RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(VIEW_TYPE, POOL_SIZE) }
    }
}

/**
 * Even gaps between tiles: [gap] before every tile but the first in a row ([grid] = false), or after every tile and
 * below every grid row ([grid] = true).
 */
class TileGaps(private val gap: Int, private val rowGap: Int = 0, private val grid: Boolean = false) :
    RecyclerView.ItemDecoration() {
    override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        if (grid) {
            out.set(0, 0, gap, rowGap)
        } else {
            val pos = parent.getChildAdapterPosition(view)
            out.set(if (pos > 0) gap else 0, 0, 0, 0)
        }
    }
}
