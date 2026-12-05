package com.abisheik.den.ui.panels

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.abisheik.den.R
import com.abisheik.den.system.Shortcuts
import com.abisheik.den.ui.SidePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Settings pill's Quick panel. Owned by the "System panels" task. */
class QuickPanel(private val activity: Activity, private val onLauncherSettings: () -> Unit) {

    private class Entry(@StringRes val text: Int, @DrawableRes val icon: Int, val intent: () -> Intent)

    /** The TV's own pages, in Google TV's gear order. All verified to resolve on the BRAVIA BF1. */
    private val entries = listOf(
        Entry(R.string.sys_picture, R.drawable.sys_ic_picture) { Intent(Settings.ACTION_DISPLAY_SETTINGS) },
        Entry(R.string.sys_sound, R.drawable.sys_ic_sound) { Intent(Settings.ACTION_SOUND_SETTINGS) },
        Entry(R.string.sys_sound_output, R.drawable.sys_ic_sound_output) { Intent(ACTION_AUDIO_OUTPUT) },
        Entry(R.string.sys_sleep_timer, R.drawable.sys_ic_sleep_timer) { Intent(ACTION_OEM_TIMER) },
        Entry(R.string.sys_power, R.drawable.sys_ic_power) { Intent(ACTION_OEM_POWER) },
        Entry(R.string.sys_screensaver, R.drawable.sys_ic_screensaver) { Intent().setComponent(SOMNAMBULATOR) },
        Entry(R.string.sys_all_settings, R.drawable.sys_ic_settings) { Intent(Settings.ACTION_SETTINGS) },
    )

    /** Checks which pages resolve off the main thread, then shows the panel. */
    fun show() {
        if (PanelGate.busy) return
        PanelGate.busy = true
        val pm = activity.packageManager
        MainScope().launch {
            try {
                val available = withContext(Dispatchers.IO) { entries.filter { resolves(pm, it.intent()) } }
                if (activity.isFinishing || activity.isDestroyed) return@launch
                val panel = SidePanel(activity, activity.getString(R.string.sys_quick_title))
                for (entry in available) {
                    panel.row(activity.getString(entry.text), entry.icon) { Shortcuts.settingsPage(activity, entry.intent()) }
                }
                panel.row(activity.getString(R.string.sys_launcher_settings), R.drawable.sys_ic_launcher) {
                    onLauncherSettings()
                }
                panel.show()
            } finally {
                PanelGate.busy = false
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolves(pm: PackageManager, intent: Intent): Boolean = try {
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
    } catch (e: RuntimeException) {
        false
    }

    private companion object {
        const val ACTION_AUDIO_OUTPUT = "android.settings.AUDIO_OUTPUT_SETTINGS"
        const val ACTION_OEM_TIMER = "android.settings.oem.TIMER_SETTINGS"
        const val ACTION_OEM_POWER = "android.settings.oem.POWER_SETTINGS"
        val SOMNAMBULATOR = ComponentName("com.android.systemui", "com.android.systemui.Somnambulator")
    }
}
