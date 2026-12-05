package com.abisheik.den.home

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.store.StoreData

/** Turns apps, Continue watching, channels and the user's settings into Home's rows, top to bottom. Pure. */
object RowBuilder {
    const val MAX_ITEMS = 20
    const val CONTINUE = "continue"
    const val YOUR_APPS = "your_apps"
    const val ALL_APPS = "all_apps"

    fun build(
        apps: List<AppEntry>,
        data: StoreData,
        resume: List<ResumeItem> = emptyList(),
        channels: List<ChannelPrograms> = emptyList(),
    ): List<HomeRow> {
        val visible = apps.filter { it.packageName !in data.hidden }
        val byPkg = visible.associateBy { it.packageName }
        val rows = mutableListOf<HomeRow>()

        val resumeItems = if (!data.showContinueWatching) emptyList() else ResumeRules.visible(resume, data.dismissed)
            .filter { it.packageName !in data.hidden && it.packageName !in data.resumeHiddenApps }
        if (resumeItems.isNotEmpty()) rows += ResumeRow(resumeItems)

        // Exactly the user's choice: the dock, then apps they pinned. (Recents are tracked for search, not shown here.)
        val yours = (data.dock + data.pinned).distinct().mapNotNull { byPkg[it] }.take(MAX_ITEMS)
        if (yours.isNotEmpty()) rows += AppsRow(YOUR_APPS, "Your apps", yours)

        channels
            .filter { it.channel.id in data.enabledChannels && it.channel.packageName !in data.hidden && it.items.isNotEmpty() }
            .filter { data.showContinueWatching || !ChannelRules.isContinueWatching(it.channel.name) }
            .forEach { rows += ProgramsRow(it.channel, it.items.take(MAX_ITEMS)) }

        data.groups.forEach { group ->
            val members = group.packages.mapNotNull { byPkg[it] }
            if (members.isNotEmpty()) rows += AppsRow("group:${group.name}", group.name, members.take(MAX_ITEMS))
        }

        val yourPkgs = yours.mapTo(HashSet()) { it.packageName }
        val rest = visible.filter { it.packageName !in yourPkgs }.sortedBy { it.label.lowercase() }
        rows += AppsRow(ALL_APPS, "All apps", rest.take(MAX_ITEMS - 1), allAppsTile = true)
        return rows
    }

    /** Every visible app, alphabetical, for the All apps grid. */
    fun grid(apps: List<AppEntry>, data: StoreData): List<AppEntry> =
        apps.filter { it.packageName !in data.hidden }.sortedBy { it.label.lowercase() }
}
