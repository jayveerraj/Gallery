package com.jayveerraj.gallery.data

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** One word of a search. A photo is found only when it matches every term. */
sealed interface SearchTerm {
    data class Year(val year: Int) : SearchTerm
    data class Month(val month: Int) : SearchTerm
    data object Videos : SearchTerm
    data object Photos : SearchTerm
    data object Favourites : SearchTerm
    /** Matches a place, a folder or a file name. */
    data class Text(val text: String) : SearchTerm
}

private val FILLER_WORDS = setOf("and", "&", "+", "in", "at", "of", "from", "with", "the", "on", "during", "all")
private val VIDEO_WORDS = setOf("video", "videos", "movie", "movies", "clip", "clips")
private val PHOTO_WORDS = setOf("photo", "photos", "picture", "pictures", "pic", "pics", "image", "images")
private val FAVOURITE_WORDS = setOf("favourite", "favourites", "favorite", "favorites", "fav", "favs", "liked")

/** Month names and short names ("december", "dec") in [locales], all lower case, to month numbers. */
fun monthNames(locales: List<Locale>): Map<String, Int> = buildMap {
    for (locale in locales) for (month in java.time.Month.entries) {
        for (style in listOf(TextStyle.FULL, TextStyle.SHORT, TextStyle.FULL_STANDALONE, TextStyle.SHORT_STANDALONE)) {
            put(normalize(month.getDisplayName(style, locale)).trimEnd('.'), month.value)
        }
    }
}

/** Splits a search like "Goa and Manali 2024 videos" into terms, ignoring words like "and" and "in". */
fun parseSearch(query: String, months: Map<String, Int>): List<SearchTerm> =
    normalize(query).split(Regex("""[\s,;]+""")).filter { it.isNotEmpty() && it !in FILLER_WORDS }.map { word ->
        val year = word.toIntOrNull()
        when {
            year != null && word.length == 4 && year in 1900..2100 -> SearchTerm.Year(year)
            word in VIDEO_WORDS -> SearchTerm.Videos
            word in PHOTO_WORDS -> SearchTerm.Photos
            word in FAVOURITE_WORDS -> SearchTerm.Favourites
            word.trimEnd('.') in months -> SearchTerm.Month(months.getValue(word.trimEnd('.')))
            else -> SearchTerm.Text(word)
        }
    }

/**
 * Photos matching all [terms], in the order given. Text words match the place the photo was taken
 * (town, state or country), its folder or its file name, so "goa 2024" finds photos taken in Goa in 2024.
 */
fun searchMedia(
    items: List<MediaItem>,
    terms: List<SearchTerm>,
    placeOf: Map<Long, Place>,
    favourites: Set<Long>,
    countryName: (String) -> String,
    zone: ZoneId,
): List<MediaItem> {
    if (terms.isEmpty()) return emptyList()
    val placeText = HashMap<Place, String>()
    return items.filter { item ->
        val date by lazy { Instant.ofEpochMilli(item.dateMillis).atZone(zone) }
        val text by lazy {
            val place = placeOf[item.id]?.let { place ->
                placeText.getOrPut(place) { normalize("${place.name} ${place.region} ${countryName(place.countryCode)}") }
            }.orEmpty()
            "$place ${normalize(item.albumName)} ${normalize(item.relativePath)} ${normalize(item.name)}"
        }
        terms.all { term ->
            when (term) {
                is SearchTerm.Year -> date.year == term.year
                is SearchTerm.Month -> date.monthValue == term.month
                SearchTerm.Videos -> item.isVideo
                SearchTerm.Photos -> !item.isVideo
                SearchTerm.Favourites -> item.id in favourites
                is SearchTerm.Text -> containsWord(text, term.text)
            }
        }
    }
}

/** Short words must start a word ("go" finds "Goa", not "Chicago"); longer ones may be anywhere. */
private fun containsWord(text: String, word: String): Boolean {
    if (word.length >= 4) return text.contains(word)
    var index = text.indexOf(word)
    while (index >= 0) {
        if (index == 0 || !text[index - 1].isLetterOrDigit()) return true
        index = text.indexOf(word, index + 1)
    }
    return false
}

/** Lower case without accents, so "zurich" finds "Zürich". */
fun normalize(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(Locale.ROOT)

private val ACCENTS = Regex("""\p{Mn}+""")
