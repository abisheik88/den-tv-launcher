package com.abisheik.den.apps

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * App banners (or icons, for apps without a banner) drawn once at tile size and cached. Rendering them small keeps
 * memory low (a 264x148 px tile is about 150 KB) whatever size the app ships, and makes binding a tile a bitmap swap.
 */
class TileArt(context: Context, private val width: Int, private val height: Int) {
    class Art(val bitmap: Bitmap, val isBanner: Boolean)

    private val pm = context.packageManager
    private val cache = object : LruCache<String, Art>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Art) = value.bitmap.allocationByteCount
    }

    fun cached(packageName: String): Art? = cache.get(packageName)

    /** Call off the main thread. */
    fun load(app: AppEntry): Art? =
        cache.get(app.packageName) ?: render(app)?.also { cache.put(app.packageName, it) }

    fun invalidate(packageName: String) {
        cache.remove(packageName)
    }

    fun trim() = cache.evictAll()

    private fun render(app: AppEntry): Art? {
        val component = ComponentName.unflattenFromString(app.component) ?: return null
        val banner = runCatching { pm.getActivityBanner(component) ?: pm.getApplicationBanner(app.packageName) }.getOrNull()
        if (banner != null) return Art(draw(banner, width, height), isBanner = true)
        val icon = runCatching { pm.getActivityIcon(component) }.getOrNull() ?: return null
        val side = height * 3 / 5
        return Art(draw(icon, side, side), isBanner = false)
    }

    private fun draw(drawable: Drawable, w: Int, h: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private companion object {
        const val CACHE_BYTES = 16 * 1024 * 1024
    }
}
