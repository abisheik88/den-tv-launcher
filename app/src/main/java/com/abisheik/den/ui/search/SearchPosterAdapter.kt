package com.abisheik.den.ui.search

import android.graphics.Bitmap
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
import com.abisheik.den.R
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.ui.FocusAnim
import kotlin.math.roundToInt

/** A media result: a Continue watching item or a programme from a preview channel. */
data class SearchMedia(
    val key: String,
    val packageName: String,
    val title: String,
    val imageUri: String?,
    /** Width/height of the picture; below 1 the card is a portrait poster. */
    val aspect: Float,
    val intentUri: String?,
    /** 0..1 for Continue watching, null for programmes. */
    val progress: Float?,
) {
    companion object {
        fun of(item: ResumeItem) = SearchMedia(
            "r:" + item.key, item.packageName, item.title, item.posterUri, WIDE, item.intentUri, item.progress,
        )

        fun of(item: ProgramItem) = SearchMedia(
            "p:" + item.key, item.packageName, item.title, item.posterUri, item.aspect, item.intentUri, null,
        )

        private const val WIDE = 16f / 9f
    }
}

/**
 * Poster cards for media results. Pictures load through Den's Coil loader, decoded at the card's size in RGB_565 with
 * a short crossfade; the request is disposed when the card is recycled. No picture, or a failed load, shows the title
 * on the card instead.
 */
class SearchPosterAdapter(
    private val imageLoader: ImageLoader,
    private val onOpen: (SearchMedia) -> Unit,
) : ListAdapter<SearchMedia, SearchPosterAdapter.Holder>(Diff) {
    private val ids = HashMap<String, Long>()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = ids.getOrPut(getItem(position).key) { ids.size.toLong() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.search_poster, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) = holder.recycle()

    /** Only stop the focus animation: the holder may come back unbound, so it keeps its picture. */
    override fun onFailedToRecycleView(holder: Holder): Boolean {
        holder.resetFocusLook()
        return true
    }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: View = view.findViewById(R.id.card)
        private val image: ImageView = view.findViewById(R.id.image)
        private val fallback: TextView = view.findViewById(R.id.fallback)
        private val progressTrack: View = view.findViewById(R.id.progressTrack)
        private val progress: View = view.findViewById(R.id.progress)
        private val title: TextView = view.findViewById(R.id.title)
        private val cardW = view.resources.getDimensionPixelSize(R.dimen.den_poster_w)
        private val cardH = view.resources.getDimensionPixelSize(R.dimen.den_poster_h)
        private val textFocused = view.context.getColor(R.color.den_text)
        private val textRest = view.context.getColor(R.color.den_text_secondary)
        private val fade = view.resources.getInteger(R.integer.den_motion_focus)
        private var item: SearchMedia? = null

        init {
            view.setOnClickListener { item?.let(onOpen) }
            view.setOnFocusChangeListener { _, focused ->
                FocusAnim.scale(card, focused, FocusAnim.POSTER_SCALE)
                title.setTextColor(if (focused) textFocused else textRest)
            }
        }

        fun bind(m: SearchMedia) {
            val sameImage = item?.imageUri == m.imageUri && item?.key == m.key && image.drawable != null
            item = m
            if (!itemView.isFocused) resetFocusLook()
            title.text = m.title
            fallback.text = m.title
            itemView.contentDescription = m.title

            val width = if (m.aspect in 0.1f..0.99f) (cardH * m.aspect).roundToInt() else cardW
            val lp = card.layoutParams
            if (lp.width != width) {
                lp.width = width
                card.layoutParams = lp
            }

            val p = m.progress
            if (p != null && p > 0f) {
                progress.scaleX = p
                progressTrack.visibility = View.VISIBLE
            } else {
                progressTrack.visibility = View.GONE
            }

            if (sameImage) return
            val uri = m.imageUri
            if (uri.isNullOrBlank()) {
                image.dispose()
                image.setImageDrawable(null)
                fallback.visibility = View.VISIBLE
                return
            }
            fallback.visibility = View.GONE
            image.load(uri, imageLoader) {
                size(width, cardH)
                bitmapConfig(Bitmap.Config.RGB_565)
                crossfade(fade)
                listener(onError = { _, _ -> if (item?.key == m.key) fallback.visibility = View.VISIBLE })
            }
        }

        fun resetFocusLook() {
            card.animate().cancel()
            card.scaleX = 1f
            card.scaleY = 1f
            card.translationZ = 0f
            title.setTextColor(textRest)
        }

        fun recycle() {
            image.dispose()
            image.setImageDrawable(null)
            fallback.visibility = View.GONE
            item = null
            resetFocusLook()
        }
    }

    private object Diff : DiffUtil.ItemCallback<SearchMedia>() {
        override fun areItemsTheSame(a: SearchMedia, b: SearchMedia) = a.key == b.key
        override fun areContentsTheSame(a: SearchMedia, b: SearchMedia) = a == b
        override fun getChangePayload(a: SearchMedia, b: SearchMedia): Any = Unit
    }
}
