package com.abisheik.den.ui.menu

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import com.abisheik.den.DenApp
import com.abisheik.den.R
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.home.Recents
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.store.StoreData
import com.abisheik.den.system.Shortcuts
import com.abisheik.den.ui.SidePanel
import com.abisheik.den.ui.TextPrompt
import com.abisheik.den.ui.tiles.OpenApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The hold-OK menus on Home, shown as a SidePanel. [onChanged] is called after the menu changed the store, so Home
 * reloads. Owned by task D2; Home (D1 for posters, D2 for apps) only calls these.
 *
 * Every store change is a pure [MenuEdits] function run in `store.update` on IO; [onChanged] then runs on the main
 * thread. Cheap to create: Home may make one per menu.
 */
class HomeMenus(private val activity: Activity, private val onChanged: () -> Unit) {
    private val den = activity.application as DenApp

    /** An app tile in the row [rowId] (a HomeRow.id). [onMove] starts move mode for that tile in that row. */
    fun forApp(app: AppEntry, rowId: String, onMove: () -> Unit) {
        if (opening) return
        opening = true
        // The menu depends on the store (pinned, groups): one small read on IO, then the panel.
        scope.launch {
            try {
                val data = withContext(Dispatchers.IO) { runCatching { den.store.load() }.getOrDefault(StoreData()) }
                if (alive()) appMenu(app, rowId, data, onMove).show()
            } finally {
                opening = false
            }
        }
    }

    /** A Continue watching card: Open app, Remove from row. */
    fun forResume(item: ResumeItem) {
        SidePanel(activity, item.title)
            .row(text(R.string.menu_open_app), R.drawable.menu_ic_open) { openPackage(item.packageName) }
            .row(text(R.string.menu_remove_resume), R.drawable.menu_ic_remove) {
                edit { MenuEdits.dismiss(it, item.key, item.lastEngagementMs) }
            }
            .row(text(R.string.menu_hide_resume_app), R.drawable.menu_ic_hide) {
                edit { MenuEdits.hideResumeApp(it, item.packageName) }
            }
            .show()
    }

    /** An app-row card: Open app, Hide this row. */
    fun forProgram(row: ProgramsRow, item: ProgramItem) {
        SidePanel(activity, item.title)
            .row(text(R.string.menu_open_app), R.drawable.menu_ic_open) { openPackage(item.packageName) }
            .row(text(R.string.menu_hide_row), R.drawable.menu_ic_hide) {
                edit { MenuEdits.hideRow(it, row.channel.id) }
            }
            .show()
    }

    private fun appMenu(app: AppEntry, rowId: String, data: StoreData, onMove: () -> Unit): SidePanel {
        val pkg = app.packageName
        val panel = SidePanel(activity, app.label)
        for (action in MenuEdits.appActions(pkg, rowId, app.userInstalled, data)) {
            when (action) {
                AppAction.OPEN -> panel.row(text(R.string.menu_open), R.drawable.menu_ic_open) {
                    OpenApp.open(activity, scope, app)
                }
                AppAction.MOVE -> panel.row(text(R.string.menu_move), R.drawable.menu_ic_move) { onMove() }
                AppAction.PIN -> panel.row(text(R.string.menu_pin), R.drawable.menu_ic_pin) {
                    edit { MenuEdits.pin(it, pkg) }
                }
                AppAction.UNPIN -> panel.row(text(R.string.menu_unpin), R.drawable.menu_ic_remove) {
                    edit { MenuEdits.unpin(it, pkg) }
                }
                AppAction.ADD_TO_GROUP -> panel.row(text(R.string.menu_add_to_group), R.drawable.menu_ic_group_add) {
                    groupMenu(app, data).show()
                }
                AppAction.REMOVE_FROM_GROUP -> {
                    val group = MenuEdits.groupName(rowId) ?: continue
                    panel.row(text(R.string.menu_remove_from_group), R.drawable.menu_ic_group_remove) {
                        edit { MenuEdits.removeFromGroup(it, group, pkg) }
                    }
                }
                AppAction.HIDE -> panel.row(text(R.string.menu_hide), R.drawable.menu_ic_hide) {
                    edit { MenuEdits.hide(it, pkg) }
                }
                AppAction.APP_INFO -> panel.row(text(R.string.menu_app_info), R.drawable.menu_ic_info) {
                    Shortcuts.settingsPage(
                        activity,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)),
                    )
                }
                AppAction.UNINSTALL -> panel.row(text(R.string.menu_uninstall), R.drawable.menu_ic_uninstall) {
                    Shortcuts.start(activity, Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
                }
            }
        }
        return panel
    }

    /** "Add to group": the groups the app isn't in yet, then "New group…". */
    private fun groupMenu(app: AppEntry, data: StoreData): SidePanel {
        val pkg = app.packageName
        val panel = SidePanel(activity, text(R.string.menu_add_to_group))
        for (group in MenuEdits.groupsWithout(data, pkg)) {
            panel.row(group.name, R.drawable.menu_ic_group) { edit { MenuEdits.addToGroup(it, group.name, pkg) } }
        }
        panel.row(text(R.string.menu_new_group), R.drawable.menu_ic_add) {
            TextPrompt.show(activity, text(R.string.menu_new_group_title)) { name ->
                edit { MenuEdits.createGroup(it, name, pkg) }
            }
        }
        return panel
    }

    /** Runs [change] on the store on IO, then tells Home on the main thread. */
    private fun edit(change: (StoreData) -> StoreData) {
        val store = den.store
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { store.update(change) }.isSuccess }
            if (saved && !activity.isDestroyed) onChanged()
        }
    }

    /** Opens the app [pkg] (its TV entry, else its phone entry) and records it in Recents. */
    private fun openPackage(pkg: String) {
        val pm = activity.packageManager
        scope.launch {
            val intent = withContext(Dispatchers.IO) {
                runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            }
            if (!alive()) return@launch
            val opened = intent != null &&
                Shortcuts.tryStart(activity, intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            if (!opened) {
                Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val store = den.store
            launch(Dispatchers.IO) {
                runCatching { store.update { it.copy(recents = Recents.record(it.recents, pkg)) } }
            }
        }
    }

    private fun alive() = !activity.isFinishing && !activity.isDestroyed

    private fun text(id: Int): String = activity.getString(id)

    private companion object {
        /**
         * Menu work is a few milliseconds of IO, and a store write must finish even if Home goes away meanwhile, so it
         * runs here rather than in a scope a short-lived HomeMenus would have to cancel.
         */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        /** Main thread only: a second hold while the first menu is still loading doesn't open it twice. */
        var opening = false
    }
}
