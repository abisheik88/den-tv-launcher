package com.abisheik.den.home

import com.abisheik.den.store.StoreData

object Recents {
    /** [pkg] moved to the front, no duplicates, at most [StoreData.MAX_RECENTS]. */
    fun record(recents: List<String>, pkg: String): List<String> =
        (listOf(pkg) + recents.filter { it != pkg }).take(StoreData.MAX_RECENTS)
}
