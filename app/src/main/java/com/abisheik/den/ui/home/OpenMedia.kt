package com.abisheik.den.ui.home

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.home.Recents
import com.abisheik.den.system.Shortcuts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Opens a Continue watching item or a programme: its deep link (`intent_uri`, parsed with URI_INTENT_SCHEME), else the
 * publishing app's TV launch intent. The PackageManager checks run on IO; the opened app is recorded in Recents.
 */
object OpenMedia {
    enum class Choice {
        /** The deep link, kept inside the publishing app (it named no app or component itself). */
        DEEP_LINK_IN_APP,

        /** The deep link as published. */
        DEEP_LINK,

        /** The publishing app's own launch intent. */
        APP,

        /** Nothing can open it. */
        NONE,
    }

    /**
     * Which intent to start. [parsed]: the URI parsed; [resolvesInApp]: the link resolves with the publisher's package
     * set (only tried when it names no package or component); [resolves]: it resolves as published; [appLaunchable]:
     * the publisher has a launch intent.
     */
    fun choose(parsed: Boolean, resolvesInApp: Boolean, resolves: Boolean, appLaunchable: Boolean): Choice = when {
        parsed && resolvesInApp -> Choice.DEEP_LINK_IN_APP
        parsed && resolves -> Choice.DEEP_LINK
        appLaunchable -> Choice.APP
        else -> Choice.NONE
    }

    fun open(activity: Activity, scope: CoroutineScope, packageName: String, intentUri: String?) {
        val den = activity.application as DenApp
        scope.launch {
            val pm = activity.packageManager
            val (deepLink, app) = withContext(Dispatchers.IO) { pick(pm, packageName, intentUri) }
            // A deep link that resolves can still refuse to start (not exported, a permission): then the app.
            val opened = (deepLink != null && Shortcuts.tryStart(activity, deepLink)) ||
                (app != null && Shortcuts.tryStart(activity, app))
            if (!opened) {
                Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show()
                return@launch
            }
            withContext(Dispatchers.IO) {
                runCatching { den.store.update { it.copy(recents = Recents.record(it.recents, packageName)) } }
            }
        }
    }

    /** The deep link to try first (or null) and the app launch intent to fall back on (or null). Call off main. */
    private fun pick(pm: PackageManager, packageName: String, intentUri: String?): Pair<Intent?, Intent?> {
        val parsed = intentUri?.takeIf { it.isNotBlank() }?.let {
            runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull()
        }
        val inApp = parsed?.takeIf { it.component == null && it.`package` == null }?.let { Intent(it).setPackage(packageName) }
        val resolvesInApp = inApp != null && resolves(pm, inApp)
        val resolves = parsed != null && !resolvesInApp && resolves(pm, parsed)
        val app = launchIntent(pm, packageName)
        val deepLink = when (choose(parsed != null, resolvesInApp, resolves, app != null)) {
            Choice.DEEP_LINK_IN_APP -> inApp
            Choice.DEEP_LINK -> parsed
            Choice.APP, Choice.NONE -> null
        }
        return deepLink?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to app
    }

    private fun resolves(pm: PackageManager, intent: Intent): Boolean =
        runCatching { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)

    private fun launchIntent(pm: PackageManager, packageName: String): Intent? =
        runCatching { pm.getLeanbackLaunchIntentForPackage(packageName) ?: pm.getLaunchIntentForPackage(packageName) }
            .getOrNull()
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
