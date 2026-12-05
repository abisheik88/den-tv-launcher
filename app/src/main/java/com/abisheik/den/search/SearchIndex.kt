package com.abisheik.den.search

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.store.StoreData
import java.text.Normalizer

/**
 * Title matching for Search. Pure: build it off the main thread once, then [match] is a quick scan with no
 * allocation per entry beyond the hits.
 *
 * Matching ignores case, accents and punctuation. A hit ranks by how it matches, then keeps the order the items
 * came in (apps alphabetical, Continue watching newest first, programmes as published):
 * 1. the title starts with the query ("prime" -> "Prime Video");
 * 2. every query word starts a word of the title ("vid" -> "Prime Video");
 * 3. every query word appears somewhere in the title, or the query appears with the spaces ignored
 *    ("star" -> "JioHotstar", "primevideo" -> "Prime Video").
 */
class SearchIndex<T> private constructor(private val entries: List<Entry<T>>) {
    private class Entry<T>(val item: T, val text: String, val words: List<String>, val compact: String)

    val size: Int get() = entries.size

    /** The best [limit] hits for [query], best first. A blank query matches nothing. */
    fun match(query: String, limit: Int = MAX_PER_ROW): List<T> {
        val q = Query.of(query) ?: return emptyList()
        val hits = ArrayList<Long>()
        entries.forEachIndexed { i, e ->
            val rank = rank(e.text, e.words, e.compact, q)
            // Rank in the high bits, position in the low bits: one sort keeps both orders.
            if (rank != NO_MATCH) hits += (rank.toLong() shl 32) or i.toLong()
        }
        hits.sort()
        return List(minOf(limit, hits.size)) { entries[(hits[it] and 0xFFFFFFFFL).toInt()].item }
    }

    private class Query(val text: String, val words: List<String>, val compact: String) {
        companion object {
            fun of(raw: String): Query? {
                val text = normalize(raw)
                if (text.isEmpty()) return null
                return Query(text, text.split(' '), text.replace(" ", ""))
            }
        }
    }

    companion object {
        const val MAX_PER_ROW = 20
        const val TITLE_PREFIX = 0
        const val WORD_PREFIX = 1
        const val SUBSTRING = 2
        const val NO_MATCH = -1

        private val MARKS = Regex("\\p{Mn}+")
        private val APOSTROPHES = Regex("['’ʼ`]")
        private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

        fun <T> of(items: List<T>, text: (T) -> String): SearchIndex<T> =
            SearchIndex(items.map { item ->
                val t = normalize(text(item))
                Entry(item, t, if (t.isEmpty()) emptyList() else t.split(' '), t.replace(" ", ""))
            })

        /**
         * Lower case, accents removed, apostrophes dropped ("Grey's" -> "greys"), every other run of punctuation or
         * space turned into one space, trimmed.
         */
        fun normalize(text: String): String {
            val stripped = MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "")
            return SEPARATORS.replace(APOSTROPHES.replace(stripped.lowercase(), ""), " ").trim()
        }

        /** How [title] matches [query]: [TITLE_PREFIX], [WORD_PREFIX], [SUBSTRING] or [NO_MATCH]. */
        fun rank(title: String, query: String): Int {
            val q = Query.of(query) ?: return NO_MATCH
            val t = normalize(title)
            return rank(t, if (t.isEmpty()) emptyList() else t.split(' '), t.replace(" ", ""), q)
        }

        private fun rank(text: String, words: List<String>, compact: String, q: Query): Int = when {
            text.isEmpty() -> NO_MATCH
            text.startsWith(q.text) -> TITLE_PREFIX
            q.words.all { w -> words.any { it.startsWith(w) } } -> WORD_PREFIX
            q.words.all { text.contains(it) } || compact.contains(q.compact) -> SUBSTRING
            else -> NO_MATCH
        }
    }
}

/** One search's results, a list per row, each at most [SearchIndex.MAX_PER_ROW] long. */
data class SearchResults(
    val apps: List<AppEntry> = emptyList(),
    val resume: List<ResumeItem> = emptyList(),
    val programs: List<ProgramItem> = emptyList(),
    /** The programme hits grouped by app (package), apps in channel order, each at most [SearchIndex.MAX_PER_ROW]. */
    val programsByApp: List<Pair<String, List<ProgramItem>>> = emptyList(),
) {
    val isEmpty: Boolean get() = apps.isEmpty() && resume.isEmpty() && programs.isEmpty()
}

/**
 * Everything Search can find, indexed once when Search opens. It holds what Home would show: hidden apps and their
 * media are left out, and so are Continue watching items the user removed.
 */
class SearchCatalog private constructor(
    private val apps: SearchIndex<AppEntry>,
    private val resume: SearchIndex<ResumeItem>,
    private val programs: SearchIndex<ProgramItem>,
    private val programsByApp: List<Pair<String, SearchIndex<ProgramItem>>>,
) {
    fun search(query: String): SearchResults =
        SearchResults(
            apps.match(query),
            resume.match(query),
            programs.match(query),
            programsByApp.map { (pkg, index) -> pkg to index.match(query) }.filter { it.second.isNotEmpty() },
        )

    companion object {
        val EMPTY = build(emptyList(), StoreData())

        /**
         * [apps] in the order to show them (Home's grid order); every Continue watching item (not just the 20 Home
         * shows); programmes from every preview channel, in channel order.
         */
        fun build(
            apps: List<AppEntry>,
            data: StoreData,
            resume: List<ResumeItem> = emptyList(),
            programs: List<ProgramItem> = emptyList(),
        ): SearchCatalog {
            val hidden = data.hidden
            val shownApps = apps.filter { it.packageName !in hidden }
            val shownResume = resume
                .filter { it.packageName !in hidden }
                .filter { item -> data.dismissed[item.key]?.let { item.lastEngagementMs > it } ?: true }
                .filter { data.showContinueWatching && it.packageName !in data.resumeHiddenApps }
                .sortedByDescending { it.lastEngagementMs }
                .distinctBy { it.key }
            // An app often lists a title in more than one of its channels: show it once per app (each app has its
            // own group in the results, so the same title from two apps shows under each).
            val shownPrograms = programs
                .filter { it.packageName !in hidden }
                .distinctBy { it.key }
                .distinctBy { it.packageName + '\u0000' + SearchIndex.normalize(it.title) }
            return SearchCatalog(
                SearchIndex.of(shownApps) { it.label },
                SearchIndex.of(shownResume) { it.title },
                SearchIndex.of(shownPrograms) { it.title },
                shownPrograms.groupBy { it.packageName }.map { (pkg, items) -> pkg to SearchIndex.of(items) { it.title } },
            )
        }
    }
}

/** Which apps get a "Search <app>" tile: YouTube (searched through a youtube.com link), then apps that answer
 *  ACTION_SEARCH, dock apps first, the rest alphabetical. The TV app is left out (its search is the channel guide). */
object SearchInApps {
    const val YOUTUBE = "com.google.android.youtube.tv"
    private val EXCLUDED = setOf("com.mediatek.tv.oneworld.tvcenter")

    fun pick(apps: List<AppEntry>, searchable: Set<String>, dock: List<String>): List<AppEntry> {
        val chosen = apps.filter { (it.packageName == YOUTUBE || it.packageName in searchable) && it.packageName !in EXCLUDED }
        return chosen.sortedWith(
            compareBy<AppEntry>(
                { if (it.packageName == YOUTUBE) 0 else 1 },
                { dock.indexOf(it.packageName).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                { it.label.lowercase() },
            ),
        )
    }
}
