package com.abisheik.den.dream

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Clock and date text. Pure. */
object DreamClock {
    /** "9:05" or "21:05". No AM/PM: the screensaver clock stays clean. */
    fun time(now: LocalDateTime, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
        now.format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm", locale))

    /** "Saturday, 5 December". */
    fun date(now: LocalDateTime, locale: Locale = Locale.getDefault()): String =
        now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
}
