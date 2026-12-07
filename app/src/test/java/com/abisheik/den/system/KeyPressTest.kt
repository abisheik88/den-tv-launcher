package com.abisheik.den.system

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_HOME
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPressTest {
    @Test fun keyPressNeedsItsOwnPress() {
        val back = KeyPress(KEYCODE_BACK)
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = false)) // pressed in another app
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_DOWN, 0, canceled = false))
        assertTrue(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = false))
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = false)) // only once
    }

    @Test fun keyPressIgnoresCancelledResetAndOtherKeys() {
        val back = KeyPress(KEYCODE_BACK)
        back.onKey(KEYCODE_BACK, ACTION_DOWN, 0, canceled = false)
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = true))
        back.onKey(KEYCODE_BACK, ACTION_DOWN, 0, canceled = false)
        back.reset()
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = false))
        back.onKey(KEYCODE_BACK, ACTION_DOWN, 0, canceled = false)
        assertFalse(back.onKey(KEYCODE_HOME, ACTION_UP, 0, canceled = false))
        assertFalse(back.onKey(KEYCODE_BACK, ACTION_DOWN, 4, canceled = false)) // repeats keep the press
        assertTrue(back.onKey(KEYCODE_BACK, ACTION_UP, 0, canceled = false))
    }
}
