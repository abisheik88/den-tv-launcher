package com.abisheik.den.home

import com.abisheik.den.media.ResumeItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeRulesTest {
    private fun item(key: String, t: Long, pos: Long = 0, dur: Long = 0) = ResumeItem(key, "p", key, null, null, null, null, pos, dur, t)

    @Test fun newestFirstAndOnePerKey() {
        val out = ResumeRules.visible(listOf(item("a", 1), item("b", 3), item("a", 2)), emptyMap())
        assertEquals(listOf("b", "a"), out.map { it.key })
    }

    @Test fun dismissedStaysHiddenUntilEngagedAgain() {
        assertEquals(emptyList<String>(), ResumeRules.visible(listOf(item("a", 5)), mapOf("a" to 5L)).map { it.key })
        assertEquals(listOf("a"), ResumeRules.visible(listOf(item("a", 6)), mapOf("a" to 5L)).map { it.key })
    }

    @Test fun cappedAtMaxItems() {
        assertEquals(RowBuilder.MAX_ITEMS, ResumeRules.visible((1..30).map { item("k$it", it.toLong()) }, emptyMap()).size)
    }

    @Test fun progressAndMinutesLeft() {
        val i = item("a", 1, pos = 30 * 60_000L, dur = 42 * 60_000L)
        assertEquals(30f / 42f, i.progress, 0.0001f)
        assertEquals(12L, i.minutesLeft)
        assertEquals(0f, item("b", 1).progress, 0f)
        assertEquals(null, item("b", 1).minutesLeft)
    }
}
