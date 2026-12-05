package com.abisheik.den.ui.tiles

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.Recents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Opens an app from a tile and records it in Recents (on IO). A failed launch says it isn't available. */
object OpenApp {
    fun open(activity: Activity, scope: CoroutineScope, app: AppEntry) {
        val den = activity.application as DenApp
        val opened = try {
            activity.startActivity(den.apps.launchIntent(app))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
        if (!opened) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch(Dispatchers.IO) {
            runCatching { den.store.update { it.copy(recents = Recents.record(it.recents, app.packageName)) } }
        }
    }
}
