package com.abisheik.den.ui

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import com.abisheik.den.R

/** A small panel with one text field (group names, greeting name). [onDone] gets the trimmed text, never blank. */
object TextPrompt {
    fun show(activity: Activity, title: CharSequence, initial: String = "", onDone: (String) -> Unit) {
        val dialog = Dialog(activity, R.style.Theme_Den_Panel)
        val root = activity.layoutInflater.inflate(R.layout.den_text_prompt, null)
        root.findViewById<TextView>(R.id.promptTitle).text = title
        val input = root.findViewById<EditText>(R.id.promptInput)
        input.setText(initial)
        input.setSelection(initial.length)
        fun done() {
            val text = input.text.toString().trim()
            dialog.dismiss()
            if (text.isNotEmpty()) onDone(text)
        }
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { done(); true } else false
        }
        root.findViewById<View>(R.id.promptOk).setOnClickListener { done() }
        dialog.setContentView(root)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.window?.setLayout(
            activity.resources.getDimensionPixelSize(R.dimen.den_panel_w),
            WindowManager.LayoutParams.WRAP_CONTENT,
        )
        dialog.show()
        input.requestFocus()
    }
}
