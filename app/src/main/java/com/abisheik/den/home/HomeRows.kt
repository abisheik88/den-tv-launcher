package com.abisheik.den.home

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.media.ChannelInfo
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem

/** One row on Home. [id] is stable across refreshes (used for diffing and focus restore). */
sealed interface HomeRow {
    val id: String
    val title: String
}

data class AppsRow(
    override val id: String,
    override val title: String,
    val apps: List<AppEntry>,
    /** Ends the row with the tile that opens the full All apps grid. */
    val allAppsTile: Boolean = false,
) : HomeRow

data class ResumeRow(val items: List<ResumeItem>) : HomeRow {
    override val id: String get() = RowBuilder.CONTINUE
    override val title: String get() = "Continue watching"
}

data class ProgramsRow(val channel: ChannelInfo, val items: List<ProgramItem>) : HomeRow {
    override val id: String get() = "channel:${channel.id}"
    override val title: String get() = channel.name
}

/** A channel with its programmes, as loaded, before RowBuilder decides whether it shows. */
data class ChannelPrograms(val channel: ChannelInfo, val items: List<ProgramItem>)
