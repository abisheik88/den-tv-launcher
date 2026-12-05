package com.abisheik.den.ui.tiles

import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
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
    /** The larger Your apps tile (its own view type, so the shared pool never mixes sizes). */
    private val large: Boolean = false,
) : ListAdapter<Tile, TileAdapter.Holder>(Diff) {
    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = ids.of(getItem(position).key)

    override fun getItemViewType(position: Int): Int = if (large) VIEW_TYPE_LARGE else VIEW_TYPE

    /** The app at [position], or null for the All apps tile. */
    fun appAt(position: Int): AppEntry? = (currentList.getOrNull(position) as? Tile.App)?.app

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.home_tile_app, parent, false)
        if (viewType == VIEW_TYPE_LARGE) {
            val res = parent.resources
            val w = res.getDimensionPixelSize(R.dimen.home_dock_tile_w)
            view.layoutParams = view.layoutParams.apply { width = w }
            view.findViewById<View>(R.id.card).layoutParams.apply {
                width = w
                height = res.getDimensionPixelSize(R.dimen.home_dock_tile_h)
            }
        }
        return Holder(view)
    }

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
    override fun onViewAttachedToWindow(holder: Holder) {
        holder.ensureArt()
        holder.applyMoveLook()
    }

    // ---- Move mode (D2): the look only; ui/home/MoveMode does the moving. ----

    /** The tile being moved (its key), or null; it moves among the first [movableCount] tiles. */
    private var movingKey: String? = null
    private var movableCount = 0
    private var list: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        list = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (list === recyclerView) list = null
    }

    /** Starts ([key] = the moving tile's key, among the first [movable] tiles) or ends (null) the move look. */
    fun setMoving(key: String?, movable: Int) {
        movingKey = key
        movableCount = movable
        refreshMoveLook()
    }

    /** Updates the tiles on screen, e.g. the moving tile's arrows after a swap. */
    fun refreshMoveLook() {
        val rv = list ?: return
        for (i in 0 until rv.childCount) {
            (rv.getChildViewHolder(rv.getChildAt(i)) as? Holder)?.applyMoveLook()
        }
    }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.card)
        private val banner: ImageView = view.findViewById(R.id.banner)
        private val fallback: View = view.findViewById(R.id.fallback)
        private val icon: ImageView = view.findViewById(R.id.icon)
        private val fallbackLabel: TextView = view.findViewById(R.id.fallbackLabel)
        private val labelFocused = view.context.getColor(R.color.den_text)
        private val labelRest = view.context.getColor(R.color.den_text_secondary)
        private val label: TextView = view.findViewById(R.id.label)
        private var tile: Tile? = null
        private var job: Job? = null
        /** The package whose art is on screen, so a refresh of the same tile keeps it until new art is ready. */
        private var shownArt: String? = null
        /** Move mode: the card's normal focus ring, and the move frame with its pulse while this tile moves. */
        private val focusRing: Drawable? = card.foreground
        private var moveFrame: LayerDrawable? = null
        private var pulse: ValueAnimator? = null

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
                // The name is always shown under the tile: white on the focused tile, softer on the others.
                label.setTextColor(if (focused) labelFocused else labelRest)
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
            applyMoveLook()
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
            label.alpha = 1f
            label.setTextColor(labelRest)
        }

        fun stopAnimations() {
            endMoveLook(animate = false)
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
            endMoveLook(animate = false)
            showBlank()
            resetFocusLook()
        }

        /** Move mode: lifted, with a pulsing ring and an arrow on each side it can still move to. */
        fun applyMoveLook() {
            val key = movingKey
            if (key == null || tile?.key != key) {
                endMoveLook(animate = true)
                return
            }
            val frame = moveFrame ?: beginMoveLook()
            val pos = bindingAdapterPosition
            frame.findDrawableByLayerId(R.id.menu_move_left)?.alpha = if (pos > 0) OPAQUE else 0
            frame.findDrawableByLayerId(R.id.menu_move_right)?.alpha =
                if (pos != RecyclerView.NO_POSITION && pos < movableCount - 1) OPAQUE else 0
        }

        private fun beginMoveLook(): LayerDrawable {
            val res = itemView.resources
            val frame = itemView.context.getDrawable(R.drawable.menu_move_frame)!!.mutate() as LayerDrawable
            moveFrame = frame
            card.foreground = frame
            val ring = frame.findDrawableByLayerId(R.id.menu_move_ring)
            pulse = ValueAnimator.ofInt(OPAQUE, PULSE_LOW).apply {
                duration = res.getInteger(R.integer.den_motion_fade) * PULSE_STEPS
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { ring?.alpha = it.animatedValue as Int }
                start()
            }
            // Above its neighbours while they slide past (no background on the tile itself, so no shadow).
            itemView.translationZ = 1f
            card.animate()
                .scaleX(MOVE_SCALE).scaleY(MOVE_SCALE)
                .translationY(-res.getDimension(R.dimen.menu_move_lift))
                .setDuration(FocusAnim.duration(card))
                .setInterpolator(moveEase)
                .start()
            return frame
        }

        /** Back to the normal tile; [animate] settles a still-focused tile to its focus scale. */
        private fun endMoveLook(animate: Boolean) {
            if (moveFrame == null) return
            pulse?.cancel()
            pulse = null
            moveFrame = null
            card.foreground = focusRing
            itemView.translationZ = 0f
            if (animate && itemView.isFocused) {
                card.animate()
                    .scaleX(FocusAnim.TILE_SCALE).scaleY(FocusAnim.TILE_SCALE)
                    .translationY(0f)
                    .setDuration(FocusAnim.duration(card))
                    .setInterpolator(moveEase)
                    .start()
            } else {
                card.animate().cancel()
                card.translationY = 0f
                if (!itemView.isFocused) {
                    card.scaleX = 1f
                    card.scaleY = 1f
                }
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<Tile>() {
        override fun areItemsTheSame(a: Tile, b: Tile) = a.key == b.key
        override fun areContentsTheSame(a: Tile, b: Tile) = a == b
        override fun getChangePayload(a: Tile, b: Tile): Any = Unit
    }

    companion object {
        const val VIEW_TYPE = 1
        const val VIEW_TYPE_LARGE = 3

        /** Move mode: the moving tile's scale, and its ring pulsing between opaque and [PULSE_LOW]. */
        private const val MOVE_SCALE = 1.10f
        private const val OPAQUE = 255
        private const val PULSE_LOW = 96
        private const val PULSE_STEPS = 3L
        private val moveEase = DecelerateInterpolator(1.6f)

        /** Shared by every tile list, so a tile keeps its id when its row moves to another holder. Main thread only. */
        private val ids = StableIds()
        /** Enough held views for every row's visible tiles to swap through one pool. */
        const val POOL_SIZE = 32
        const val LARGE_POOL_SIZE = 8

        /** Banner rendering is PackageManager work: two at a time is plenty and keeps IO threads free. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val artDispatcher = Dispatchers.IO.limitedParallelism(2)

        fun newPool(): RecyclerView.RecycledViewPool =
            RecyclerView.RecycledViewPool().apply {
                setMaxRecycledViews(VIEW_TYPE, POOL_SIZE)
                setMaxRecycledViews(VIEW_TYPE_LARGE, LARGE_POOL_SIZE)
            }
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
