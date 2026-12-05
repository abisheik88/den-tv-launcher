package com.abisheik.den.system

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkLabelTest {
    @Test fun labels() {
        assertEquals("Home Net", NetworkLabel.of(Transport.WIFI, "\"Home Net\""))
        assertEquals("Wi-Fi", NetworkLabel.of(Transport.WIFI, "<unknown ssid>"))
        assertEquals("Wi-Fi", NetworkLabel.of(Transport.WIFI, null))
        assertEquals("Ethernet", NetworkLabel.of(Transport.ETHERNET, null))
        assertEquals("Offline", NetworkLabel.of(Transport.NONE, "x"))
    }
}
