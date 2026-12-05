package com.abisheik.den.ui

import android.view.View
import android.view.animation.DecelerateInterpolator
import com.abisheik.den.R

/** Den's focus motion: a quick scale-up, and lifted above neighbours so the ring is never covered. */
object FocusAnim {
    const val TILE_SCALE = 1.08f
    const val POSTER_SCALE = 1.06f
    const val PILL_SCALE = 1.04f
    private val ease = DecelerateInterpolator(1.6f)

    fun scale(view: View, focused: Boolean, to: Float = TILE_SCALE) {
        val s = if (focused) to else 1f
        view.translationZ = if (focused) 1f else 0f
        view.animate().scaleX(s).scaleY(s).setDuration(duration(view)).setInterpolator(ease).start()
    }

    fun duration(view: View): Long = view.resources.getInteger(R.integer.den_motion_focus).toLong()
}
