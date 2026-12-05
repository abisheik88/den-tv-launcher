package com.abisheik.den.ui.home

import com.abisheik.den.ui.home.HeroRules.Focus
import com.abisheik.den.ui.home.OpenMedia.Choice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroAndOpenMediaTest {
    // ---- Hero expand / collapse ----

    @Test fun heroExpandsOnContinueWatchingAndTheTopBar() {
        assertTrue(HeroRules.expanded(Focus.RESUME_ROW, current = false))
        assertTrue(HeroRules.expanded(Focus.BAR, current = false))
    }

    @Test fun heroCollapsesOnRowsBelow() {
        assertFalse(HeroRules.expanded(Focus.OTHER_ROW, current = true))
    }

    @Test fun heroKeepsItsStateWhenFocusIsNowhereHomeOwns() {
        assertTrue(HeroRules.expanded(Focus.NONE, current = true))
        assertFalse(HeroRules.expanded(Focus.NONE, current = false))
    }

    // ---- Which intent opens a media item ----

    @Test fun deepLinkInsideThePublishingAppComesFirst() {
        assertEquals(Choice.DEEP_LINK_IN_APP, OpenMedia.choose(parsed = true, resolvesInApp = true, resolves = true, appLaunchable = true))
    }

    @Test fun deepLinkAsPublishedWhenItOnlyResolvesThatWay() {
        assertEquals(Choice.DEEP_LINK, OpenMedia.choose(parsed = true, resolvesInApp = false, resolves = true, appLaunchable = true))
        assertEquals(Choice.DEEP_LINK, OpenMedia.choose(parsed = true, resolvesInApp = false, resolves = true, appLaunchable = false))
    }

    @Test fun theAppWhenTheLinkIsMissingBrokenOrUnresolved() {
        assertEquals(Choice.APP, OpenMedia.choose(parsed = false, resolvesInApp = false, resolves = false, appLaunchable = true))
        assertEquals(Choice.APP, OpenMedia.choose(parsed = true, resolvesInApp = false, resolves = false, appLaunchable = true))
    }

    @Test fun nothingWhenNeitherOpens() {
        assertEquals(Choice.NONE, OpenMedia.choose(parsed = false, resolvesInApp = false, resolves = false, appLaunchable = false))
        assertEquals(Choice.NONE, OpenMedia.choose(parsed = true, resolvesInApp = false, resolves = false, appLaunchable = false))
    }

    @Test fun anUnparsedLinkNeverCountsAsResolving() {
        assertEquals(Choice.APP, OpenMedia.choose(parsed = false, resolvesInApp = true, resolves = true, appLaunchable = true))
    }
}
