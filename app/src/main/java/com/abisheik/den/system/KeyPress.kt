package com.abisheik.den.system

import android.view.KeyEvent

/** Pairs a key's release with a press seen on this screen, so a release left over from another app is ignored. */
class KeyPress(private val keyCode: Int) {
    private var pressed = false

    /** True on the release that completes a press seen here. */
    fun onKey(keyCode: Int, action: Int, repeatCount: Int, canceled: Boolean): Boolean {
        if (keyCode != this.keyCode) return false
        return when (action) {
            KeyEvent.ACTION_DOWN -> { if (repeatCount == 0) pressed = true; false }
            KeyEvent.ACTION_UP -> (pressed && !canceled).also { pressed = false }
            else -> false
        }
    }

    fun reset() { pressed = false }
}
