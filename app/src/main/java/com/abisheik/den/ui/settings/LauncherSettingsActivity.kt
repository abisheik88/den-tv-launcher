package com.abisheik.den.ui.settings

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.Greeting
import com.abisheik.den.media.ChannelInfo
import com.abisheik.den.store.AppGroup
import com.abisheik.den.store.StoreData
import com.abisheik.den.ui.SidePanel
import com.abisheik.den.ui.TextPrompt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Launcher settings: app rows (a switch per preview channel), groups (rename, remove an app, delete), hidden apps
 * (unhide), the greeting name, and About. A full-screen list in Den's look; Back closes it.
 *
 * Each change shows at once (the screen applies the edit to its own copy) and is written to the store on IO, one write
 * at a time and in order. Home reloads the store in its own onStart, so nothing else is needed.
 */
class LauncherSettingsActivity : Activity() {
    private val scope = MainScope()
    private lateinit var den: DenApp
    private lateinit var list: RecyclerView
    private lateinit var adapter: SettingsAdapter

    private var data: StoreData? = null
    private var apps: Map<String, AppEntry> = emptyMap()
    private var channels: List<ChannelInfo> = emptyList()
    private var resumeApps: List<String> = emptyList()
    private var version: String = ""
    private var firstFocusDone = false
    private var lastPosition = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings_activity)
        den = application as DenApp
        list = findViewById(R.id.settingsList)
        adapter = SettingsAdapter(::choose)
        list.layoutManager = CalmLayout(this)
        list.itemAnimator = null
        list.adapter = adapter
        list.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            val position = now?.let { list.findContainingItemView(it) }?.let { list.getChildAdapterPosition(it) }
            if (position != null && position != RecyclerView.NO_POSITION) lastPosition = position
            else if (firstFocusDone && (now == null || now === list)) list.post { ensureFocus() }
        }
        load()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun load() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val stored = runCatching { den.store.load() }.getOrDefault(StoreData())
                Loaded(
                    apps = runCatching { den.apps.load() }.getOrDefault(emptyList()).associateBy { it.packageName },
                    channels = runCatching { den.channels.channels() }.getOrDefault(emptyList()),
                    resumeApps = if (stored.showContinueWatching) loadResumeApps() else emptyList(),
                    version = runCatching {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(packageName, 0).versionName
                    }.getOrNull().orEmpty(),
                    data = stored,
                )
            }
            apps = loaded.apps
            channels = loaded.channels
            resumeApps = loaded.resumeApps
            version = loaded.version
            data = loaded.data
            render()
        }
    }

    private fun loadResumeApps(): List<String> =
        runCatching { den.watchNext.load().map { it.packageName }.distinct() }.getOrDefault(emptyList())

    private class Loaded(
        val apps: Map<String, AppEntry>,
        val channels: List<ChannelInfo>,
        val resumeApps: List<String>,
        val version: String,
        val data: StoreData,
    )

    // ---- The list ----

    private fun render() {
        val d = data ?: return
        adapter.submitList(items(d)) {
            if (!firstFocusDone) {
                firstFocusDone = true
                list.post { focusRow(0, forward = true) }
            } else {
                list.post { ensureFocus() }
            }
        }
    }

    private fun label(pkg: String): String = apps[pkg]?.label ?: pkg

    private fun items(d: StoreData): List<SettingsItem> {
        val out = ArrayList<SettingsItem>()

        out += SettingsItem.Header("h:rows", getString(R.string.settings_rows))
        val shownChannels = channels
            .filter { d.showContinueWatching || !com.abisheik.den.home.ChannelRules.isContinueWatching(it.name) }
            .map { c -> c to channelTitle(c) }
            .sortedBy { it.second.lowercase() }
        if (shownChannels.isEmpty()) out += SettingsItem.Note("n:rows", getString(R.string.settings_rows_none))
        shownChannels.forEach { (c, title) ->
            val on = c.id in d.enabledChannels
            out += SettingsItem.Row("ch:${c.id}", title, SettingsAction.Channel(c.id, on), toggle = on)
        }

        out += SettingsItem.Header("h:resume", getString(R.string.settings_resume))
        out += SettingsItem.Row(
            "cw:master", getString(R.string.settings_resume_show),
            SettingsAction.ResumeMaster(d.showContinueWatching), toggle = d.showContinueWatching,
        )
        val resumePkgs = if (!d.showContinueWatching) emptyList()
            else (resumeApps + d.resumeHiddenApps).distinct().filter { it in apps }.sortedBy { label(it).lowercase() }
        resumePkgs.forEach { pkg ->
            val on = pkg !in d.resumeHiddenApps
            out += SettingsItem.Row("cw:$pkg", label(pkg), SettingsAction.ResumeApp(pkg, on), toggle = on)
        }

        out += SettingsItem.Header("h:groups", getString(R.string.settings_groups))
        if (d.groups.isEmpty()) out += SettingsItem.Note("n:groups", getString(R.string.settings_groups_none))
        d.groups.forEach { g ->
            val members = if (g.packages.isEmpty()) getString(R.string.settings_group_empty)
            else g.packages.joinToString(", ") { label(it) }
            out += SettingsItem.Row("g:${g.name}", g.name, SettingsAction.Group(g.name), subtitle = members)
        }

        out += SettingsItem.Header("h:hidden", getString(R.string.settings_hidden))
        val hidden = d.hidden.sortedBy { label(it).lowercase() }
        if (hidden.isEmpty()) out += SettingsItem.Note("n:hidden", getString(R.string.settings_hidden_none))
        hidden.forEach { pkg ->
            out += SettingsItem.Row(
                "hid:$pkg", label(pkg), SettingsAction.Unhide(pkg), value = getString(R.string.settings_unhide),
            )
        }

        out += SettingsItem.Header("h:greeting", getString(R.string.settings_greeting))
        val name = d.greetingName.trim()
        out += SettingsItem.Row(
            "greeting",
            getString(R.string.settings_greeting_name),
            SettingsAction.GreetingName,
            subtitle = Greeting.line(Calendar.getInstance().get(Calendar.HOUR_OF_DAY), name),
            value = name.ifEmpty { getString(R.string.settings_greeting_none) },
        )

        out += SettingsItem.Header("h:about", getString(R.string.settings_about))
        out += SettingsItem.Row("about:version", getString(R.string.settings_version), SettingsAction.None, value = version)
        out += SettingsItem.Row(
            "about:switch",
            getString(R.string.settings_switch_back),
            SettingsAction.None,
            subtitle = getString(R.string.settings_switch_back_cmd),
            mono = true,
        )
        return out
    }

    private fun channelTitle(c: ChannelInfo): String =
        com.abisheik.den.home.ChannelTitle.of(label(c.packageName), c.name)

    // ---- Choosing ----

    private fun choose(row: SettingsItem.Row) {
        when (val a = row.action) {
            is SettingsAction.Channel -> {
                // From the screen's own state, not the bound row: a second press before the list redraws still flips.
                val on = a.id !in (data ?: return).enabledChannels
                edit { SettingsEdits.setChannel(it, a.id, on) }
            }
            is SettingsAction.Group -> data?.groups?.firstOrNull { it.name == a.name }?.let(::groupMenu)
            is SettingsAction.Unhide -> edit { SettingsEdits.unhide(it, a.pkg) }
            is SettingsAction.ResumeMaster -> {
                val on = !(data ?: return).showContinueWatching
                edit { SettingsEdits.setShowContinueWatching(it, on) }
                if (on && resumeApps.isEmpty()) scope.launch {
                    resumeApps = withContext(Dispatchers.IO) { loadResumeApps() }
                    render()
                }
            }
            is SettingsAction.ResumeApp -> {
                val on = a.pkg in (data ?: return).resumeHiddenApps
                edit { SettingsEdits.setResumeApp(it, a.pkg, on) }
            }
            SettingsAction.GreetingName -> greetingMenu()
            SettingsAction.None -> Unit
        }
    }

    private fun groupMenu(group: AppGroup) {
        SidePanel(this, group.name)
            .row(getString(R.string.settings_rename), R.drawable.settings_ic_edit) { renameGroup(group.name) }
            .row(getString(R.string.settings_remove_app), R.drawable.settings_ic_remove, enabled = group.packages.isNotEmpty()) {
                removeAppMenu(group)
            }
            .row(getString(R.string.settings_delete_group), R.drawable.settings_ic_delete) { confirmDelete(group.name) }
            .show()
    }

    private fun renameGroup(name: String) {
        TextPrompt.show(this, getString(R.string.settings_rename_title), name) { newName ->
            val d = data ?: return@show
            if (SettingsEdits.nameTaken(d, name, newName)) {
                Toast.makeText(this, getString(R.string.settings_name_taken, newName), Toast.LENGTH_SHORT).show()
            } else {
                edit { SettingsEdits.renameGroup(it, name, newName) }
            }
        }
    }

    private fun removeAppMenu(group: AppGroup) {
        val panel = SidePanel(this, getString(R.string.settings_remove_from, group.name))
        group.packages.sortedBy { label(it).lowercase() }.forEach { pkg ->
            panel.row(label(pkg)) { edit { SettingsEdits.removeFromGroup(it, group.name, pkg) } }
        }
        panel.show()
    }

    private fun confirmDelete(name: String) {
        // Cancel first, so it has focus: a stray OK never deletes.
        SidePanel(this, getString(R.string.settings_delete_confirm, name))
            .row(getString(R.string.settings_cancel), R.drawable.settings_ic_close) {}
            .row(getString(R.string.settings_delete_group), R.drawable.settings_ic_delete) {
                edit { SettingsEdits.deleteGroup(it, name) }
            }
            .show()
    }

    private fun greetingMenu() {
        val name = data?.greetingName?.trim().orEmpty()
        if (name.isEmpty()) {
            promptName("")
            return
        }
        SidePanel(this, getString(R.string.settings_greeting_name))
            .row(getString(R.string.settings_change_name), R.drawable.settings_ic_edit) { promptName(name) }
            .row(getString(R.string.settings_no_name), R.drawable.settings_ic_remove) {
                edit { SettingsEdits.setGreetingName(it, "") }
            }
            .show()
    }

    private fun promptName(initial: String) {
        TextPrompt.show(this, getString(R.string.settings_greeting_name), initial) { name ->
            edit { SettingsEdits.setGreetingName(it, name) }
        }
    }

    /** Applies [change] to the screen's copy now, and to the store on IO (in order, one write at a time). */
    private fun edit(change: (StoreData) -> StoreData) {
        val d = data ?: return
        val next = change(d)
        if (next == d) return
        data = next
        render()
        scope.launch(writes) { runCatching { den.store.update(change) } }
    }

    // ---- Focus ----

    /** Focus never drops: after a change it lands on the row now at the last focused place, or the nearest one. */
    private fun ensureFocus() {
        val focused = currentFocus
        if (focused != null && focused !== list) return
        focusRow(lastPosition.coerceIn(0, (adapter.itemCount - 1).coerceAtLeast(0)), forward = true)
    }

    /** Focuses the first row at or after [from] ([forward]), else the nearest before it; scrolls it in if needed. */
    private fun focusRow(from: Int, forward: Boolean, attempt: Int = 0) {
        val count = adapter.itemCount
        if (count == 0) return
        val target = (if (forward) (from until count) else (from downTo 0)).firstOrNull { adapter.isRow(it) }
            ?: (if (forward) (from downTo 0) else (from until count)).firstOrNull { adapter.isRow(it) }
            ?: return
        val view = list.findViewHolderForAdapterPosition(target)?.itemView
        if (view != null) {
            view.requestFocus()
            return
        }
        if (attempt >= MAX_RETRIES) return
        list.scrollToPosition(target)
        list.post { focusRow(target, forward, attempt + 1) }
    }

    /**
     * Keeps the focused row out of the top and bottom quarter of the list, so the rows around it (and its section's
     * header) stay in view. One smooth scroll per move.
     */
    private class CalmLayout(context: Context) : LinearLayoutManager(context) {
        override fun requestChildRectangleOnScreen(
            parent: RecyclerView,
            child: View,
            rect: Rect,
            immediate: Boolean,
            focusedChildVisible: Boolean,
        ): Boolean {
            val margin = parent.height / 4
            val top = getDecoratedTop(child) + rect.top
            val bottom = top + rect.height().coerceAtMost(child.height)
            val dy = when {
                top < margin -> top - margin
                bottom > parent.height - margin -> bottom - (parent.height - margin)
                else -> 0
            }
            if (dy == 0) return false
            if (immediate) parent.scrollBy(0, dy) else parent.smoothScrollBy(0, dy)
            return true
        }
    }

    private companion object {
        const val MAX_RETRIES = 3

        /** Store writes run one at a time, in the order they were made. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val writes = Dispatchers.IO.limitedParallelism(1)
    }
}
