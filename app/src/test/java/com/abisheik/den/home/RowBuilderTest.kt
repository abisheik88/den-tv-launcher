package com.abisheik.den.home

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.media.ChannelInfo
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.store.AppGroup
import com.abisheik.den.store.StoreData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowBuilderTest {
    private fun app(pkg: String, label: String = pkg) = AppEntry(pkg, label, "$pkg/.Main", leanback = true, userInstalled = true)
    private fun resume(key: String, pkg: String = "yt", t: Long = 1) =
        ResumeItem(key, pkg, key, null, null, null, null, 0, 0, t)
    private fun program(key: String) = ProgramItem(key, "yt", key, null, null, 1.78f, null)

    private val apps = listOf(app("yt", "YouTube"), app("prime", "Prime"), app("vlc", "VLC"), app("a", "Alpha"), app("m", "Music"))
    private val data = StoreData(dock = listOf("yt", "missing", "prime"))

    @Test fun yourAppsFollowsDockAndSkipsMissing() {
        val rows = RowBuilder.build(apps, data)
        val yours = rows.first { it.id == RowBuilder.YOUR_APPS } as AppsRow
        assertEquals(listOf("yt", "prime"), yours.apps.map { it.packageName })
    }

    @Test fun yourAppsIsDockThenPinsAndNeverRecents() {
        val rows = RowBuilder.build(apps, data.copy(pinned = listOf("vlc", "prime"), recents = listOf("m", "a")))
        val yours = rows.first { it.id == RowBuilder.YOUR_APPS } as AppsRow
        assertEquals(listOf("yt", "prime", "vlc"), yours.apps.map { it.packageName })
    }

    @Test fun allAppsIsTheRestAlphabeticalWithTheGridTile() {
        val all = RowBuilder.build(apps, data).last() as AppsRow
        assertEquals(RowBuilder.ALL_APPS, all.id)
        assertEquals(listOf("a", "m", "vlc"), all.apps.map { it.packageName })
        assertTrue(all.allAppsTile)
    }

    @Test fun hiddenAppsAreNowhere() {
        val rows = RowBuilder.build(apps, data.copy(hidden = setOf("yt", "vlc")))
        val pkgs = rows.filterIsInstance<AppsRow>().flatMap { r -> r.apps.map { it.packageName } }
        assertTrue("yt" !in pkgs && "vlc" !in pkgs)
        assertEquals(listOf("a", "m", "prime"), RowBuilder.grid(apps, data.copy(hidden = setOf("yt", "vlc"))).map { it.packageName })
    }

    @Test fun allAppsRowCappedWithRoomForTheTile() {
        val many = (1..40).map { app("p%02d".format(it)) }
        val all = RowBuilder.build(many, StoreData(dock = emptyList())).last() as AppsRow
        assertEquals(RowBuilder.MAX_ITEMS - 1, all.apps.size)
    }

    @Test fun rowOrderIsContinueYourAppsChannelsGroupsAll() {
        val channel = ChannelInfo(5, "yt", "Recommended")
        val rows = RowBuilder.build(
            apps,
            data.copy(groups = listOf(AppGroup("Fun", listOf("vlc"))), enabledChannels = setOf(5), showContinueWatching = true),
            resume = listOf(resume("r1")),
            channels = listOf(ChannelPrograms(channel, listOf(program("x"))), ChannelPrograms(ChannelInfo(6, "yt", "Off"), listOf(program("y")))),
        )
        assertEquals(listOf(RowBuilder.CONTINUE, RowBuilder.YOUR_APPS, "channel:5", "group:Fun", RowBuilder.ALL_APPS), rows.map { it.id })
    }

    @Test fun continueWatchingIsOffByDefault() {
        val rows = RowBuilder.build(apps, StoreData(), resume = listOf(resume("a")))
        assertTrue(rows.none { it is ResumeRow })
    }

    @Test fun continueWatchingSkipsAppsTheUserTurnedOff() {
        val items = listOf(resume("a", pkg = "cr", t = 3), resume("b", pkg = "yt", t = 2))
        val rows = RowBuilder.build(apps, data.copy(showContinueWatching = true, resumeHiddenApps = setOf("cr")), resume = items)
        assertEquals(listOf("b"), (rows.first() as ResumeRow).items.map { it.key })
    }

    @Test fun crunchyrollIsOffByDefault() {
        assertTrue("com.crunchyroll.crunchyroid" in StoreData().resumeHiddenApps)
    }

    @Test fun emptyRowsAreNotShown() {
        val rows = RowBuilder.build(apps, StoreData(dock = emptyList()), channels = listOf(ChannelPrograms(ChannelInfo(5, "yt", "R"), emptyList())))
        assertEquals(listOf(RowBuilder.ALL_APPS), rows.map { it.id })
    }
}
