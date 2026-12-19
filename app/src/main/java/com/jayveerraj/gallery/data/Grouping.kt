package com.jayveerraj.gallery.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The photos and videos of one day, newest first. */
data class DaySection(val day: LocalDate, val items: List<MediaItem>)

/** One cell of a photo grid: a day's heading or a photo. */
sealed interface GridEntry {
    val key: Any

    data class Header(val section: DaySection) : GridEntry {
        override val key: Any get() = "day-${section.day}"
    }

    data class Cell(val item: MediaItem, val day: LocalDate) : GridEntry {
        override val key: Any get() = item.id
    }
}

val newestFirst: Comparator<MediaItem> =
    compareByDescending<MediaItem> { it.dateMillis }.thenByDescending { it.id }

/**
 * The date shown for a file: when it was taken, else when it was last changed, else when it was added.
 * Screenshots and downloads often have no "date taken".
 */
fun effectiveDateMillis(takenMillis: Long, modifiedSeconds: Long, addedSeconds: Long): Long = when {
    takenMillis > 0 -> takenMillis
    modifiedSeconds > 0 -> modifiedSeconds * 1000
    else -> addedSeconds.coerceAtLeast(0) * 1000
}

/** Splits [items] (already newest first) into days, keeping their order. */
fun groupByDay(items: List<MediaItem>, zone: ZoneId): List<DaySection> {
    val sections = ArrayList<DaySection>()
    var day: LocalDate? = null
    var current = ArrayList<MediaItem>()
    for (item in items) {
        val itemDay = Instant.ofEpochMilli(item.dateMillis).atZone(zone).toLocalDate()
        if (itemDay != day) {
            if (day != null) sections += DaySection(day, current)
            day = itemDay
            current = ArrayList()
        }
        current += item
    }
    if (day != null) sections += DaySection(day, current)
    return sections
}

/** Folders with their newest photo as the cover, the most recently added-to folder first. */
fun albumsOf(items: List<MediaItem>): List<Album> {
    val covers = LinkedHashMap<Long, MediaItem>()
    val counts = HashMap<Long, Int>()
    for (item in items) {
        val current = covers[item.albumId]
        if (current == null || newestFirst.compare(item, current) < 0) covers[item.albumId] = item
        counts[item.albumId] = (counts[item.albumId] ?: 0) + 1
    }
    return covers.values
        .sortedWith(newestFirst)
        .map { cover -> Album(cover.albumId, cover.albumName, cover, counts.getValue(cover.albumId)) }
}

/** The rows of a photo grid: each day's heading followed by its photos. */
fun gridEntries(sections: List<DaySection>): List<GridEntry> = buildList {
    for (section in sections) {
        add(GridEntry.Header(section))
        section.items.forEach { add(GridEntry.Cell(it, section.day)) }
    }
}
