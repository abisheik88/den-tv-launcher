package com.abisheik.den.ui.posters

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.AppsRow
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.home.ResumeRow
import com.abisheik.den.media.ChannelInfo
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PosterRulesTest {
    private fun resume(key: String, subtitle: String? = null, position: Long = 0, duration: Long = 0) = ResumeItem(
        key = key, packageName = "com.nuvio.tv", title = "Title $key", subtitle = subtitle, posterUri = null,
        heroUri = null, intentUri = null, positionMs = position, durationMs = duration, lastEngagementMs = 1,
    )

    private fun program(key: String, aspect: Float = 1.78f) =
        ProgramItem(key, "com.stremio.one", "Programme $key", null, null, aspect, null)

    // ---- App row titles ----

    @Test fun programsTitleJoinsAppLabelAndChannelName() {
        assertEquals("Prime Video · Recommended", PosterRules.programsTitle("Prime Video", "Recommended"))
    }

    @Test fun programsTitleIsTheLabelAloneWhenTheNameIsBlankOrTheSame() {
        assertEquals("Crunchyroll", PosterRules.programsTitle("Crunchyroll", ""))
        assertEquals("Crunchyroll", PosterRules.programsTitle("Crunchyroll", "   "))
        assertEquals("VLC", PosterRules.programsTitle("VLC", "vlc"))
    }

    @Test fun programsTitleFallsBackToTheChannelNameWithoutAnAppLabel() {
        assertEquals("Recommended", PosterRules.programsTitle(null, "Recommended"))
        assertEquals("Recommended", PosterRules.programsTitle(" ", "Recommended"))
    }

    // ---- Card width ----

    @Test fun widthKeepsThe169CardForLandscapeAndSquarePictures() {
        assertEquals(368, PosterRules.width(1.78f, 368, 208))
        assertEquals(368, PosterRules.width(1.5f, 368, 208))
        assertEquals(368, PosterRules.width(1.33f, 368, 208))
        assertEquals(368, PosterRules.width(1f, 368, 208))
    }

    @Test fun widthNarrowsPortraitPostersToTheRowHeight() {
        assertEquals(139, PosterRules.width(0.67f, 368, 208))
        assertEquals(144, PosterRules.width(1f / 1.441f, 368, 208))
    }

    @Test fun widthTreatsAnUnknownAspectAs169() {
        assertEquals(368, PosterRules.width(0f, 368, 208))
        assertEquals(368, PosterRules.width(-1f, 368, 208))
    }

    // ---- Time left ----

    @Test fun minutesLeftText() {
        assertNull(PosterRules.minutesLeftText(null))
        assertEquals("Less than 1 min left", PosterRules.minutesLeftText(0))
        assertEquals("1 min left", PosterRules.minutesLeftText(1))
        assertEquals("12 min left", PosterRules.minutesLeftText(12))
        assertEquals("59 min left", PosterRules.minutesLeftText(59))
        assertEquals("1 h left", PosterRules.minutesLeftText(60))
        assertEquals("1 h 5 min left", PosterRules.minutesLeftText(65))
        assertEquals("2 h 30 min left", PosterRules.minutesLeftText(150))
    }

    @Test fun detailPrefersTheEpisodeLineThenTheTimeLeft() {
        assertEquals("S1 E3 · Pilot", PosterRules.detail(resume("a", "S1 E3 · Pilot", 60_000, 1_000_000)))
        assertEquals("12 min left", PosterRules.detail(resume("a", null, 600_000, 1_320_000)))
        assertEquals("12 min left", PosterRules.detail(resume("a", "  ", 600_000, 1_320_000)))
        assertNull(PosterRules.detail(resume("a")))
    }

    // ---- The permission card ----

    @Test fun withoutListingsPermissionContinueWatchingIsOnePromptRowOnTop() {
        val apps = AppsRow("your_apps", "Your apps", listOf(AppEntry("p", "P", "p/.A", true, true)))
        val rows = PosterRules.withListingsPrompt(listOf(apps), granted = false)
        assertEquals(2, rows.size)
        assertEquals(ResumeRow(emptyList()), rows[0])
        assertEquals(listOf(Poster.AllowListings), Poster.listFor(rows[0]))
    }

    @Test fun withListingsPermissionRowsAreUnchanged() {
        val rows = listOf(AppsRow("your_apps", "Your apps", emptyList()))
        assertSame(rows, PosterRules.withListingsPrompt(rows, granted = true))
    }

    // ---- Cards ----

    @Test fun cardsAreOnePerKeyInOrder() {
        val row = ResumeRow(listOf(resume("b"), resume("a"), resume("b")))
        assertEquals(listOf("r:b", "r:a"), Poster.listFor(row).map { it.key })
        val channel = ProgramsRow(ChannelInfo(7, "com.stremio.one", "Popular"), listOf(program("x"), program("x")))
        assertEquals(listOf("p:x"), Poster.listFor(channel).map { it.key })
    }

    @Test fun fallbackColourIsOpaqueAndStablePerApp() {
        val a = PosterRules.fallbackColor("com.nuvio.tv")
        assertEquals(0xFF, a ushr 24)
        assertEquals(a, PosterRules.fallbackColor("com.nuvio.tv"))
        assertNotEquals(a, PosterRules.fallbackColor("in.startv.hotstar"))
    }

    @Test fun hsvConvertsPrimaryHues() {
        assertEquals(0xFFFF0000.toInt(), PosterRules.hsv(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), PosterRules.hsv(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), PosterRules.hsv(240f, 1f, 1f))
        assertEquals(0xFF808080.toInt(), PosterRules.hsv(42f, 0f, 0.5f))
    }
}
