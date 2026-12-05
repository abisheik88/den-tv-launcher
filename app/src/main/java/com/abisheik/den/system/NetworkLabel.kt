package com.abisheik.den.system

enum class Transport { WIFI, ETHERNET, NONE }

object NetworkLabel {
    /** The Wi-Fi pill's text. */
    fun of(transport: Transport, ssid: String?): String = when (transport) {
        Transport.ETHERNET -> "Ethernet"
        Transport.NONE -> "Offline"
        Transport.WIFI -> clean(ssid) ?: "Wi-Fi"
    }

    internal fun clean(ssid: String?): String? {
        val s = ssid?.trim()?.removeSurrounding("\"") ?: return null
        return if (s.isEmpty() || s == "<unknown ssid>" || s == "0x") null else s
    }
}
