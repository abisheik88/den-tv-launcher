package com.abisheik.den.ui.posters

import com.abisheik.den.home.HomeRow
import com.abisheik.den.home.ProgramsRow
import com.abisheik.den.home.ResumeRow
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem

/** One card in a poster row. [key] is stable across refreshes and unique within a row. */
sealed interface Poster {
    val key: String

    /** A Continue watching item: picture, progress bar, resumes on OK. */
    data class Resume(val item: ResumeItem) : Poster {
        override val key: String get() = "r:" + item.key
    }

    /** A programme in an app row. */
    data class Program(val item: ProgramItem) : Poster {
        override val key: String get() = "p:" + item.key
    }

    /** Continue watching without READ_TV_LISTINGS: opens Den's App info page. */
    data object AllowListings : Poster {
        override val key: String get() = "#allow_listings"
    }

    companion object {
        /** The cards of a poster row, one per key. A Continue watching row without items is the permission card. */
        fun listFor(row: HomeRow): List<Poster> = when (row) {
            is ResumeRow ->
                if (row.items.isEmpty()) listOf(AllowListings) else row.items.map { Resume(it) }.distinctBy { it.key }
            is ProgramsRow -> row.items.map { Program(it) }.distinctBy { it.key }
            else -> emptyList()
        }
    }
}
