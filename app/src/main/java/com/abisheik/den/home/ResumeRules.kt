package com.abisheik.den.home

import com.abisheik.den.media.ResumeItem

object ResumeRules {
    /**
     * Continue watching as shown: an item the user removed stays hidden until the app republishes it with a newer
     * engagement time; newest first; one entry per key; at most [RowBuilder.MAX_ITEMS].
     */
    fun visible(items: List<ResumeItem>, dismissed: Map<String, Long>): List<ResumeItem> =
        items
            .filter { item -> dismissed[item.key]?.let { item.lastEngagementMs > it } ?: true }
            .sortedByDescending { it.lastEngagementMs }
            .distinctBy { it.key }
            .take(RowBuilder.MAX_ITEMS)
}
