package com.abisheik.den.home

import com.abisheik.den.store.StoreData
import org.junit.Assert.assertEquals
import org.junit.Test

class SmallRulesTest {
    @Test fun greetingByHour() {
        mapOf(5 to "Good morning", 11 to "Good morning", 12 to "Good afternoon", 16 to "Good afternoon",
            17 to "Good evening", 21 to "Good evening", 22 to "Good night", 0 to "Good night", 4 to "Good night")
            .forEach { (h, g) -> assertEquals("hour $h", g, Greeting.forHour(h)) }
    }

    @Test fun greetingLineWithName() {
        assertEquals("Good morning, Abisheik", Greeting.line(9, " Abisheik "))
        assertEquals("Good morning", Greeting.line(9, "  "))
    }

    @Test fun closestCentre() {
        assertEquals(1, FocusRules.closest(listOf(100, 250, 400), 260))
        assertEquals(0, FocusRules.closest(listOf(100, 200), 150))
        assertEquals(2, FocusRules.closest(listOf(100, 250, 400), 2000))
        assertEquals(-1, FocusRules.closest(emptyList(), 10))
    }

    @Test fun recentsMoveToFrontAndCap() {
        assertEquals(listOf("b", "a", "c"), Recents.record(listOf("a", "b", "c"), "b"))
        val long = (1..StoreData.MAX_RECENTS).map { "p$it" }
        assertEquals(StoreData.MAX_RECENTS, Recents.record(long, "new").size)
        assertEquals("new", Recents.record(long, "new").first())
    }
}
