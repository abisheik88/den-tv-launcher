package com.abisheik.den.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelTitleTest {
    @Test fun names() {
        assertEquals("JioHotstar · Top Picks For You", ChannelTitle.of("JioHotstar", "Top Picks For You"))
        assertEquals("Prime Video", ChannelTitle.of("Prime Video", "Prime Video"))
        assertEquals("BROWSER", ChannelTitle.of("BROWSER", " browser "))
        assertEquals("VLC", ChannelTitle.of("VLC", "  "))
    }
}
