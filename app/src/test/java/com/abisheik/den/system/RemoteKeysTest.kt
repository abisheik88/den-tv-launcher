package com.abisheik.den.system

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteKeysTest {
    @Test fun gearAndSettingsKeys() {
        assertTrue(RemoteKeys.isSettingsKey(KeyEvent.KEYCODE_UNKNOWN, 479))
        assertTrue(RemoteKeys.isSettingsKey(KeyEvent.KEYCODE_SETTINGS, 0))
        assertFalse(RemoteKeys.isSettingsKey(KeyEvent.KEYCODE_VOLUME_UP, 115))
    }
}
