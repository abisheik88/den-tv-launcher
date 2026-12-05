package com.abisheik.den.ui.settings

import com.abisheik.den.store.StoreData

/**
 * The changes Launcher settings makes to the store. Pure: the screen applies each edit to its own copy at once (so
 * the list answers instantly) and the same edit to the store through `store.update` on IO.
 */
object SettingsEdits {
    /** Shows ([on]) or hides the preview channel [channelId] as an app row on Home. */
    fun setChannel(data: StoreData, channelId: Long, on: Boolean): StoreData {
        val enabled = if (on) data.enabledChannels + channelId else data.enabledChannels - channelId
        return if (enabled == data.enabledChannels) data else data.copy(enabledChannels = enabled)
    }

    /** True when another group already has [name] (ignoring case), so renaming [current] to it would clash. */
    fun nameTaken(data: StoreData, current: String, name: String): Boolean =
        data.groups.any { it.name != current && it.name.equals(name.trim(), ignoreCase = true) }

    /**
     * Renames group [from] to [to] (trimmed), keeping its place and apps. Unchanged when [to] is blank, when no group
     * is called [from], or when the new name clashes with another group ([nameTaken]).
     */
    fun renameGroup(data: StoreData, from: String, to: String): StoreData {
        val name = to.trim()
        if (name.isEmpty() || name == from || data.groups.none { it.name == from } || nameTaken(data, from, name)) return data
        return data.copy(groups = data.groups.map { if (it.name == from) it.copy(name = name) else it })
    }

    fun deleteGroup(data: StoreData, name: String): StoreData {
        val groups = data.groups.filter { it.name != name }
        return if (groups.size == data.groups.size) data else data.copy(groups = groups)
    }

    /** Takes [pkg] out of group [name]. The group stays, even when empty (Home skips empty groups). */
    fun removeFromGroup(data: StoreData, name: String, pkg: String): StoreData =
        data.copy(groups = data.groups.map { g -> if (g.name == name) g.copy(packages = g.packages - pkg) else g })

    /** Continue watching (and the big poster) on Home and in Search. */
    fun setShowContinueWatching(data: StoreData, on: Boolean): StoreData =
        if (data.showContinueWatching == on) data else data.copy(showContinueWatching = on)

    /** Shows ([on]) or hides [pkg]'s items in Continue watching. */
    fun setResumeApp(data: StoreData, pkg: String, on: Boolean): StoreData {
        val hidden = if (on) data.resumeHiddenApps - pkg else data.resumeHiddenApps + pkg
        return if (hidden == data.resumeHiddenApps) data else data.copy(resumeHiddenApps = hidden)
    }

    fun unhide(data: StoreData, pkg: String): StoreData =
        if (pkg in data.hidden) data.copy(hidden = data.hidden - pkg) else data

    /** The name in Home's greeting, trimmed. Blank greets without a name. */
    fun setGreetingName(data: StoreData, name: String): StoreData = data.copy(greetingName = name.trim())
}
