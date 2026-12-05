package com.abisheik.den.ui.posters

import android.view.View
import android.widget.ImageView
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.apps.TileArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * An app's small logo, for the hero and the no-picture poster card: its tile art (the banner, shrunk, or its icon),
 * which the app rows have usually cached already, so it costs no extra memory. Rendering a missing one runs off the
 * main thread; a late result for a view that has moved on to another app is dropped.
 */
class AppLogos(
    private val art: TileArt,
    private val scope: CoroutineScope,
    private val appOf: (String) -> AppEntry?,
) {
    /**
     * Shows [packageName]'s logo in [view], [height] px tall (a banner keeps its 16:9 shape, an icon is square).
     * Returns the render job when one was needed: cancel it when the view is recycled.
     */
    fun bind(view: ImageView, packageName: String, height: Int): Job? {
        view.setTag(R.id.home_tag_logo, packageName)
        art.cached(packageName)?.let {
            show(view, it, height)
            return null
        }
        clear(view)
        val app = appOf(packageName) ?: return null
        return scope.launch {
            val loaded = withContext(logoDispatcher) { art.load(app) } ?: return@launch
            if (view.getTag(R.id.home_tag_logo) == packageName) show(view, loaded, height)
        }
    }

    fun clear(view: ImageView) {
        view.setImageDrawable(null)
        view.visibility = View.GONE
    }

    /** Forgets the view's app, so a load still running for it is dropped. */
    fun release(view: ImageView) {
        view.setTag(R.id.home_tag_logo, null)
        clear(view)
    }

    private fun show(view: ImageView, a: TileArt.Art, height: Int) {
        val width = if (a.isBanner) height * a.bitmap.width / a.bitmap.height.coerceAtLeast(1) else height
        val lp = view.layoutParams
        if (lp.width != width || lp.height != height) {
            lp.width = width
            lp.height = height
            view.layoutParams = lp
        }
        view.scaleType = if (a.isBanner) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        view.setImageBitmap(a.bitmap)
        view.visibility = View.VISIBLE
    }

    private companion object {
        /** PackageManager work, like the tiles' art: two at a time is plenty. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val logoDispatcher = Dispatchers.IO.limitedParallelism(2)
    }
}
