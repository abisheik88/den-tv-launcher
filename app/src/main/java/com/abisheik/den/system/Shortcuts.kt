package com.abisheik.den.system

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import com.abisheik.den.R

/** The TV's own settings pages the top bar opens. */
object Shortcuts {
    /** Google TV's "Remotes and accessories" page, as its Settings opens it (verified on the BRAVIA BF1). */
    const val ACCESSORIES_SLICE = "content://com.android.tv.settings.accessories.sliceprovider/general"

    /** SystemUI's "start the screensaver now" activity. */
    val SCREENSAVER = ComponentName("com.android.systemui", "com.android.systemui.Somnambulator")

    /** Starts the TV's screensaver now. True when it started. */
    fun startScreensaver(context: Context): Boolean = tryStart(context, Intent(Intent.ACTION_MAIN).setComponent(SCREENSAVER))

    fun wifi(context: Context) = settingsPage(context, Intent(Settings.ACTION_WIFI_SETTINGS))

    /** TV Settings' "Select your Wi-Fi network" picker: every nearby network down the right side. */
    const val WIFI_PICKER = "com.android.net.wifi.SETUP_WIFI_NETWORK"

    /** Opens the Wi-Fi picker, or the Wi-Fi settings page if this TV has no picker. */
    fun wifiPicker(context: Context) {
        if (!tryStart(context, Intent(WIFI_PICKER).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))) wifi(context)
    }

    fun settings(context: Context) = settingsPage(context, Intent(Settings.ACTION_SETTINGS))

    /** Android's Bluetooth settings; Google TV has no screen for that action, so its accessories page instead. */
    fun bluetooth(context: Context) {
        if (!tryStart(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))) {
            settingsPage(context, Intent("android.settings.SLICE_SETTINGS").putExtra("slice_uri", ACCESSORIES_SLICE))
        }
    }

    /**
     * Opens a TV Settings page as the root of a fresh Settings task, so Back returns straight to Den instead of
     * walking through pages left over from an earlier visit to Settings.
     */
    fun settingsPage(context: Context, intent: Intent) = start(context, intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))

    /** True when an activity took the intent. */
    fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /** Starts the intent, or says it isn't available. */
    fun start(context: Context, intent: Intent) {
        if (!tryStart(context, intent)) Toast.makeText(context, R.string.not_available, Toast.LENGTH_SHORT).show()
    }
}
