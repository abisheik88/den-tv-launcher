package com.abisheik.den.home

/** Rules about the preview channels apps publish. Pure. */
object ChannelRules {
    private val resumeNames = listOf("continue watching", "keep watching", "resume", "watch next", "up next", "recently watched")

    /**
     * True for an app's own continue-watching list published as a channel (Nuvio and Stremio both publish "Continue
     * Watching"). These belong to the Continue watching feature: hidden from Home, Search and settings while it is off.
     */
    fun isContinueWatching(channelName: String): Boolean {
        val n = channelName.lowercase().replace(Regex("\\s+"), " ").trim()
        return resumeNames.any { n.contains(it) }
    }
}
