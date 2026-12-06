package com.abisheik.den.store

/** A named row of apps the user made, e.g. "Anime". */
data class AppGroup(val name: String, val packages: List<String>)

/**
 * Everything Den remembers, in one small JSON file. Every field has a default, so a file from an older version
 * (or no file at all) still loads.
 */
data class StoreData(
    /** "Your apps" starts with these, in this order. */
    val dock: List<String> = DEFAULT_DOCK,
    /** Pinned with "Pin to Your apps" (hold-OK menu), after the dock. */
    val pinned: List<String> = emptyList(),
    /** Hidden from every row and the grid (still in Launcher settings, Hidden apps). */
    val hidden: Set<String> = emptySet(),
    /** Packages opened from Den, newest first, at most [MAX_RECENTS]. */
    val recents: List<String> = emptyList(),
    val groups: List<AppGroup> = emptyList(),
    /** Preview channels (TvContract channel ids) shown as app rows on Home. */
    val enabledChannels: Set<Long> = emptySet(),
    /** Continue watching items removed by the user: item key -> its last engagement time when removed. */
    val dismissed: Map<String, Long> = emptyMap(),
    /** Continue watching (and the big poster above it) on Home and in Search. Off: the user doesn't want it (2026-12-05). */
    val showContinueWatching: Boolean = false,
    /** Apps whose items never show in Continue watching (Launcher settings, Continue watching). */
    val resumeHiddenApps: Set<String> = DEFAULT_RESUME_HIDDEN,
    val greetingName: String = DEFAULT_NAME,
) {
    companion object {
        const val MAX_RECENTS = 10
        /** Blank greets without a name; set it on the TV in Launcher settings, Greeting name. */
        const val DEFAULT_NAME = ""
        /** The user's choice (2026-12-05): no Crunchyroll in Continue watching. */
        val DEFAULT_RESUME_HIDDEN = setOf("com.crunchyroll.crunchyroid")
        val DEFAULT_DOCK = listOf(
            "com.google.android.youtube.tv",
            "com.amazon.amazonvideo.livingroom",
            "com.nuvio.tv",
            "in.startv.hotstar",
        )
    }
}
