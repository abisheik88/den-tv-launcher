package com.abisheik.den.system

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_HOME
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import com.abisheik.den.system.HomeHold.Step.NONE
import com.abisheik.den.system.HomeHold.Step.START_TIMER
import com.abisheik.den.system.HomeHold.Step.STOP_TIMER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHoldTest {
    @Test fun holdIsTwoSeconds() = assertEquals(2000L, HomeHold().holdMs)

    @Test fun homePressStartsAndReleaseStopsTheTimer() {
        val hold = HomeHold()
        assertEquals(START_TIMER, hold.onKey(KEYCODE_HOME, ACTION_DOWN, 0))
        assertEquals(STOP_TIMER, hold.onKey(KEYCODE_HOME, ACTION_UP, 0))
    }

    @Test fun repeatsWhileHeldDoNotRestartTheTimer() {
        val hold = HomeHold()
        hold.onKey(KEYCODE_HOME, ACTION_DOWN, 0)
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_DOWN, 1))
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_DOWN, 7))
    }

    @Test fun otherKeysAreIgnored() {
        val hold = HomeHold()
        assertEquals(NONE, hold.onKey(KEYCODE_VOLUME_UP, ACTION_DOWN, 0))
        assertEquals(NONE, hold.onKey(KEYCODE_VOLUME_UP, ACTION_DOWN, 3))
        assertEquals(NONE, hold.onKey(KEYCODE_VOLUME_UP, ACTION_UP, 0))
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_UP, 0)) // a release without a press seen here
    }

    @Test fun anotherButtonDuringTheHoldCancelsIt() {
        val hold = HomeHold()
        hold.onKey(KEYCODE_HOME, ACTION_DOWN, 0)
        assertEquals(STOP_TIMER, hold.onKey(KEYCODE_DPAD_CENTER, ACTION_DOWN, 0))
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_UP, 0))
    }

    @Test fun afterFiringTheReleaseDoesNothing() {
        val hold = HomeHold()
        hold.onKey(KEYCODE_HOME, ACTION_DOWN, 0)
        hold.fired()
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_DOWN, 20))
        assertEquals(NONE, hold.onKey(KEYCODE_HOME, ACTION_UP, 0))
        assertEquals(START_TIMER, hold.onKey(KEYCODE_HOME, ACTION_DOWN, 0)) // the next press works again
    }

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
