package com.abisheik.den.media

import android.content.Context
import android.database.Cursor
import android.media.tv.TvContract
import android.net.Uri
import android.util.Log

/** Watch Next from content://android.media.tv/watch_next_program. Owned by the "TV provider data" task. */
class TvProviderWatchNext(private val context: Context) : WatchNextSource {
    override fun load(): List<ResumeItem> =
        queryProvider(context, TvContract.WatchNextPrograms.CONTENT_URI, ProviderMapping.WATCH_NEXT_PROJECTION, "watch_next") {
            ProviderMapping.resumeItemsFrom(it)
        }.also { items -> logCounts("watch_next", items.groupingBy { it.packageName }.eachCount()) }
}

internal const val PROVIDER_TAG = "DenTvProvider"

/**
 * Runs one query with [projection] and no selection (the provider filters by the caller's permission) and hands the
 * rows to [map]. Never throws: a missing provider, a SecurityException or any other failure gives an empty list.
 * Call off the main thread.
 */
internal fun <T> queryProvider(
    context: Context,
    uri: Uri,
    projection: Array<String>,
    label: String,
    map: (Sequence<ProviderMapping.Row>) -> List<T>,
): List<T> = try {
    context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        val out = map(cursor.rows())
        Log.d(PROVIDER_TAG, "$label: ${cursor.count} rows, ${out.size} kept")
        out
    } ?: emptyList()
} catch (e: Exception) {
    Log.w(PROVIDER_TAG, "$label: query failed (${e.javaClass.simpleName})")
    emptyList()
}

/** Debug log of item counts per package. Never titles, ids or URIs. */
internal fun logCounts(label: String, perPackage: Map<String, Int>) {
    Log.d(PROVIDER_TAG, "$label per package: $perPackage")
}

/** The cursor's rows, in order. Each [ProviderMapping.Row] reads the cursor's current position, so map it at once. */
private fun Cursor.rows(): Sequence<ProviderMapping.Row> {
    val row = CursorRow(this)
    return sequence {
        moveToPosition(-1)
        while (moveToNext()) yield(row)
    }
}

private class CursorRow(private val cursor: Cursor) : ProviderMapping.Row {
    private val indices = HashMap<String, Int>()

    override fun get(column: String): Any? {
        val i = indices.getOrPut(column) { cursor.getColumnIndex(column) }
        if (i < 0) return null
        return when (cursor.getType(i)) {
            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
            Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
            else -> null // FIELD_TYPE_NULL, or a blob where Den expects none
        }
    }
}
