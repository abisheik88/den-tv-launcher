package com.abisheik.den.system

import android.view.KeyEvent

/** Remote buttons Den answers itself. */
object RemoteKeys {
    /** The Sony remote's gear button: scancode 479 (HID 0x0c0586, no Android key code on this TV), or the standard
     *  Settings key on remotes that have one. */
    const val GEAR_SCANCODE = 479

    fun isSettingsKey(keyCode: Int, scanCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_SETTINGS || scanCode == GEAR_SCANCODE
}
