package com.abisheik.den.ui.menu

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.AppsRow
import com.abisheik.den.home.RowBuilder
import com.abisheik.den.store.AppGroup
import com.abisheik.den.store.StoreData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuEditsTest {
    private val data = StoreData(
        dock = listOf("yt", "prime", "nuvio"),
        pinned = listOf("vlc"),
        hidden = setOf("old"),
        recents = listOf("music", "yt"),
        groups = listOf(AppGroup("Anime", listOf("cr", "hidden_member", "nuvio")), AppGroup("Kids", listOf("yk"))),
        enabledChannels = setOf(3L, 7L),
        dismissed = mapOf("a/1" to 10L),
    )

    // ---- Menu rows ----

    @Test fun yourAppsDockAppMenu() {
        assertEquals(
            listOf(
                AppAction.OPEN, AppAction.MOVE, AppAction.UNPIN, AppAction.ADD_TO_GROUP,
                AppAction.HIDE, AppAction.APP_INFO, AppAction.UNINSTALL,
            ),
            MenuEdits.appActions("yt", RowBuilder.YOUR_APPS, userInstalled = true, data),
        )
    }

    @Test fun recentInYourAppsCanBePinnedButNotMoved() {
        val actions = MenuEdits.appActions("music", RowBuilder.YOUR_APPS, userInstalled = false, data)
        assertFalse(AppAction.MOVE in actions)
        assertTrue(AppAction.PIN in actions)
        assertFalse(AppAction.UNPIN in actions)
        assertFalse(AppAction.UNINSTALL in actions)
    }

    @Test fun groupRowMenuMovesAndRemovesFromGroup() {
        val actions = MenuEdits.appActions("cr", "group:Anime", userInstalled = true, data)
        assertTrue(AppAction.MOVE in actions)
        assertTrue(AppAction.REMOVE_FROM_GROUP in actions)
        assertTrue(AppAction.PIN in actions)
    }

    @Test fun allAppsRowNeitherMovesNorRemovesFromGroup() {
        val actions = MenuEdits.appActions("cr", RowBuilder.ALL_APPS, userInstalled = false, data)
        assertFalse(AppAction.MOVE in actions)
        assertFalse(AppAction.REMOVE_FROM_GROUP in actions)
        assertEquals(AppAction.OPEN, actions.first())
        assertEquals(AppAction.APP_INFO, actions.last())
    }

    @Test fun groupNameFromRowId() {
        assertEquals("Anime", MenuEdits.groupName("group:Anime"))
        assertEquals("a:b", MenuEdits.groupName("group:a:b"))
        assertNull(MenuEdits.groupName(RowBuilder.YOUR_APPS))
        assertNull(MenuEdits.groupName("channel:3"))
    }

    // ---- Pin, unpin, hide ----

    @Test fun pinAppendsAfterPinned() {
        assertEquals(listOf("vlc", "music"), MenuEdits.pin(data, "music").pinned)
    }

    @Test fun pinningADockOrPinnedAppChangesNothing() {
        assertSame(data, MenuEdits.pin(data, "yt"))
        assertSame(data, MenuEdits.pin(data, "vlc"))
    }

    @Test fun unpinRemovesFromPinned() {
        val next = MenuEdits.unpin(data, "vlc")
        assertEquals(emptyList<String>(), next.pinned)
        assertEquals(data.dock, next.dock)
    }

    @Test fun removingADockAppDropsItFromTheDock() {
        val next = MenuEdits.unpin(data, "prime")
        assertEquals(listOf("yt", "nuvio"), next.dock)
        assertEquals(listOf("vlc"), next.pinned)
    }

    @Test fun hideAddsToHidden() {
        assertEquals(setOf("old", "yt"), MenuEdits.hide(data, "yt").hidden)
    }

    // ---- Groups ----

    @Test fun addToGroupAppendsOnce() {
        val next = MenuEdits.addToGroup(data, "Kids", "yt")
        assertEquals(listOf("yk", "yt"), next.groups[1].packages)
        assertEquals(next, MenuEdits.addToGroup(next, "Kids", "yt"))
        assertEquals(data.groups[0], next.groups[0])
    }

    @Test fun addToMissingGroupChangesNothing() {
        assertEquals(data, MenuEdits.addToGroup(data, "Nope", "yt"))
    }

    @Test fun removeFromGroupKeepsTheGroup() {
        val next = MenuEdits.removeFromGroup(data, "Kids", "yk")
        assertEquals(AppGroup("Kids", emptyList()), next.groups[1])
        assertEquals(2, next.groups.size)
    }

    @Test fun createGroupAddsANewGroupAtTheEnd() {
        val next = MenuEdits.createGroup(data, "  Sports ", "yt")
        assertEquals(AppGroup("Sports", listOf("yt")), next.groups.last())
        assertEquals(3, next.groups.size)
    }

    @Test fun createGroupWithADuplicateNameReusesTheGroup() {
        val next = MenuEdits.createGroup(data, "anime ", "yt")
        assertEquals(2, next.groups.size)
        assertEquals(listOf("cr", "hidden_member", "nuvio", "yt"), next.groups[0].packages)
        assertEquals("Anime", next.groups[0].name)
    }

    @Test fun createGroupWithADuplicateNameAndMemberChangesNothing() {
        assertEquals(data, MenuEdits.createGroup(data, "ANIME", "cr"))
    }

    @Test fun blankGroupNameChangesNothing() {
        assertSame(data, MenuEdits.createGroup(data, "   ", "yt"))
    }

    @Test fun groupsWithoutListsOnlyGroupsMissingTheApp() {
        assertEquals(listOf("Kids"), MenuEdits.groupsWithout(data, "cr").map { it.name })
        assertEquals(listOf("Anime", "Kids"), MenuEdits.groupsWithout(data, "yt").map { it.name })
    }

    // ---- Continue watching and app rows ----

    @Test fun dismissRecordsTheEngagementTime() {
        val next = MenuEdits.dismiss(data, "p/2", 500L)
        assertEquals(mapOf("a/1" to 10L, "p/2" to 500L), next.dismissed)
        assertEquals(mapOf("a/1" to 99L), MenuEdits.dismiss(data, "a/1", 99L).dismissed)
    }

    @Test fun hideRowDisablesTheChannel() {
        assertEquals(setOf(7L), MenuEdits.hideRow(data, 3L).enabledChannels)
        assertEquals(data.enabledChannels, MenuEdits.hideRow(data, 99L).enabledChannels)
    }

    // ---- Move mode ----

    @Test fun movableCountInYourAppsStopsAtRecents() {
        assertEquals(4, MenuEdits.movableCount(RowBuilder.YOUR_APPS, listOf("yt", "prime", "nuvio", "vlc", "music"), data))
    }

    @Test fun movableCountInAGroupIsTheWholeRow() {
        assertEquals(2, MenuEdits.movableCount("group:Anime", listOf("cr", "nuvio"), data))
        assertEquals(0, MenuEdits.movableCount(RowBuilder.ALL_APPS, listOf("cr", "nuvio"), data))
    }

    @Test fun movableCountMatchesTheBuiltRow() {
        fun app(pkg: String) = AppEntry(pkg, pkg, "$pkg/.Main", leanback = true, userInstalled = true)
        val apps = listOf("yt", "prime", "nuvio", "vlc", "music").map(::app)
        val row = RowBuilder.build(apps, data).first { it.id == RowBuilder.YOUR_APPS } as AppsRow
        val pkgs = row.apps.map { it.packageName }
        // Recents are no longer added to Your apps: the row is the dock + pins, all of it movable.
        assertEquals(listOf("yt", "prime", "nuvio", "vlc"), pkgs)
        assertEquals(4, MenuEdits.movableCount(row.id, pkgs, data))
    }

    @Test fun stepStopsAtBothEndsOfTheMovablePart() {
        assertEquals(1, MenuEdits.step(0, 1, 3))
        assertNull(MenuEdits.step(0, -1, 3))
        assertNull(MenuEdits.step(2, 1, 3))
        assertEquals(1, MenuEdits.step(2, -1, 3))
        assertNull(MenuEdits.step(3, -1, 3))
    }

    @Test fun moveInYourAppsSavesTheOrderAsTheDock() {
        val next = MenuEdits.applyMove(data, RowBuilder.YOUR_APPS, listOf("vlc", "yt", "nuvio", "prime"))
        assertEquals(listOf("vlc", "yt", "nuvio", "prime"), next.dock)
        assertEquals(emptyList<String>(), next.pinned)
        assertEquals(data.recents, next.recents)
        assertEquals(data.groups, next.groups)
    }

    @Test fun moveInYourAppsKeepsDockAppsThatAreNotOnTheRow() {
        val d = data.copy(dock = listOf("yt", "gone", "prime"), pinned = listOf("vlc", "hiddenpin"))
        val next = MenuEdits.applyMove(d, RowBuilder.YOUR_APPS, listOf("prime", "vlc", "yt"))
        assertEquals(listOf("prime", "vlc", "yt", "gone", "hiddenpin"), next.dock)
        assertEquals(emptyList<String>(), next.pinned)
    }

    @Test fun movedYourAppsRowRebuildsInTheNewOrder() {
        fun app(pkg: String) = AppEntry(pkg, pkg, "$pkg/.Main", leanback = true, userInstalled = true)
        val apps = listOf("yt", "prime", "nuvio", "vlc", "music").map(::app)
        val next = MenuEdits.applyMove(data, RowBuilder.YOUR_APPS, listOf("prime", "yt", "vlc", "nuvio"))
        val row = RowBuilder.build(apps, next).first { it.id == RowBuilder.YOUR_APPS } as AppsRow
        assertEquals(listOf("prime", "yt", "vlc", "nuvio"), row.apps.map { it.packageName })
    }

    @Test fun moveInAGroupSavesItsPackagesKeepingMissingMembers() {
        val next = MenuEdits.applyMove(data, "group:Anime", listOf("nuvio", "cr"))
        assertEquals(listOf("nuvio", "cr", "hidden_member"), next.groups[0].packages)
        assertEquals(data.groups[1], next.groups[1])
        assertEquals(data.dock, next.dock)
        assertEquals(data.pinned, next.pinned)
    }

    @Test fun moveInAnotherRowChangesNothing() {
        assertSame(data, MenuEdits.applyMove(data, RowBuilder.ALL_APPS, listOf("a", "b")))
    }
}
