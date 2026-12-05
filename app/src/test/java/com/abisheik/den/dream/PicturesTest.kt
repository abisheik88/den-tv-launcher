package com.abisheik.den.dream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale
import kotlin.random.Random

class PicturesTest {
    @Test fun pictureExtensions() {
        assertTrue(Pictures.isPicture("01-batman.jpg"))
        assertTrue(Pictures.isPicture("a.JPEG"))
        assertTrue(Pictures.isPicture("b.png"))
        assertTrue(Pictures.isPicture("c.webp"))
        assertFalse(Pictures.isPicture("notes.txt"))
        assertFalse(Pictures.isPicture("jpg"))
        assertFalse(Pictures.isPicture(".hidden.jpg"))
        assertFalse(Pictures.isPicture("clip.mp4"))
    }

    @Test fun sampleSizeKeepsAtLeastScreenSize() {
        assertEquals(1, Pictures.sampleSize(1920, 1080, 1920, 1080))
        assertEquals(1, Pictures.sampleSize(3000, 2000, 1920, 1080))
        assertEquals(2, Pictures.sampleSize(3840, 2160, 1920, 1080))
        assertEquals(4, Pictures.sampleSize(7680, 4320, 1920, 1080))
        assertEquals(1, Pictures.sampleSize(1280, 720, 1920, 1080))
        assertEquals(1, Pictures.sampleSize(0, 0, 1920, 1080))
    }

    @Test fun coverScaleOnlyShrinksToCover() {
        assertNull(Pictures.coverScale(1920, 1080, 1920, 1080))
        assertNull(Pictures.coverScale(1280, 720, 1920, 1080))
        // 3000x2000 covers 1920x1080 at 0.64 (1920x1280).
        assertEquals(3000 to 1920, Pictures.coverScale(3000, 2000, 1920, 1080))
        // A portrait picture is limited by its width: 2000x4000 covers at 0.96 (1920x3840).
        assertEquals(2000 to 1920, Pictures.coverScale(2000, 4000, 1920, 1080))
    }

    @Test fun slideshowShowsEveryItemOncePerRound() {
        val show = Slideshow(listOf("a", "b", "c", "d"), Random(7))
        repeat(5) {
            val round = List(4) { show.next()!! }
            assertEquals(setOf("a", "b", "c", "d"), round.toSet())
        }
    }

    @Test fun slideshowNeverRepeatsAcrossRounds() {
        for (seed in 0 until 50) {
            val show = Slideshow(listOf(1, 2, 3), Random(seed))
            var last = show.next()
            repeat(30) {
                val next = show.next()
                assertNotEquals(last, next)
                last = next
            }
        }
    }

    @Test fun slideshowEdgeCases() {
        assertNull(Slideshow(emptyList<String>()).next())
        val one = Slideshow(listOf("only"))
        assertEquals("only", one.next())
        assertEquals("only", one.next())
    }
}

class DreamClockTest {
    private val saturday = LocalDateTime.of(2026, 12, 5, 21, 5)

    @Test fun fullDate() {
        assertEquals("Saturday, 5 December", DreamClock.date(saturday, Locale.UK))
        assertEquals("Saturday, 5 December", DreamClock.date(saturday, Locale.US))
    }

    @Test fun time12And24() {
        assertEquals("9:05", DreamClock.time(saturday, is24Hour = false, locale = Locale.UK))
        assertEquals("21:05", DreamClock.time(saturday, is24Hour = true, locale = Locale.UK))
        assertEquals("00:30", DreamClock.time(saturday.withHour(0).withMinute(30), true, Locale.UK))
        assertEquals("12:30", DreamClock.time(saturday.withHour(0).withMinute(30), false, Locale.UK))
    }
}
