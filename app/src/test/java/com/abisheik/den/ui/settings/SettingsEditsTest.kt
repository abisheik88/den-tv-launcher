package com.abisheik.den.ui.settings

import com.abisheik.den.store.AppGroup
import com.abisheik.den.store.StoreData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsEditsTest {
    private val groups = StoreData(
        groups = listOf(AppGroup("Anime", listOf("c", "n")), AppGroup("Kids", listOf("y")), AppGroup("Music", emptyList())),
    )

    @Test fun channelToggleAddsAndRemoves() {
        val on = SettingsEdits.setChannel(StoreData(enabledChannels = setOf(1L)), 7L, on = true)
        assertEquals(setOf(1L, 7L), on.enabledChannels)
        val off = SettingsEdits.setChannel(on, 1L, on = false)
        assertEquals(setOf(7L), off.enabledChannels)
    }

    @Test fun channelToggleIsIdempotent() {
        val data = StoreData(enabledChannels = setOf(7L))
        assertSame(data, SettingsEdits.setChannel(data, 7L, on = true))
        assertSame(data, SettingsEdits.setChannel(data, 3L, on = false))
    }

    @Test fun channelToggleTouchesNothingElse() {
        val data = StoreData(hidden = setOf("x"), greetingName = "Sam")
        assertEquals(data.copy(enabledChannels = setOf(4L)), SettingsEdits.setChannel(data, 4L, on = true))
    }

    @Test fun renameKeepsPlaceAndApps() {
        val renamed = SettingsEdits.renameGroup(groups, "Kids", "  Family ")
        assertEquals(listOf("Anime", "Family", "Music"), renamed.groups.map { it.name })
        assertEquals(listOf("y"), renamed.groups[1].packages)
    }

    @Test fun renameMayChangeOnlyCase() {
        assertEquals("ANIME", SettingsEdits.renameGroup(groups, "Anime", "ANIME").groups[0].name)
    }

    @Test fun renameRefusesClashBlankAndMissing() {
        assertSame(groups, SettingsEdits.renameGroup(groups, "Kids", "anime"))
        assertSame(groups, SettingsEdits.renameGroup(groups, "Kids", "   "))
        assertSame(groups, SettingsEdits.renameGroup(groups, "Nope", "Other"))
        assertSame(groups, SettingsEdits.renameGroup(groups, "Kids", "Kids"))
    }

    @Test fun nameTakenIgnoresTheGroupItself() {
        assertTrue(SettingsEdits.nameTaken(groups, "Kids", " music "))
        assertFalse(SettingsEdits.nameTaken(groups, "Kids", "kids"))
        assertFalse(SettingsEdits.nameTaken(groups, "Kids", "Films"))
    }

    @Test fun deleteRemovesOnlyThatGroup() {
        assertEquals(listOf("Anime", "Music"), SettingsEdits.deleteGroup(groups, "Kids").groups.map { it.name })
        assertSame(groups, SettingsEdits.deleteGroup(groups, "Nope"))
    }

    @Test fun removeAppFromGroupKeepsTheGroup() {
        val once = SettingsEdits.removeFromGroup(groups, "Anime", "c")
        assertEquals(listOf("n"), once.groups[0].packages)
        val empty = SettingsEdits.removeFromGroup(once, "Anime", "n")
        assertEquals(AppGroup("Anime", emptyList()), empty.groups[0])
        assertEquals(groups.groups.drop(1), empty.groups.drop(1))
    }

    @Test fun unhide() {
        val data = StoreData(hidden = setOf("a", "b"))
        assertEquals(setOf("b"), SettingsEdits.unhide(data, "a").hidden)
        assertSame(data, SettingsEdits.unhide(data, "z"))
    }

    @Test fun greetingNameTrimmedAndBlankAllowed() {
        assertEquals("Sam", SettingsEdits.setGreetingName(StoreData(), "  Sam ").greetingName)
        assertEquals("", SettingsEdits.setGreetingName(StoreData(), "   ").greetingName)
    }

    @Test fun resumeAppToggle() {
        val d = com.abisheik.den.store.StoreData(resumeHiddenApps = setOf("cr"))
        org.junit.Assert.assertEquals(emptySet<String>(), SettingsEdits.setResumeApp(d, "cr", true).resumeHiddenApps)
        org.junit.Assert.assertEquals(setOf("cr", "nv"), SettingsEdits.setResumeApp(d, "nv", false).resumeHiddenApps)
        org.junit.Assert.assertSame(d, SettingsEdits.setResumeApp(d, "nv", true))
    }
}
