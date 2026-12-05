package com.abisheik.den.home

object Greeting {
    fun forHour(hour: Int): String = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }

    fun line(hour: Int, name: String): String =
        if (name.isBlank()) forHour(hour) else "${forHour(hour)}, ${name.trim()}"
}
