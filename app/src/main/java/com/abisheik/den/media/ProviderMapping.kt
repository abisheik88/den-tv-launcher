package com.abisheik.den.media

import android.media.tv.TvContract.BaseTvColumns
import android.media.tv.TvContract.Channels
import android.media.tv.TvContract.PreviewPrograms
import android.media.tv.TvContract.WatchNextPrograms
import android.provider.BaseColumns

/**
 * Pure mapping from TV provider rows to Den's models. It only reads [Row]s, so it runs on the JVM without Android:
 * the TvContract names below are compile-time constants, inlined by the compiler.
 *
 * Every column used here exists on API 26+, so on Den's minSdk 28.
 */
object ProviderMapping {

    /** One provider row: the value of [column] (String, Long, Double, ByteArray), or null when null or absent. */
    fun interface Row {
        fun get(column: String): Any?
    }

    private const val ID = BaseColumns._ID
    private const val PACKAGE = BaseTvColumns.COLUMN_PACKAGE_NAME

    /** Columns [toResumeItem] reads. Watch Next shares these names with preview programmes. */
    val WATCH_NEXT_PROJECTION: Array<String> = arrayOf(
        ID,
        PACKAGE,
        WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
        WatchNextPrograms.COLUMN_TITLE,
        WatchNextPrograms.COLUMN_EPISODE_TITLE,
        WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
        WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
        WatchNextPrograms.COLUMN_POSTER_ART_URI,
        WatchNextPrograms.COLUMN_THUMBNAIL_URI,
        WatchNextPrograms.COLUMN_INTENT_URI,
        WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
        WatchNextPrograms.COLUMN_DURATION_MILLIS,
        WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
        WatchNextPrograms.COLUMN_BROWSABLE,
    )

    /** Columns [toChannelInfo] reads. */
    val CHANNEL_PROJECTION: Array<String> = arrayOf(
        ID,
        PACKAGE,
        Channels.COLUMN_TYPE,
        Channels.COLUMN_DISPLAY_NAME,
    )

    /** Columns [toProgramItem] and [programsFrom] read. */
    val PROGRAM_PROJECTION: Array<String> = arrayOf(
        ID,
        PACKAGE,
        PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID,
        PreviewPrograms.COLUMN_TITLE,
        PreviewPrograms.COLUMN_EPISODE_TITLE,
        PreviewPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
        PreviewPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
        PreviewPrograms.COLUMN_POSTER_ART_URI,
        PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
        PreviewPrograms.COLUMN_THUMBNAIL_URI,
        PreviewPrograms.COLUMN_THUMBNAIL_ASPECT_RATIO,
        PreviewPrograms.COLUMN_INTENT_URI,
        PreviewPrograms.COLUMN_BROWSABLE,
        PreviewPrograms.COLUMN_WEIGHT,
    )

    /** androidx.tvprovider's ASPECT_RATIO_MOVIE_POSTER (1:1.441); not in the framework contract, but apps write it. */
    private const val ASPECT_RATIO_MOVIE_POSTER = 5
    private const val ASPECT_UNKNOWN = 1.78f

    /** A Continue watching entry, or null when the row is not browsable or lacks a package, id or title. */
    fun toResumeItem(row: Row): ResumeItem? {
        if (!isBrowsable(row, WatchNextPrograms.COLUMN_BROWSABLE)) return null
        val pkg = row.string(PACKAGE) ?: return null
        val title = row.string(WatchNextPrograms.COLUMN_TITLE) ?: return null
        val key = key(row, pkg, WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID) ?: return null
        val poster = row.string(WatchNextPrograms.COLUMN_POSTER_ART_URI)
        val thumb = row.string(WatchNextPrograms.COLUMN_THUMBNAIL_URI)
        return ResumeItem(
            key = key,
            packageName = pkg,
            title = title,
            subtitle = subtitle(
                row.string(WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER),
                row.string(WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER),
                row.string(WatchNextPrograms.COLUMN_EPISODE_TITLE),
            ),
            posterUri = poster ?: thumb,
            heroUri = thumb ?: poster,
            intentUri = row.string(WatchNextPrograms.COLUMN_INTENT_URI),
            positionMs = row.long(WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS)?.coerceAtLeast(0) ?: 0,
            durationMs = row.long(WatchNextPrograms.COLUMN_DURATION_MILLIS)?.coerceAtLeast(0) ?: 0,
            lastEngagementMs = row.long(WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS) ?: 0,
        )
    }

    /** A preview channel, or null unless the row is TYPE_PREVIEW with an id and package. Browsable is ignored. */
    fun toChannelInfo(row: Row): ChannelInfo? {
        if (row.string(Channels.COLUMN_TYPE) != Channels.TYPE_PREVIEW) return null
        val id = row.long(ID) ?: return null
        val pkg = row.string(PACKAGE) ?: return null
        return ChannelInfo(id = id, packageName = pkg, name = row.string(Channels.COLUMN_DISPLAY_NAME) ?: "")
    }

    /** A preview programme, or null when the row is not browsable or lacks a package, id or title. */
    fun toProgramItem(row: Row): ProgramItem? {
        if (!isBrowsable(row, PreviewPrograms.COLUMN_BROWSABLE)) return null
        val pkg = row.string(PACKAGE) ?: return null
        val title = row.string(PreviewPrograms.COLUMN_TITLE) ?: return null
        val key = key(row, pkg, PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID) ?: return null
        val poster = row.string(PreviewPrograms.COLUMN_POSTER_ART_URI)
        val thumb = row.string(PreviewPrograms.COLUMN_THUMBNAIL_URI)
        // The aspect follows the picture actually used.
        val aspectColumn =
            if (poster != null || thumb == null) PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO
            else PreviewPrograms.COLUMN_THUMBNAIL_ASPECT_RATIO
        return ProgramItem(
            key = key,
            packageName = pkg,
            title = title,
            subtitle = subtitle(
                row.string(PreviewPrograms.COLUMN_SEASON_DISPLAY_NUMBER),
                row.string(PreviewPrograms.COLUMN_EPISODE_DISPLAY_NUMBER),
                row.string(PreviewPrograms.COLUMN_EPISODE_TITLE),
            ),
            posterUri = poster ?: thumb,
            aspect = aspect(row.long(aspectColumn)),
            intentUri = row.string(PreviewPrograms.COLUMN_INTENT_URI),
        )
    }

    /** Width/height for a TvContract ASPECT_RATIO_* constant; 16:9 when unknown or missing. */
    fun aspect(constant: Long?): Float = when (constant?.toInt()) {
        PreviewPrograms.ASPECT_RATIO_16_9 -> 1.78f
        PreviewPrograms.ASPECT_RATIO_3_2 -> 1.5f
        PreviewPrograms.ASPECT_RATIO_4_3 -> 1.33f
        PreviewPrograms.ASPECT_RATIO_1_1 -> 1f
        PreviewPrograms.ASPECT_RATIO_2_3 -> 0.67f
        ASPECT_RATIO_MOVIE_POSTER -> 0.69f
        else -> ASPECT_UNKNOWN
    }

    /** "S1 E2 · Title", from whichever parts exist; null when none do. */
    fun subtitle(season: String?, episode: String?, episodeTitle: String?): String? {
        val number = listOfNotNull(season?.let { "S$it" }, episode?.let { "E$it" }).joinToString(" ")
        return listOfNotNull(number.ifEmpty { null }, episodeTitle).joinToString(" · ").ifEmpty { null }
    }

    /** Maps every row, skipping rows that map to null or throw (a malformed row never costs the others). */
    fun <T : Any> mapRows(rows: Sequence<Row>, map: (Row) -> T?): List<T> {
        val out = ArrayList<T>()
        for (row in rows) {
            try {
                map(row)?.let(out::add)
            } catch (e: Exception) {
                // Skipped: wrong type or a broken row. The caller logs counts.
            }
        }
        return out
    }

    fun resumeItemsFrom(rows: Sequence<Row>): List<ResumeItem> = mapRows(rows, ::toResumeItem)

    fun channelsFrom(rows: Sequence<Row>): List<ChannelInfo> = mapRows(rows, ::toChannelInfo)

    /**
     * A channel's programmes in the app's order: by weight, highest first, when the app sets one (rows without a
     * weight after those with one), otherwise as published; at most [limit].
     */
    fun programsFrom(rows: Sequence<Row>, limit: Int): List<ProgramItem> {
        if (limit <= 0) return emptyList()
        val weighted = mapRows(rows) { row ->
            toProgramItem(row)?.let { it to row.long(PreviewPrograms.COLUMN_WEIGHT) }
        }
        val ordered = if (weighted.any { it.second != null }) {
            weighted.sortedWith(compareByDescending<Pair<ProgramItem, Long?>, Long?>(nullsFirst()) { it.second })
        } else {
            weighted
        }
        return ordered.asSequence().map { it.first }.distinctBy { it.key }.take(limit).toList()
    }

    private fun isBrowsable(row: Row, column: String): Boolean = row.long(column)?.let { it != 0L } ?: true

    /** "<package>/<internal_provider_id or _id>", or null when neither id exists. */
    private fun key(row: Row, pkg: String, internalIdColumn: String): String? {
        val id = row.string(internalIdColumn) ?: row.long(ID)?.toString() ?: return null
        return "$pkg/$id"
    }

    /** Non-blank text; numbers are accepted as text (display numbers are sometimes stored as integers). */
    private fun Row.string(column: String): String? = when (val v = get(column)) {
        is String -> v.trim().ifEmpty { null }
        is Long, is Int, is Short, is Byte -> v.toString()
        else -> null
    }

    /** A whole number; numeric text is accepted, anything else is missing. */
    private fun Row.long(column: String): Long? = when (val v = get(column)) {
        is Long -> v
        is Int -> v.toLong()
        is Short -> v.toLong()
        is Byte -> v.toLong()
        is Double -> if (v.isFinite()) v.toLong() else null
        is Float -> if (v.isFinite()) v.toLong() else null
        is String -> v.trim().toLongOrNull()
        else -> null
    }
}
