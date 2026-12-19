package com.jayveerraj.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class GroupingTest {
    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun item(id: Long, at: LocalDateTime, album: Long = 1, video: Boolean = false, mime: String = if (video) "video/mp4" else "image/jpeg") =
        MediaItem(
            id = id,
            isVideo = video,
            name = "$id",
            mimeType = mime,
            dateMillis = at.atZone(ist).toInstant().toEpochMilli(),
            albumId = album,
            albumName = "Album $album",
        )

    @Test
    fun takenDateWinsThenModifiedThenAdded() {
        assertEquals(5_000L, effectiveDateMillis(takenMillis = 5_000, modifiedSeconds = 9, addedSeconds = 7))
        assertEquals(9_000L, effectiveDateMillis(takenMillis = 0, modifiedSeconds = 9, addedSeconds = 7))
        assertEquals(7_000L, effectiveDateMillis(takenMillis = 0, modifiedSeconds = 0, addedSeconds = 7))
    }

    @Test
    fun groupsByLocalDayKeepingOrder() {
        val items = listOf(
            item(3, LocalDateTime.of(2026, 12, 20, 0, 15)),
            item(2, LocalDateTime.of(2026, 12, 19, 23, 50)),
            item(1, LocalDateTime.of(2026, 12, 19, 8, 0)),
        )
        val days = groupByDay(items, ist)
        assertEquals(listOf(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 19)), days.map { it.day })
        assertEquals(listOf(listOf(3L), listOf(2L, 1L)), days.map { section -> section.items.map { it.id } })
    }

    @Test
    fun dayDependsOnTimeZone() {
        // 00:15 in India is still the previous day in UTC.
        val days = groupByDay(listOf(item(1, LocalDateTime.of(2026, 12, 20, 0, 15))), ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 19), days.single().day)
    }

    @Test
    fun albumsUseNewestCoverAndCountAndSortByNewest() {
        val items = listOf(
            item(4, LocalDateTime.of(2026, 12, 20, 10, 0), album = 2),
            item(3, LocalDateTime.of(2026, 12, 19, 10, 0), album = 1),
            item(2, LocalDateTime.of(2026, 12, 18, 10, 0), album = 2),
            item(1, LocalDateTime.of(2026, 12, 17, 10, 0), album = 1),
        ).shuffled()
        val albums = albumsOf(items)
        assertEquals(listOf(2L, 1L), albums.map { it.id })
        assertEquals(listOf(4L, 3L), albums.map { it.cover.id })
        assertEquals(listOf(2, 2), albums.map { it.count })
    }

    @Test
    fun gridHasHeaderBeforeEachDay() {
        val days = groupByDay(
            listOf(item(2, LocalDateTime.of(2026, 12, 20, 9, 0)), item(1, LocalDateTime.of(2026, 12, 19, 9, 0))),
            ist,
        )
        val entries = gridEntries(days)
        assertEquals(
            listOf("header", "cell", "header", "cell"),
            entries.map { if (it is GridEntry.Header) "header" else "cell" },
        )
    }

    @Test
    fun shareTypeIsNarrowestCommonType() {
        val now = LocalDateTime.of(2026, 12, 20, 9, 0)
        val jpeg = item(1, now)
        val png = item(2, now, mime = "image/png")
        val mp4 = item(3, now, video = true)
        assertEquals("image/jpeg", shareMimeType(listOf(jpeg)))
        assertEquals("image/*", shareMimeType(listOf(jpeg, png)))
        assertEquals("*/*", shareMimeType(listOf(jpeg, mp4)))
    }
}
