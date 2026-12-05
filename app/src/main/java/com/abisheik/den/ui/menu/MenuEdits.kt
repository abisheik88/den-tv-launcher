package com.abisheik.den.ui.menu

import com.abisheik.den.home.RowBuilder
import com.abisheik.den.store.AppGroup
import com.abisheik.den.store.StoreData

/** One row of an app's hold-OK menu. */
enum class AppAction { OPEN, MOVE, PIN, UNPIN, ADD_TO_GROUP, REMOVE_FROM_GROUP, HIDE, APP_INFO, UNINSTALL }

/**
 * Every store change the hold-OK menus and move mode make, and which menu rows show. Pure, so the rules are
 * JVM-tested; callers run the edits inside `store.update` on IO.
 */
object MenuEdits {
    const val GROUP_PREFIX = "group:"

    /** The menu rows for [pkg] in row [rowId], top to bottom. */
    fun appActions(pkg: String, rowId: String, userInstalled: Boolean, data: StoreData): List<AppAction> = buildList {
        add(AppAction.OPEN)
        if (canMove(pkg, rowId, data)) add(AppAction.MOVE)
        add(if (isPinned(data, pkg)) AppAction.UNPIN else AppAction.PIN)
        add(AppAction.ADD_TO_GROUP)
        if (groupName(rowId) != null) add(AppAction.REMOVE_FROM_GROUP)
        add(AppAction.HIDE)
        add(AppAction.APP_INFO)
        if (userInstalled) add(AppAction.UNINSTALL)
    }

    /** In Your apps only the dock and pinned apps move (recents follow them); in a group every app does. */
    fun canMove(pkg: String, rowId: String, data: StoreData): Boolean = when {
        rowId == RowBuilder.YOUR_APPS -> isPinned(data, pkg)
        groupName(rowId) != null -> true
        else -> false
    }

    /** The group a row shows, or null for any other row. */
    fun groupName(rowId: String): String? =
        if (rowId.startsWith(GROUP_PREFIX)) rowId.removePrefix(GROUP_PREFIX) else null

    /** Part of Your apps through the dock or a pin (not only as a recent). */
    fun isPinned(data: StoreData, pkg: String): Boolean = pkg in data.dock || pkg in data.pinned

    /** "Pin to Your apps": after the dock and the other pinned apps. */
    fun pin(data: StoreData, pkg: String): StoreData =
        if (isPinned(data, pkg)) data else data.copy(pinned = data.pinned + pkg)

    /** "Remove from Your apps": out of the pinned apps and the dock. */
    fun unpin(data: StoreData, pkg: String): StoreData =
        data.copy(dock = data.dock - pkg, pinned = data.pinned - pkg)

    fun hide(data: StoreData, pkg: String): StoreData = data.copy(hidden = data.hidden + pkg)

    /** The group called [name], ignoring case and surrounding spaces, or null. */
    fun findGroup(data: StoreData, name: String): AppGroup? {
        val key = name.trim()
        return data.groups.firstOrNull { it.name.trim().equals(key, ignoreCase = true) }
    }

    /** Adds [pkg] at the end of group [name] (no-op when it's already there or there is no such group). */
    fun addToGroup(data: StoreData, name: String, pkg: String): StoreData = data.copy(
        groups = data.groups.map { g ->
            if (g.name == name && pkg !in g.packages) g.copy(packages = g.packages + pkg) else g
        },
    )

    /**
     * "New group…": a group called [name] holding [pkg]. A name that matches an existing group (ignoring case) adds
     * to that group instead of making a second row with the same title.
     */
    fun createGroup(data: StoreData, name: String, pkg: String): StoreData {
        val clean = name.trim()
        if (clean.isEmpty()) return data
        val existing = findGroup(data, clean)
        return if (existing != null) {
            addToGroup(data, existing.name, pkg)
        } else {
            data.copy(groups = data.groups + AppGroup(clean, listOf(pkg)))
        }
    }

    /** Takes [pkg] out of group [name]. The group stays (an empty group doesn't show on Home). */
    fun removeFromGroup(data: StoreData, name: String, pkg: String): StoreData = data.copy(
        groups = data.groups.map { g -> if (g.name == name) g.copy(packages = g.packages - pkg) else g },
    )

    /** The groups [pkg] can still be added to, in the user's order. */
    fun groupsWithout(data: StoreData, pkg: String): List<AppGroup> = data.groups.filter { pkg !in it.packages }

    /** "Remove from Continue watching": hidden until the app updates that item again. */
    fun dismiss(data: StoreData, key: String, lastEngagementMs: Long): StoreData =
        data.copy(dismissed = data.dismissed + (key to lastEngagementMs))

    /** "Hide this row": the channel is no longer shown on Home. */
    /** Keeps every item from [pkg] out of Continue watching (undo in Launcher settings, Continue watching). */
    fun hideResumeApp(data: StoreData, pkg: String): StoreData =
        if (pkg in data.resumeHiddenApps) data else data.copy(resumeHiddenApps = data.resumeHiddenApps + pkg)

    fun hideRow(data: StoreData, channelId: Long): StoreData =
        data.copy(enabledChannels = data.enabledChannels - channelId)

    // ---- Move mode ----

    /**
     * How many tiles at the start of a row move. [rowPkgs] are the row's packages, left to right. Your apps: its dock
     * and pinned apps, which come first; a group: all of them; any other row: none.
     */
    fun movableCount(rowId: String, rowPkgs: List<String>, data: StoreData): Int = when {
        rowId == RowBuilder.YOUR_APPS -> rowPkgs.takeWhile { isPinned(data, it) }.size
        groupName(rowId) != null -> rowPkgs.size
        else -> 0
    }

    /** The index an item at [index] moves to with one step of [delta] among the first [movable] items, or null. */
    fun step(index: Int, delta: Int, movable: Int): Int? {
        if (index !in 0 until movable) return null
        return (index + delta).takeIf { it in 0 until movable }
    }

    /**
     * Saves [order] (the movable tiles of row [rowId], left to right, after moving).
     * - Your apps: `dock` becomes that order and `pinned` empties. Dock or pinned apps that aren't on the row (hidden
     *   or not installed) keep their relative order after it, so they come back near where they were.
     * - A group: its packages, likewise keeping members that aren't on the row after it.
     */
    fun applyMove(data: StoreData, rowId: String, order: List<String>): StoreData {
        if (rowId == RowBuilder.YOUR_APPS) {
            val core = (data.dock + data.pinned).distinct()
            return data.copy(dock = merge(order, core), pinned = emptyList())
        }
        val name = groupName(rowId) ?: return data
        return data.copy(
            groups = data.groups.map { g -> if (g.name == name) g.copy(packages = merge(order, g.packages)) else g },
        )
    }

    /** [order] first, then the members of [all] it doesn't hold, in their order. */
    private fun merge(order: List<String>, all: List<String>): List<String> {
        val moved = order.distinct()
        val seen = moved.toHashSet()
        return moved + all.filter { it !in seen }
    }
}
