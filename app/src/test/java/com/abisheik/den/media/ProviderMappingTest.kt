package com.abisheik.den.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Column names are written out, so these tests also pin the TvContract names the mapping reads. */
class ProviderMappingTest {
    private fun row(vararg pairs: Pair<String, Any?>) = ProviderMapping.Row { pairs.toMap()[it] }

    private fun watchNext(vararg extra: Pair<String, Any?>) = row(
        "_id" to 7L,
        "package_name" to "com.google.android.youtube.tv",
        "title" to "Show",
        *extra,
    )

    private fun program(vararg extra: Pair<String, Any?>) = row(
        "_id" to 3L,
        "package_name" to "app.nuvio",
        "title" to "Film",
        *extra,
    )

    // Watch Next

    @Test fun fullWatchNextRow() {
        val item = ProviderMapping.toResumeItem(
            watchNext(
                "internal_provider_id" to "vid42",
                "season_display_number" to "1",
                "episode_display_number" to "1043",
                "episode_title" to "Pilot",
                "poster_art_uri" to "https://p",
                "thumbnail_uri" to "https://t",
                "intent_uri" to "intent://x#Intent;end",
                "last_playback_position_millis" to 60_000L,
                "duration_millis" to 600_000L,
                "last_engagement_time_utc_millis" to 1_700_000_000_000L,
                "browsable" to 1L,
            )
        )!!
        assertEquals("com.google.android.youtube.tv/vid42", item.key)
        assertEquals("Show", item.title)
        assertEquals("S1 E1043 · Pilot", item.subtitle)
        assertEquals("https://p", item.posterUri)
        assertEquals("https://t", item.heroUri)
        assertEquals("intent://x#Intent;end", item.intentUri)
        assertEquals(60_000L, item.positionMs)
        assertEquals(600_000L, item.durationMs)
        assertEquals(1_700_000_000_000L, item.lastEngagementMs)
    }

    @Test fun missingTitleOrPackageIsSkipped() {
        assertNull(ProviderMapping.toResumeItem(watchNext("title" to null)))
        assertNull(ProviderMapping.toResumeItem(watchNext("title" to "  ")))
        assertNull(ProviderMapping.toResumeItem(watchNext("package_name" to null)))
        assertNull(ProviderMapping.toResumeItem(watchNext("_id" to null)))
    }

    @Test fun keyFallsBackToRowId() {
        assertEquals("com.google.android.youtube.tv/7", ProviderMapping.toResumeItem(watchNext())!!.key)
        assertEquals("com.google.android.youtube.tv/7", ProviderMapping.toResumeItem(watchNext("internal_provider_id" to ""))!!.key)
    }

    @Test fun missingNumbersAreZero() {
        val item = ProviderMapping.toResumeItem(watchNext("duration_millis" to null, "last_playback_position_millis" to "junk"))!!
        assertEquals(0L, item.durationMs)
        assertEquals(0L, item.positionMs)
        assertEquals(0L, item.lastEngagementMs)
        assertEquals(0f, item.progress)
    }

    @Test fun numericTextIsAccepted() {
        val item = ProviderMapping.toResumeItem(watchNext("duration_millis" to "1000", "season_display_number" to 2L))!!
        assertEquals(1000L, item.durationMs)
        assertEquals("S2", item.subtitle)
    }

    @Test fun subtitleVariants() {
        assertEquals("S1 E2 · Pilot", ProviderMapping.subtitle("1", "2", "Pilot"))
        assertEquals("S1 E2", ProviderMapping.subtitle("1", "2", null))
        assertEquals("E2 · Pilot", ProviderMapping.subtitle(null, "2", "Pilot"))
        assertEquals("S3 · Pilot", ProviderMapping.subtitle("3", null, "Pilot"))
        assertEquals("Pilot", ProviderMapping.subtitle(null, null, "Pilot"))
        assertNull(ProviderMapping.subtitle(null, null, null))
        assertNull(ProviderMapping.toResumeItem(watchNext())!!.subtitle)
    }

    @Test fun posterAndHeroFallBackToEachOther() {
        val onlyThumb = ProviderMapping.toResumeItem(watchNext("thumbnail_uri" to "https://t"))!!
        assertEquals("https://t", onlyThumb.posterUri)
        assertEquals("https://t", onlyThumb.heroUri)
        val onlyPoster = ProviderMapping.toResumeItem(watchNext("poster_art_uri" to "https://p"))!!
        assertEquals("https://p", onlyPoster.posterUri)
        assertEquals("https://p", onlyPoster.heroUri)
        val none = ProviderMapping.toResumeItem(watchNext())!!
        assertNull(none.posterUri)
        assertNull(none.heroUri)
    }

    @Test fun nonBrowsableWatchNextIsSkipped() {
        assertNull(ProviderMapping.toResumeItem(watchNext("browsable" to 0L)))
        assertTrue(ProviderMapping.toResumeItem(watchNext("browsable" to null)) != null)
    }

    @Test fun malformedRowIsSkippedNotTheOthers() {
        val throwing = ProviderMapping.Row { throw IllegalStateException("bad column") }
        val blobTitle = watchNext("title" to byteArrayOf(1, 2))
        val out = ProviderMapping.resumeItemsFrom(
            sequenceOf(watchNext("_id" to 1L), throwing, blobTitle, watchNext("title" to null), watchNext("_id" to 2L))
        )
        assertEquals(listOf("com.google.android.youtube.tv/1", "com.google.android.youtube.tv/2"), out.map { it.key })
    }

    // Channels

    @Test fun previewChannelIsKeptWhateverBrowsable() {
        val ch = ProviderMapping.toChannelInfo(
            row("_id" to 5L, "package_name" to "com.google.android.youtube.tv", "type" to "TYPE_PREVIEW",
                "display_name" to "Recommended", "browsable" to 0L)
        )
        assertEquals(ChannelInfo(5L, "com.google.android.youtube.tv", "Recommended"), ch)
    }

    @Test fun nonPreviewChannelIsIgnored() {
        assertNull(ProviderMapping.toChannelInfo(row("_id" to 5L, "package_name" to "p", "type" to "TYPE_DVB_T", "display_name" to "BBC")))
        assertNull(ProviderMapping.toChannelInfo(row("_id" to 5L, "package_name" to "p", "display_name" to "x")))
        assertNull(ProviderMapping.toChannelInfo(row("package_name" to "p", "type" to "TYPE_PREVIEW")))
    }

    @Test fun channelsFromKeepsOnlyPreview() {
        val out = ProviderMapping.channelsFrom(
            sequenceOf(
                row("_id" to 1L, "package_name" to "a", "type" to "TYPE_PREVIEW", "display_name" to "A"),
                row("_id" to 2L, "package_name" to "b", "type" to "TYPE_OTHER", "display_name" to "B"),
                row("_id" to 3L, "package_name" to "c", "type" to "TYPE_PREVIEW"),
            )
        )
        assertEquals(listOf(1L, 3L), out.map { it.id })
        assertEquals("", out[1].name)
    }

    // Programmes

    @Test fun aspectMapping() {
        assertEquals(1.78f, ProviderMapping.aspect(0), 0f)
        assertEquals(1.5f, ProviderMapping.aspect(1), 0f)
        assertEquals(1.33f, ProviderMapping.aspect(2), 0f)
        assertEquals(1f, ProviderMapping.aspect(3), 0f)
        assertEquals(0.67f, ProviderMapping.aspect(4), 0f)
        assertEquals(1.78f, ProviderMapping.aspect(99), 0f)
        assertEquals(1.78f, ProviderMapping.aspect(null), 0f)
    }

    @Test fun programAspectFollowsThePictureUsed() {
        val poster = ProviderMapping.toProgramItem(
            program("poster_art_uri" to "https://p", "poster_art_aspect_ratio" to 4L,
                "thumbnail_uri" to "https://t", "poster_thumbnail_aspect_ratio" to 0L)
        )!!
        assertEquals("https://p", poster.posterUri)
        assertEquals(0.67f, poster.aspect, 0f)
        val thumb = ProviderMapping.toProgramItem(program("thumbnail_uri" to "https://t", "poster_thumbnail_aspect_ratio" to 3L))!!
        assertEquals("https://t", thumb.posterUri)
        assertEquals(1f, thumb.aspect, 0f)
        assertEquals(1.78f, ProviderMapping.toProgramItem(program())!!.aspect, 0f)
    }

    @Test fun programFields() {
        val p = ProviderMapping.toProgramItem(
            program("internal_provider_id" to "m1", "episode_display_number" to "4", "intent_uri" to "nuvio://m1")
        )!!
        assertEquals("app.nuvio/m1", p.key)
        assertEquals("Film", p.title)
        assertEquals("E4", p.subtitle)
        assertEquals("nuvio://m1", p.intentUri)
        assertNull(ProviderMapping.toProgramItem(program("title" to null)))
    }

    @Test fun nonBrowsableProgramIsSkipped() {
        assertNull(ProviderMapping.toProgramItem(program("browsable" to 0L)))
        val out = ProviderMapping.programsFrom(
            sequenceOf(program("_id" to 1L), program("_id" to 2L, "browsable" to 0L), program("_id" to 3L, "browsable" to 1L)),
            limit = 20,
        )
        assertEquals(listOf("app.nuvio/1", "app.nuvio/3"), out.map { it.key })
    }

    @Test fun programsKeepPublishedOrderAndStopAtLimit() {
        val rows = (1L..30L).map { program("_id" to it) }.asSequence()
        val out = ProviderMapping.programsFrom(rows, limit = 20)
        assertEquals((1L..20L).map { "app.nuvio/$it" }, out.map { it.key })
        assertTrue(ProviderMapping.programsFrom(rows, limit = 0).isEmpty())
    }

    @Test fun programsSortByWeightWhenPresent() {
        val out = ProviderMapping.programsFrom(
            sequenceOf(
                program("_id" to 1L, "weight" to 1L),
                program("_id" to 2L),
                program("_id" to 3L, "weight" to 5L),
                program("_id" to 4L, "weight" to 1L),
            ),
            limit = 3,
        )
        assertEquals(listOf("app.nuvio/3", "app.nuvio/1", "app.nuvio/4"), out.map { it.key })
    }

    @Test fun projectionsNameEveryColumnRead() {
        assertTrue("browsable" in ProviderMapping.WATCH_NEXT_PROJECTION)
        assertTrue("last_engagement_time_utc_millis" in ProviderMapping.WATCH_NEXT_PROJECTION)
        assertTrue("weight" in ProviderMapping.PROGRAM_PROJECTION)
        assertTrue("type" in ProviderMapping.CHANNEL_PROJECTION)
        assertEquals(14, ProviderMapping.WATCH_NEXT_PROJECTION.toSet().size)
        assertEquals(14, ProviderMapping.PROGRAM_PROJECTION.toSet().size)
    }
}
