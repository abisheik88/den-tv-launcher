package com.abisheik.den.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemetaTest {
    private val json = """{"metas":[
        {"id":"tt6751668","type":"movie","name":"Parasite","poster":"https://img/p.jpg","releaseInfo":"2019"},
        {"id":"kitsu:1","type":"movie","name":"Not imdb"},
        {"id":"tt0000002","type":"movie","name":"  "},
        {"id":"tt0000003","type":"channel","name":"Odd"},
        {"id":"tt0000004","type":"movie","name":"No poster","poster":""}
    ]}"""

    @Test fun parsesOnlyImdbMoviesAndSeriesWithNames() {
        val items = CinemetaParser.parse(json)
        assertEquals(listOf("tt6751668", "tt0000004"), items.map { it.id })
        assertEquals("2019", items[0].year)
        assertEquals(null, items[1].poster)
    }

    @Test fun badJsonGivesNothing() {
        assertEquals(emptyList<CatalogItem>(), CinemetaParser.parse("{nope"))
        assertEquals(emptyList<CatalogItem>(), CinemetaParser.parse("""{"other":1}"""))
    }

    @Test fun mergeAlternatesAndDedupes() {
        fun i(id: String, t: String) = CatalogItem(id, t, id, null, null)
        val merged = CinemetaParser.merge(listOf(i("m1", "movie"), i("m2", "movie"), i("x", "movie")), listOf(i("s1", "series"), i("x", "series")))
        assertEquals(listOf("m1", "s1", "m2", "x"), merged.map { it.id })
    }

    @Test fun urlEncodesTheQuery() {
        val u = CinemetaParser.url("movie", " the dark knight ")
        assertEquals("https://v3-cinemeta.strem.io/catalog/movie/top/search=the%20dark%20knight.json", u)
        assertTrue(CinemetaParser.url("series", "a&b").endsWith("search=a%26b.json"))
    }
}
