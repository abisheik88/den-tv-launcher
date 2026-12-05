package com.abisheik.den.system

import android.view.KeyEvent

/** Remote buttons Den answers itself. */
object RemoteKeys {
    /**
     * The standard Settings key, or scancode 479. On this BRAVIA the remote's gear button never reaches apps: it arrives
     * as KEYCODE_NOTIFICATION (83), which the system's global-key policy sends only to Google TV's home (launcherx,
     * disabled). Kept for remotes and firmware that do deliver a Settings key.
     */
    const val GEAR_SCANCODE = 479

    fun isSettingsKey(keyCode: Int, scanCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_SETTINGS || scanCode == GEAR_SCANCODE
}
