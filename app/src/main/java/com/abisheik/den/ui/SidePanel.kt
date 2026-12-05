package com.abisheik.den.ui

import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.abisheik.den.R

/**
 * The floating panel on the right used by Inputs, the Quick panel and the hold-OK menus: an optional title and a
 * list of rows. Choosing a row closes the panel, then runs its action. Back closes it.
 */
class SidePanel(private val activity: Activity, title: CharSequence?) {
    private val dialog = Dialog(activity, R.style.Theme_Den_Panel)
    private val root: View = activity.layoutInflater.inflate(R.layout.den_side_panel, null)
    private val rows: LinearLayout = root.findViewById(R.id.panelRows)

    init {
        val titleView = root.findViewById<TextView>(R.id.panelTitle)
        if (title == null) titleView.visibility = View.GONE else titleView.text = title
    }

    fun row(text: CharSequence, @DrawableRes icon: Int = 0, enabled: Boolean = true, action: () -> Unit): SidePanel {
        val row = activity.layoutInflater.inflate(R.layout.den_side_panel_row, rows, false) as TextView
        row.text = text
        if (icon != 0) row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        row.isEnabled = enabled
        row.isFocusable = enabled
        row.setOnClickListener {
            dialog.dismiss()
            action()
        }
        rows.addView(row)
        return this
    }

    /** A line of text that can't be focused, e.g. "No inputs found". */
    fun note(text: CharSequence): SidePanel {
        val note = activity.layoutInflater.inflate(R.layout.den_side_panel_row, rows, false) as TextView
        note.text = text
        note.isEnabled = false
        note.isFocusable = false
        rows.addView(note)
        return this
    }

    fun setOnDismiss(listener: () -> Unit): SidePanel {
        dialog.setOnDismissListener { listener() }
        return this
    }

    fun show() {
        dialog.setContentView(root)
        dialog.window?.let { w ->
            w.setGravity(Gravity.END or Gravity.CENTER_VERTICAL)
            val lp = w.attributes
            lp.x = activity.resources.getDimensionPixelSize(R.dimen.den_edge)
            w.attributes = lp
        }
        dialog.show()
        (0 until rows.childCount).map { rows.getChildAt(it) }.firstOrNull { it.isFocusable }?.requestFocus()
    }

    fun dismiss() = dialog.dismiss()
}
