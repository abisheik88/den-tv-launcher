package com.abisheik.den.ui.menu

import android.app.Activity
import com.abisheik.den.apps.AppEntry
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem

/**
 * The hold-OK menus on Home, shown as a SidePanel. [onChanged] is called after the menu changed the store, so Home
 * reloads. Owned by task D2; Home (D1 for posters, D2 for apps) only calls these.
 */
class HomeMenus(private val activity: Activity, private val onChanged: () -> Unit) {
    /** An app tile in the row [rowId] (a HomeRow.id). [onMove] starts move mode for that tile in that row. */
    fun forApp(app: AppEntry, rowId: String, onMove: () -> Unit) {}

    /** A Continue watching card: Open app, Remove from row. */
    fun forResume(item: ResumeItem) {}

    /** An app-row card: Open app, Hide this row. */
    fun forProgram(row: ProgramsRow, item: ProgramItem) {}
}
