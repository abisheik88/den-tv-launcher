package com.abisheik.den.ui.settings

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.abisheik.den.R

/** What choosing a settings row does. Plain data, so a rebuilt list diffs cleanly. */
sealed interface SettingsAction {
    data class Channel(val id: Long, val on: Boolean) : SettingsAction
    data class Group(val name: String) : SettingsAction
    data class Unhide(val pkg: String) : SettingsAction
    data class ResumeApp(val pkg: String, val on: Boolean) : SettingsAction
    data class ResumeMaster(val on: Boolean) : SettingsAction
    data object GreetingName : SettingsAction
    /** An information row: focusable so the list can scroll to it, but it does nothing. */
    data object None : SettingsAction
}

/** One line of the settings list. [key] is stable across rebuilds. */
sealed interface SettingsItem {
    val key: String

    data class Header(override val key: String, val title: String) : SettingsItem

    data class Note(override val key: String, val text: String) : SettingsItem

    data class Row(
        override val key: String,
        val title: String,
        val action: SettingsAction,
        val subtitle: String? = null,
        val value: String? = null,
        /** null: no switch; else the switch's state. */
        val toggle: Boolean? = null,
        /** The second line in a fixed-width face (a command to type). */
        val mono: Boolean = false,
    ) : SettingsItem
}

class SettingsAdapter(private val onChoose: (SettingsItem.Row) -> Unit) :
    ListAdapter<SettingsItem, RecyclerView.ViewHolder>(Diff) {
    private val ids = HashMap<String, Long>()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = ids.getOrPut(getItem(position).key) { ids.size.toLong() }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SettingsItem.Header -> HEADER
        is SettingsItem.Note -> NOTE
        is SettingsItem.Row -> ROW
    }

    /** True when the item at [position] can take focus. */
    fun isRow(position: Int): Boolean = position in 0 until itemCount && getItem(position) is SettingsItem.Row

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            HEADER -> TextHolder(inflater.inflate(R.layout.settings_header, parent, false) as TextView)
            NOTE -> TextHolder(inflater.inflate(R.layout.settings_note, parent, false) as TextView)
            else -> RowHolder(inflater.inflate(R.layout.settings_row, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is SettingsItem.Header -> (holder as TextHolder).text.text = item.title
            is SettingsItem.Note -> (holder as TextHolder).text.text = item.text
            is SettingsItem.Row -> (holder as RowHolder).bind(item)
        }
    }

    private class TextHolder(val text: TextView) : RecyclerView.ViewHolder(text)

    private inner class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.rowTitle)
        private val subtitle: TextView = view.findViewById(R.id.rowSubtitle)
        private val value: TextView = view.findViewById(R.id.rowValue)
        private val switch: View = view.findViewById(R.id.rowSwitch)
        private var row: SettingsItem.Row? = null

        init {
            view.setOnClickListener { row?.let(onChoose) }
        }

        fun bind(r: SettingsItem.Row) {
            row = r
            title.text = r.title
            subtitle.text = r.subtitle
            subtitle.visibility = if (r.subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE
            subtitle.typeface = if (r.mono) Typeface.MONOSPACE else Typeface.DEFAULT
            value.text = r.value
            value.visibility = if (r.value.isNullOrEmpty()) View.GONE else View.VISIBLE
            switch.visibility = if (r.toggle == null) View.GONE else View.VISIBLE
            // The switch copies the row's state: "activated" is on.
            itemView.isActivated = r.toggle == true
            itemView.contentDescription = listOfNotNull(r.title, r.value, r.subtitle).joinToString(", ")
        }
    }

    private object Diff : DiffUtil.ItemCallback<SettingsItem>() {
        override fun areItemsTheSame(a: SettingsItem, b: SettingsItem) = a.key == b.key
        override fun areContentsTheSame(a: SettingsItem, b: SettingsItem) = a == b
        override fun getChangePayload(a: SettingsItem, b: SettingsItem): Any = Unit
    }

    private companion object {
        const val HEADER = 0
        const val NOTE = 1
        const val ROW = 2
    }
}
