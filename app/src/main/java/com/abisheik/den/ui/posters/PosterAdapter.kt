package com.abisheik.den.ui.posters

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.ImageLoader
import coil.dispose
import coil.load
import coil.size.Precision
import coil.size.Scale
import com.abisheik.den.R
import com.abisheik.den.home.HomeRow
import com.abisheik.den.ui.FocusAnim
import com.abisheik.den.ui.tiles.StableIds
import kotlinx.coroutines.Job

/** What a poster card does. [row] is the row the card is in. */
interface PosterCallbacks {
    fun onPoster(row: HomeRow, poster: Poster)
    fun onPosterLongPress(row: HomeRow, poster: Poster, view: View)

    /** The focused card's picture finished loading (or failed): the glow can follow it now. */
    fun onPosterArt(holder: PosterAdapter.Holder)
}

/**
 * Poster cards for Continue watching and app rows. Pictures load with Coil at the card's size as RGB_565 and fade in;
 * a request is disposed when its card is recycled, and a refresh that keeps a card's picture never reloads it (no
 * flicker). Without a picture, or when it fails, the card shows the app's logo and the title on the app's colour.
 */
class PosterAdapter(
    private val loader: ImageLoader,
    private val logos: AppLogos,
    private val callbacks: PosterCallbacks,
) : ListAdapter<Poster, PosterAdapter.Holder>(Diff) {
    /** The row this list shows, for the callbacks. Set by the row before each submit. */
    var row: HomeRow? = null

    private var recycler: RecyclerView? = null

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = ids.of(getItem(position).key)

    override fun getItemViewType(position: Int): Int = VIEW_TYPE

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.home_poster, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) = holder.recycle()

    /** As for app tiles: a card still animating its focus look may be shown again unbound, so it keeps its picture. */
    override fun onFailedToRecycleView(holder: Holder): Boolean {
        holder.resetFocusLook()
        return true
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        recycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (recycler === recyclerView) recycler = null
    }

    /** Home is stopped: cancel the picture loads still running (they restart in [resumeImages]). */
    fun pauseImages() = forEachHolder { it.pause() }

    fun resumeImages() = forEachHolder { it.resume() }

    /** Releases every card on screen (the row is going off screen or to another row). */
    fun recycleAll() = forEachHolder { it.recycle() }

    private inline fun forEachHolder(action: (Holder) -> Unit) {
        val list = recycler ?: return
        for (i in 0 until list.childCount) {
            (list.getChildViewHolder(list.getChildAt(i)) as? Holder)?.let(action)
        }
    }

    private enum class ImageState { NONE, LOADING, PAUSED, SHOWN, FAILED }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.card)
        private val image: ImageView = view.findViewById(R.id.image)
        private val fallback: View = view.findViewById(R.id.fallback)
        private val logo: ImageView = view.findViewById(R.id.logo)
        private val fallbackTitle: TextView = view.findViewById(R.id.fallbackTitle)
        private val progress: View = view.findViewById(R.id.progress)
        private val progressFill: View = view.findViewById(R.id.progressFill)
        private val label: TextView = view.findViewById(R.id.label)
        private val labelFocused = view.context.getColor(R.color.den_text)
        private val labelRest = view.context.getColor(R.color.den_text_secondary)

        private val posterW = view.resources.getDimensionPixelSize(R.dimen.den_poster_w)
        private val posterH = view.resources.getDimensionPixelSize(R.dimen.den_poster_h)
        private val logoH = view.resources.getDimensionPixelSize(R.dimen.home_poster_logo_h)
        private val fadeMs = FocusAnim.duration(view).toInt()

        var poster: Poster? = null
            private set

        /** The loaded picture (a small RGB_565 bitmap), once it is on screen. */
        var art: Bitmap? = null
            private set

        /** The card's colour while it shows no picture, else null. */
        var fallbackColor: Int? = null
            private set

        /** Identifies what the card shows, for caching its glow colour. */
        val glowKey: String?
            get() = imageUri ?: poster?.key

        private var packageName: String? = null
        private var imageUri: String? = null
        private var imageWidth = 0
        private var state = ImageState.NONE
        private var logoJob: Job? = null

        init {
            view.setOnClickListener {
                val p = poster ?: return@setOnClickListener
                callbacks.onPoster(currentRow() ?: return@setOnClickListener, p)
            }
            view.setOnLongClickListener {
                val p = poster
                val r = currentRow()
                if (p != null && r != null) callbacks.onPosterLongPress(r, p, view)
                true
            }
            view.setOnFocusChangeListener { _, focused ->
                FocusAnim.scale(card, focused, FocusAnim.POSTER_SCALE)
                // The title is always shown under the card: white on the focused card, softer on the others.
                label.setTextColor(if (focused) labelFocused else labelRest)
            }
        }

        /**
         * The row of the list this card is bound in now. Cards move between lists through the shared pool, so this
         * asks the binding adapter rather than the one that created the card.
         */
        private fun currentRow(): HomeRow? = (bindingAdapter as? PosterAdapter)?.row

        fun bind(p: Poster) {
            poster = p
            // A rebound holder must not keep the previous card's focus look.
            if (!itemView.isFocused) resetFocusLook()
            val title: String
            val uri: String?
            var width = posterW
            var fraction = 0f
            when (p) {
                is Poster.Resume -> {
                    title = p.item.title
                    uri = p.item.posterUri
                    packageName = p.item.packageName
                    fraction = p.item.progress
                }
                is Poster.Program -> {
                    title = p.item.title
                    uri = p.item.posterUri
                    packageName = p.item.packageName
                    width = PosterRules.width(p.item.aspect, posterW, posterH)
                }
                Poster.AllowListings -> {
                    title = itemView.context.getString(R.string.home_allow_listings)
                    uri = null
                    packageName = null
                }
            }
            setWidth(width)
            label.text = title
            fallbackTitle.text = title
            itemView.contentDescription = title
            if (fraction > 0f) {
                progressFill.scaleX = fraction
                progress.visibility = View.VISIBLE
            } else {
                progress.visibility = View.GONE
            }

            when {
                uri.isNullOrBlank() -> {
                    stopImage()
                    showFallback()
                }
                // The same picture is on screen or on its way: keep it (a refresh must not flicker).
                uri == imageUri && width == imageWidth && state != ImageState.NONE ->
                    if (state == ImageState.FAILED) showFallback()
                else -> loadImage(uri, width)
            }
        }

        private fun loadImage(uri: String, width: Int) {
            image.dispose()
            hideFallback()
            imageUri = uri
            imageWidth = width
            art = null
            state = ImageState.LOADING
            image.setImageDrawable(null)
            image.load(uri, loader) {
                size(width, posterH)
                precision(Precision.EXACT)
                scale(Scale.FILL)
                bitmapConfig(Bitmap.Config.RGB_565)
                allowHardware(false) // Palette reads the pixels for the glow
                crossfade(fadeMs)
                listener(
                    onSuccess = { _, result ->
                        if (imageUri == uri) {
                            state = ImageState.SHOWN
                            art = (result.drawable as? BitmapDrawable)?.bitmap
                            if (itemView.isFocused) callbacks.onPosterArt(this@Holder)
                        }
                    },
                    onError = { _, _ ->
                        if (imageUri == uri) {
                            state = ImageState.FAILED
                            image.setImageDrawable(null)
                            showFallback()
                            if (itemView.isFocused) callbacks.onPosterArt(this@Holder)
                        }
                    },
                )
            }
        }

        private fun stopImage() {
            image.dispose()
            image.setImageDrawable(null)
            imageUri = null
            imageWidth = 0
            art = null
            state = ImageState.NONE
        }

        private fun showFallback() {
            fallback.visibility = View.VISIBLE
            val pkg = packageName
            logoJob?.cancel()
            logoJob = null
            if (pkg != null) {
                val color = PosterRules.fallbackColor(pkg)
                fallbackColor = color
                fallback.setBackgroundColor(color)
                logoJob = logos.bind(logo, pkg, logoH)
            } else {
                // The permission card: Den's own surface and a settings glyph.
                fallbackColor = null
                fallback.background = null
                logos.release(logo)
                val lp = logo.layoutParams
                lp.width = logoH
                logo.layoutParams = lp
                logo.scaleType = ImageView.ScaleType.FIT_CENTER
                logo.setImageResource(R.drawable.den_ic_settings)
                logo.visibility = View.VISIBLE
            }
        }

        private fun hideFallback() {
            fallback.visibility = View.GONE
            fallbackColor = null
            logoJob?.cancel()
            logoJob = null
            logos.release(logo)
        }

        private fun setWidth(width: Int) {
            val rootLp = itemView.layoutParams
            if (rootLp != null && rootLp.width != width) {
                rootLp.width = width
                itemView.layoutParams = rootLp
            }
            val cardLp = card.layoutParams
            if (cardLp.width != width) {
                cardLp.width = width
                card.layoutParams = cardLp
            }
        }

        /** Home stopped: a picture still loading is cancelled, to be loaded again on [resume]. */
        fun pause() {
            if (state == ImageState.LOADING) {
                image.dispose()
                state = ImageState.PAUSED
            }
        }

        fun resume() {
            if (state != ImageState.PAUSED) return
            val uri = imageUri ?: return
            loadImage(uri, imageWidth)
        }

        fun resetFocusLook() {
            card.animate().cancel()
            card.scaleX = 1f
            card.scaleY = 1f
            card.translationZ = 0f
            label.animate().cancel()
            label.alpha = 1f
            label.setTextColor(labelRest)
        }

        fun recycle() {
            stopImage()
            hideFallback()
            poster = null
            packageName = null
            resetFocusLook()
        }
    }

    private object Diff : DiffUtil.ItemCallback<Poster>() {
        override fun areItemsTheSame(a: Poster, b: Poster) = a.key == b.key
        override fun areContentsTheSame(a: Poster, b: Poster) = a == b
        /** Rebind in place, so focus and the picture stay. */
        override fun getChangePayload(a: Poster, b: Poster): Any = Unit
    }

    companion object {
        /** Distinct from the app tiles' type: both share Home's view pool. */
        const val VIEW_TYPE = 2
        const val POOL_SIZE = 24

        /** Shared by every poster list, so a card keeps its id when its row moves to another holder. Main thread only. */
        private val ids = StableIds()
    }
}
