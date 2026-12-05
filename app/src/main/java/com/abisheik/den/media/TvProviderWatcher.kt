package com.abisheik.den.media

import android.content.Context

/**
 * Calls [onChange] on the main thread, debounced to 500 ms, when any app writes to the TV provider, between
 * [start] and [stop]. Owned by the "TV provider data" task.
 */
class TvProviderWatcher(private val context: Context, private val onChange: () -> Unit) {
    fun start() {}
    fun stop() {}
}
