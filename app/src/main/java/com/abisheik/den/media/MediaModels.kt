package com.abisheik.den.media

/** One Continue watching entry, from the TV provider's Watch Next table. */
data class ResumeItem(
    /** Stable across refreshes: "<package>/<internal provider id or watch_next row id>". */
    val key: String,
    val packageName: String,
    val title: String,
    /** "S1 E1043 · Episode title", or null. */
    val subtitle: String?,
    /** Small 16:9 picture for the row (poster_art_uri or thumbnail_uri). */
    val posterUri: String?,
    /** Large picture for the hero (thumbnail_uri, else poster). */
    val heroUri: String?,
    /** The app's deep link (intent_uri), parsed with Intent.URI_INTENT_SCHEME. */
    val intentUri: String?,
    val positionMs: Long,
    val durationMs: Long,
    val lastEngagementMs: Long,
) {
    /** 0..1, or 0 when the duration is unknown. */
    val progress: Float
        get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** Minutes left, or null when unknown. */
    val minutesLeft: Long?
        get() = if (durationMs <= 0 || positionMs <= 0) null else ((durationMs - positionMs).coerceAtLeast(0) / 60_000)
}

/** A preview channel an app publishes (e.g. YouTube "Recommended"). */
data class ChannelInfo(val id: Long, val packageName: String, val name: String)

/** One programme in a preview channel. [aspect] is width/height of its poster (16:9 = 1.78, 2:3 = 0.67). */
data class ProgramItem(
    val key: String,
    val packageName: String,
    val title: String,
    val subtitle: String?,
    val posterUri: String?,
    val aspect: Float,
    val intentUri: String?,
)
