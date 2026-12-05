package com.abisheik.den.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelRulesTest {
    @Test fun continueWatchingChannels() {
        assertTrue(ChannelRules.isContinueWatching("Continue Watching"))
        assertTrue(ChannelRules.isContinueWatching("  keep   watching "))
        assertTrue(ChannelRules.isContinueWatching("Up Next"))
        assertFalse(ChannelRules.isContinueWatching("Top Picks For You"))
        assertFalse(ChannelRules.isContinueWatching("Most Popular"))
        assertFalse(ChannelRules.isContinueWatching("My new videos"))
    }
}
