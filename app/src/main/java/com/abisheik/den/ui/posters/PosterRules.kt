package com.abisheik.den.ui.posters

import com.abisheik.den.home.HomeRow
import com.abisheik.den.home.ResumeRow
import com.abisheik.den.media.ResumeItem
import kotlin.math.roundToInt

/** The small decisions behind poster rows and the hero. Pure, so they are JVM-tested. */
object PosterRules {
    /** An app row's title: "<app label> · <channel name>", the label alone when the name is blank. */
    fun programsTitle(appLabel: String?, channelName: String): String {
        val label = appLabel?.trim().orEmpty()
        val name = channelName.trim()
        return when {
            label.isEmpty() -> name
            name.isEmpty() || name.equals(label, ignoreCase = true) -> label
            else -> "$label · $name"
        }
    }

    /**
     * A card's width for a picture of [aspect] (width / height): portrait posters keep the row's height and get
     * narrower; everything else is the 16:9 card ([posterW] x [posterH]), cropped to fit.
     */
    fun width(aspect: Float, posterW: Int, posterH: Int): Int =
        if (aspect > 0f && aspect < 1f) (posterH * aspect).roundToInt().coerceAtLeast(1) else posterW

    /** "12 min left", "1 h 5 min left"; null when the time left is unknown. */
    fun minutesLeftText(minutesLeft: Long?): String? {
        val m = minutesLeft ?: return null
        return when {
            m < 1 -> "Less than 1 min left"
            m < 60 -> "$m min left"
            m % 60 == 0L -> "${m / 60} h left"
            else -> "${m / 60} h ${m % 60} min left"
        }
    }

    /** The hero's second line: the episode line, else the time left, else nothing. */
    fun detail(item: ResumeItem): String? =
        item.subtitle?.trim()?.takeIf { it.isNotEmpty() } ?: minutesLeftText(item.minutesLeft)

    /**
     * Without READ_TV_LISTINGS the provider shows Den nothing, so Continue watching becomes one "Allow TV listings"
     * card (a [ResumeRow] without items) at the top.
     */
    fun withListingsPrompt(rows: List<HomeRow>, granted: Boolean): List<HomeRow> =
        if (granted || rows.any { it is ResumeRow }) rows else listOf(ResumeRow(emptyList())) + rows

    /**
     * The no-picture card's colour: a calm, dark tone picked from the package name, so each app keeps its colour.
     * Opaque ARGB.
     */
    fun fallbackColor(packageName: String): Int {
        val hue = ((packageName.hashCode() % 360) + 360) % 360
        return hsv(hue.toFloat(), 0.45f, 0.30f)
    }

    /** HSV (hue 0..360, saturation and value 0..1) to opaque ARGB, without android.graphics. */
    internal fun hsv(hue: Float, s: Float, v: Float): Int {
        val c = v * s
        val h = (hue % 360f) / 60f
        val x = c * (1 - kotlin.math.abs(h % 2 - 1))
        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = v - c
        fun channel(f: Float) = ((f + m) * 255).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
