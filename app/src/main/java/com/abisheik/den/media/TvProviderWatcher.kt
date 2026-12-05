package com.abisheik.den.media

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.media.tv.TvContract
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Calls [onChange] on the main thread, debounced to 500 ms, when any app writes to the TV provider, between
 * [start] and [stop]. Owned by the "TV provider data" task.
 */
class TvProviderWatcher(private val context: Context, private val onChange: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val fire = Runnable { if (started) onChange() }
    private var started = false

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            // Trailing debounce: a burst of writes (an app republishing a channel) gives one call.
            handler.removeCallbacks(fire)
            handler.postDelayed(fire, DEBOUNCE_MS)
        }
    }

    /** Call on the main thread. Idempotent. */
    fun start() {
        if (started) return
        try {
            context.contentResolver.registerContentObserver(BASE_URI, true, observer)
            started = true
        } catch (e: Exception) {
            // Provider missing or not visible: no live refresh; Home still re-queries in onStart.
            Log.w(PROVIDER_TAG, "observer not registered (${e.javaClass.simpleName})")
        }
    }

    /** Call on the main thread. Idempotent; drops a pending call. */
    fun stop() {
        handler.removeCallbacks(fire)
        if (!started) return
        started = false
        context.contentResolver.unregisterContentObserver(observer)
    }

    private companion object {
        const val DEBOUNCE_MS = 500L
        val BASE_URI: Uri = Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(TvContract.AUTHORITY).build()
    }
}
