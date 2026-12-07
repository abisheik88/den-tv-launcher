package com.abisheik.den.system

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Holding the remote's Home button for two seconds opens the TV's Wi-Fi picker, from any app.
 *
 * Android gives a held Home to Google TV's dashboard (disabled on this TV) and lets no ordinary app take it over, so
 * this accessibility service watches key presses instead. It reads no screen content, asks for no events, sends
 * nothing anywhere and never consumes a key: every press goes on to the TV untouched.
 */
class HomeHoldService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val hold = HomeHold()
    private val openPicker = Runnable {
        hold.fired()
        Shortcuts.wifiPicker(this)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        when (hold.onKey(event.keyCode, event.action, event.repeatCount)) {
            HomeHold.Step.START_TIMER -> handler.postDelayed(openPicker, hold.holdMs)
            HomeHold.Step.STOP_TIMER -> handler.removeCallbacks(openPicker)
            HomeHold.Step.NONE -> Unit
        }
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = handler.removeCallbacks(openPicker)

    override fun onDestroy() {
        handler.removeCallbacks(openPicker)
        super.onDestroy()
    }
}
