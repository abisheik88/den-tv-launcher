package com.abisheik.den.search

import com.abisheik.den.apps.AppEntry
import com.abisheik.den.media.ProgramItem
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.search.SearchIndex.Companion.NO_MATCH
import com.abisheik.den.search.SearchIndex.Companion.SUBSTRING
import com.abisheik.den.search.SearchIndex.Companion.TITLE_PREFIX
import com.abisheik.den.search.SearchIndex.Companion.WORD_PREFIX
import com.abisheik.den.store.StoreData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private fun index(vararg titles: String) = SearchIndex.of(titles.toList()) { it }

    @Test fun normalizeFoldsCaseAccentsAndPunctuation() {
        assertEquals("pokemon", SearchIndex.normalize("Pokémon"))
        assertEquals("amelie", SearchIndex.normalize("AMÉLIE"))
        assertEquals("greys anatomy", SearchIndex.normalize("Grey’s Anatomy"))
        assertEquals("tom jerry", SearchIndex.normalize("  Tom & Jerry!! "))
        assertEquals("spider man no way home", SearchIndex.normalize("Spider-Man: No Way Home"))
        assertEquals("", SearchIndex.normalize(" -- "))
    }

    @Test fun normalizeKeepsNonLatinLetters() {
        assertEquals("進撃の巨人", SearchIndex.normalize("進撃の巨人"))
    }

    @Test fun rankTiers() {
        assertEquals(TITLE_PREFIX, SearchIndex.rank("Prime Video", "prime"))
        assertEquals(TITLE_PREFIX, SearchIndex.rank("Prime Video", "PRIME vi"))
        assertEquals(WORD_PREFIX, SearchIndex.rank("Prime Video", "vid"))
        assertEquals(WORD_PREFIX, SearchIndex.rank("Prime Video", "vid pri"))
        assertEquals(SUBSTRING, SearchIndex.rank("JioHotstar", "star"))
        assertEquals(SUBSTRING, SearchIndex.rank("Prime Video", "primevideo"))
        assertEquals(NO_MATCH, SearchIndex.rank("Prime Video", "netflix"))
        assertEquals(NO_MATCH, SearchIndex.rank("Prime Video", "  "))
        assertEquals(NO_MATCH, SearchIndex.rank("", "a"))
    }

    @Test fun accentInsensitiveBothWays() {
        assertEquals(TITLE_PREFIX, SearchIndex.rank("Pokémon Horizons", "pokemon"))
        assertEquals(TITLE_PREFIX, SearchIndex.rank("Pokemon Horizons", "Pokémon"))
    }

    @Test fun wordPrefixRanksBeforeSubstring() {
        val hits = index("Superstar", "The Star", "Star Wars", "Hotstar Specials").match("star")
        assertEquals(listOf("Star Wars", "The Star", "Superstar", "Hotstar Specials"), hits)
    }

    @Test fun sameRankKeepsInputOrder() {
        assertEquals(listOf("Bleach", "Black Clover", "Blue Lock"), index("Bleach", "Black Clover", "Blue Lock").match("bl"))
    }

    @Test fun everyQueryWordMustMatch() {
        val idx = index("One Piece", "One Punch Man", "Piece of Cake")
        assertEquals(listOf("One Piece"), idx.match("one pie"))
        assertEquals(emptyList<String>(), idx.match("one cake"))
    }

    @Test fun blankQueryMatchesNothing() {
        assertTrue(index("Anything").match("").isEmpty())
        assertTrue(index("Anything").match(" ' ").isEmpty())
    }

    @Test fun atMostTwentyPerRow() {
        val idx = SearchIndex.of((1..50).map { "Episode $it" }) { it }
        assertEquals(SearchIndex.MAX_PER_ROW, idx.match("episode").size)
        assertEquals("Episode 1", idx.match("episode").first())
        assertEquals(3, idx.match("episode", limit = 3).size)
    }

    // ---- Catalog ----

    private fun app(pkg: String, label: String) = AppEntry(pkg, label, "$pkg/.Main", leanback = true, userInstalled = true)

    private fun resume(key: String, title: String, engaged: Long, pkg: String = "p") =
        ResumeItem(key, pkg, title, null, null, null, null, 0, 0, engaged)

    private fun program(key: String, title: String, pkg: String = "p") =
        ProgramItem(key, pkg, title, null, null, 1.78f, null)

    @Test fun catalogLeavesOutHiddenAppsAndTheirMedia() {
        val catalog = SearchCatalog.build(
            apps = listOf(app("a", "Anime Hub"), app("h", "Anime Secret")),
            data = StoreData(hidden = setOf("h"), showContinueWatching = true),
            resume = listOf(resume("h/1", "Anime show", 5, pkg = "h"), resume("a/1", "Anime film", 4, pkg = "a")),
            programs = listOf(program("h/2", "Anime clip", pkg = "h"), program("a/2", "Anime trailer", pkg = "a")),
        )
        val r = catalog.search("anime")
        assertEquals(listOf("Anime Hub"), r.apps.map { it.label })
        assertEquals(listOf("Anime film"), r.resume.map { it.title })
        assertEquals(listOf("Anime trailer"), r.programs.map { it.title })
    }

    @Test fun catalogSearchesEveryResumeItemNewestFirstAndHonoursDismissed() {
        val items = (1..43).map { resume("p/$it", "Show $it", engaged = it.toLong()) }
        val catalog = SearchCatalog.build(emptyList(), StoreData(dismissed = mapOf("p/43" to 43L), showContinueWatching = true), resume = items)
        val hits = catalog.search("show").resume
        assertEquals(SearchIndex.MAX_PER_ROW, hits.size)
        assertEquals("Show 42", hits.first().title)
        // Older than Home's 20 newest, still found.
        assertTrue(catalog.search("show 3").resume.any { it.title == "Show 3" })
    }

    @Test fun dismissedItemReturnsWhenRepublishedNewer() {
        val catalog = SearchCatalog.build(emptyList(), StoreData(dismissed = mapOf("p/1" to 10L), showContinueWatching = true), resume = listOf(resume("p/1", "Dune", 11)))
        assertEquals(1, catalog.search("dune").resume.size)
    }

    @Test fun catalogShowsAProgrammeOncePerApp() {
        val catalog = SearchCatalog.build(
            emptyList(), StoreData(),
            programs = listOf(
                program("c/1", "Frieren", pkg = "c"),
                program("c/1", "Frieren", pkg = "c"),
                program("c/9", "FRIEREN", pkg = "c"),
                program("n/1", "Frieren", pkg = "n"),
            ),
        )
        assertEquals(listOf("c/1", "n/1"), catalog.search("frieren").programs.map { it.key })
    }

    @Test fun emptyCatalog() {
        assertTrue(SearchCatalog.EMPTY.search("x").isEmpty)
    }

    @Test fun noContinueWatchingInSearchWhileItIsOff() {
        val catalog = SearchCatalog.build(emptyList(), StoreData(), resume = listOf(resume("p/1", "Dune", 11)))
        assertEquals(0, catalog.search("dune").resume.size)
    }

    @Test fun programmeResultsAreGroupedByApp() {
        fun prog(key: String, pkg: String, title: String) = com.abisheik.den.media.ProgramItem(key, pkg, title, null, null, 1.78f, null)
        val catalog = SearchCatalog.build(
            emptyList(), StoreData(),
            programs = listOf(prog("n/1", "nuvio", "Parasite"), prog("s/1", "stremio", "Parasite"), prog("n/2", "nuvio", "Paradise")),
        )
        val groups = catalog.search("para").programsByApp
        assertEquals(listOf("nuvio", "stremio"), groups.map { it.first })
        assertEquals(listOf("Paradise", "Parasite"), groups[0].second.map { it.title }.sorted())
        assertEquals(listOf("Parasite"), groups[1].second.map { it.title })
    }

    @Test fun searchInAppsPutsYouTubeFirstThenDockThenAlphabetical() {
        fun app(pkg: String, label: String) = AppEntry(pkg, label, "$pkg/.Main", leanback = true, userInstalled = true)
        val apps = listOf(app("vlc", "VLC"), app("com.google.android.youtube.tv", "YouTube"), app("hs", "JioHotstar"),
            app("cr", "Crunchyroll"), app("com.mediatek.tv.oneworld.tvcenter", "TV"), app("nf", "Netflix"))
        val picked = SearchInApps.pick(apps, setOf("vlc", "hs", "cr", "com.mediatek.tv.oneworld.tvcenter"), dock = listOf("hs"))
        assertEquals(listOf("com.google.android.youtube.tv", "hs", "cr", "vlc"), picked.map { it.packageName })
    }
}
