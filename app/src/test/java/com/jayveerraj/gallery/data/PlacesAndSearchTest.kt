package com.jayveerraj.gallery.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class PlacesAndSearchTest {
    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")
    private val countries = mapOf("IN" to "India", "CH" to "Switzerland")
    private val countryName = { code: String -> countries[code] ?: code }
    private val months = monthNames(listOf(Locale.ENGLISH))

    private fun item(id: Long, at: LocalDateTime, video: Boolean = false, album: String = "Camera", name: String = "IMG_$id.jpg") =
        MediaItem(
            id = id,
            isVideo = video,
            name = name,
            mimeType = if (video) "video/mp4" else "image/jpeg",
            dateMillis = at.atZone(ist).toInstant().toEpochMilli(),
            albumName = album,
        )

    @Test
    fun bigCityWinsOverTinyNeighbourButVillageKeepsItsName() {
        val index = PlaceIndex.of(
            listOf(
                PlaceRecord("Bigcity", 23.00, 72.60, 5_000_000, "IN", "Gujarat"),
                PlaceRecord("Suburb", 23.02, 72.52, 2_000, "IN", "Gujarat"),
                PlaceRecord("Village", 23.30, 72.20, 1_500, "IN", "Gujarat"),
            ),
        )
        // 2 km from the suburb, 8 km from the city centre: still the city.
        assertEquals("Bigcity", index.nearest(GeoPoint(23.03, 72.53))?.name)
        // Right in the village, far from the city.
        assertEquals("Village", index.nearest(GeoPoint(23.301, 72.201))?.name)
        // In the sea, far from everything.
        assertNull(index.nearest(GeoPoint(20.0, 65.0)))
    }

    @Test
    fun bundledPlacesNameRealTowns() {
        val index = File("src/main/assets/places.bin.gzip").inputStream().use(PlaceIndex::read)
        assertEquals(Place("Ahmedabad", "Gujarat", "IN"), index.nearest(GeoPoint(23.0258, 72.5873)))
        assertEquals("IN", index.nearest(GeoPoint(15.4989, 73.8278))?.countryCode)
        assertEquals("CH", index.nearest(GeoPoint(47.3769, 8.5417))?.countryCode)
    }

    @Test
    fun readsVideoLocations() {
        assertEquals(GeoPoint(23.0225, 72.5714), parseIso6709("+23.0225+072.5714/"))
        assertEquals(GeoPoint(-33.8688, 151.2093), parseIso6709("-33.8688+151.2093+012.000/"))
        assertNull(parseIso6709("+00.0000+000.0000/"))
        assertNull(parseIso6709("garbage"))
        assertNull(parseIso6709(null))
    }

    @Test
    fun groupsByTownStateAndCountryWithMostPhotosFirst() {
        val now = LocalDateTime.of(2026, 12, 20, 10, 0)
        val items = listOf(item(1, now), item(2, now.minusDays(1)), item(3, now.minusDays(2)), item(4, now.minusDays(3)))
        val placeOf = mapOf(
            1L to Place("Surat", "Gujarat", "IN"),
            2L to Place("Ahmedabad", "Gujarat", "IN"),
            3L to Place("Ahmedabad", "Gujarat", "IN"),
        )
        val towns = placeGroups(items, placeOf, PlaceLevel.City, countryName)
        assertEquals(listOf("Ahmedabad", "Surat"), towns.map { it.title })
        assertEquals("Gujarat, India", towns[0].subtitle)
        assertEquals(2L, towns[0].cover.id)

        val states = placeGroups(items, placeOf, PlaceLevel.Region, countryName)
        assertEquals(listOf("Gujarat" to 3), states.map { it.title to it.count })
        assertEquals(listOf("India"), placeGroups(items, placeOf, PlaceLevel.Country, countryName).map { it.title })
    }

    @Test
    fun parsesYearsMonthsTypesAndIgnoresFillerWords() {
        assertEquals(
            listOf(SearchTerm.Text("goa"), SearchTerm.Year(2024), SearchTerm.Month(12), SearchTerm.Videos, SearchTerm.Favourites),
            parseSearch("Goa and 2024, in December videos favourites", months),
        )
        assertEquals(listOf(SearchTerm.Month(3), SearchTerm.Photos), parseSearch("mar photos", months))
    }

    @Test
    fun everyWordMustMatch() {
        val goa2024 = item(1, LocalDateTime.of(2024, 12, 25, 10, 0))
        val goa2024Video = item(2, LocalDateTime.of(2024, 12, 26, 10, 0), video = true)
        val goa2023 = item(3, LocalDateTime.of(2023, 5, 1, 10, 0))
        val zurich = item(4, LocalDateTime.of(2024, 6, 1, 10, 0), album = "WhatsApp Images")
        val items = listOf(goa2024Video, goa2024, zurich, goa2023)
        val placeOf = mapOf(
            1L to Place("Panaji", "Goa", "IN"),
            2L to Place("Panaji", "Goa", "IN"),
            3L to Place("Panaji", "Goa", "IN"),
            4L to Place("Zürich", "Zurich", "CH"),
        )
        fun search(query: String, favourites: Set<Long> = emptySet()) =
            searchMedia(items, parseSearch(query, months), placeOf, favourites, countryName, ist).map { it.id }

        assertEquals(listOf(2L, 1L, 3L), search("goa"))
        assertEquals(listOf(2L, 1L), search("goa 2024"))
        assertEquals(listOf(2L), search("goa and 2024 videos"))
        assertEquals(listOf(2L, 1L), search("Goa December"))
        assertEquals(listOf(4L), search("zurich whatsapp"))
        assertEquals(listOf(4L), search("switzerland"))
        assertEquals(listOf(1L), search("india favourites", favourites = setOf(1L, 4L)))
        // Short words must start a word: "pa" finds Panaji, "ji" doesn't.
        assertEquals(listOf(2L, 1L, 3L), search("pa"))
        assertEquals(emptyList<Long>(), search("ji"))
        assertEquals(emptyList<Long>(), search(""))
    }
}
