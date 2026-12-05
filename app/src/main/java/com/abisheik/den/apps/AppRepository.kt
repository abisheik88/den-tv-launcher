package com.abisheik.den.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** Lists launchable apps and builds their launch intents. [load] does PackageManager IPC: call it off the main thread. */
class AppRepository(private val context: Context) {
    private val pm: PackageManager = context.packageManager

    /** TV (leanback) entries first; phone-style launcher entries only for apps without a TV entry. Alphabetical. */
    fun load(): List<AppEntry> {
        val found = LinkedHashMap<String, AppEntry>()
        collect(Intent.CATEGORY_LEANBACK_LAUNCHER, leanback = true, into = found)
        collect(Intent.CATEGORY_LAUNCHER, leanback = false, into = found)
        return found.values.sortedBy { it.label.lowercase() }
    }

    private fun collect(category: String, leanback: Boolean, into: MutableMap<String, AppEntry>) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        for (info in pm.queryIntentActivities(intent, 0)) {
            val activity = info.activityInfo ?: continue
            val pkg = activity.packageName
            if (pkg == context.packageName || pkg in into) continue
            into[pkg] = AppEntry(
                packageName = pkg,
                label = info.loadLabel(pm).toString().trim(),
                component = ComponentName(pkg, activity.name).flattenToString(),
                leanback = leanback,
                userInstalled = (activity.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0,
            )
        }
    }

    fun launchIntent(app: AppEntry): Intent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(if (app.leanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName.unflattenFromString(app.component))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
