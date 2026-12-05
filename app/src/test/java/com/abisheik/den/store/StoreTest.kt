package com.abisheik.den.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val full = StoreData(
        dock = listOf("a", "b"),
        pinned = listOf("c"),
        hidden = setOf("z", "y"),
        recents = listOf("c", "a"),
        groups = listOf(AppGroup("Anime", listOf("x", "w"))),
        enabledChannels = setOf(12L, 7L),
        dismissed = mapOf("p/1" to 1000L),
        greetingName = "Sam",
    )

    @Test fun codecRoundTrip() {
        assertEquals(full, StoreCodec.decode(StoreCodec.encode(full)))
    }

    @Test fun missingKeysTakeDefaults() {
        assertEquals(StoreData(), StoreCodec.decode("{}"))
        assertEquals(StoreData(greetingName = ""), StoreCodec.decode("""{"greetingName": ""}"""))
    }

    @Test fun recentsCappedOnRead() {
        val json = """{"recents": [${(1..15).joinToString { "\"p$it\"" }}]}"""
        assertEquals(StoreData.MAX_RECENTS, StoreCodec.decode(json).recents.size)
    }

    @Test fun storeSavesAndLoads() {
        val store = Store(tmp.root)
        assertEquals(StoreData(), store.load())
        store.save(full)
        assertEquals(full, store.load())
    }

    @Test fun updateWritesTheChange() {
        val store = Store(tmp.root)
        store.update { it.copy(greetingName = "Kim") }
        assertEquals("Kim", store.load().greetingName)
    }

    @Test fun corruptFileIsSetAsideAndDefaultsUsed() {
        File(tmp.root, "store.json").writeText("{not json")
        assertEquals(StoreData(), Store(tmp.root).load())
        assertTrue(File(tmp.root, "store.json.bad").exists())
    }
}
