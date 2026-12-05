package com.abisheik.den.media

import android.content.Context

/** Watch Next from content://android.media.tv/watch_next_program. Owned by the "TV provider data" task. */
class TvProviderWatchNext(private val context: Context) : WatchNextSource {
    override fun load(): List<ResumeItem> = emptyList()
}
