package com.abisheik.den.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowColorTest {
    @Test fun colourfulMeansSaturatedAndMidLightness() {
        assertTrue(GlowColor.colourful(floatArrayOf(25f, 0.9f, 0.5f)))   // orange
        assertTrue(GlowColor.colourful(floatArrayOf(210f, 0.8f, 0.45f))) // blue
        assertFalse(GlowColor.colourful(floatArrayOf(0f, 0f, 0.98f)))    // white
        assertFalse(GlowColor.colourful(floatArrayOf(0f, 0.05f, 0.5f)))  // grey
        assertFalse(GlowColor.colourful(floatArrayOf(240f, 0.6f, 0.05f))) // near black
    }
}
