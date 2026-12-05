package com.abisheik.den.home

import kotlin.math.abs

object FocusRules {
    /** Index of the centre in [centers] closest to [x] (ties go left), or -1 when empty. Used for Up/Down between rows. */
    fun closest(centers: List<Int>, x: Int): Int {
        var best = -1
        var bestDistance = Int.MAX_VALUE
        centers.forEachIndexed { i, c ->
            val d = abs(c - x)
            if (d < bestDistance) {
                best = i
                bestDistance = d
            }
        }
        return best
    }
}
