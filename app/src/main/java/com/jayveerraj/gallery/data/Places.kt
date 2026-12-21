package com.jayveerraj.gallery.data

import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

/** A town or city, with its state (may be empty) and two-letter country code. */
data class Place(val name: String, val region: String, val countryCode: String)

enum class PlaceLevel { City, Region, Country }

/** What photos are grouped by at [level]: two places in the same state share their Region key. */
fun Place.key(level: PlaceLevel): String = when (level) {
    PlaceLevel.City -> "$countryCode|$region|$name"
    PlaceLevel.Region -> "$countryCode|$region"
    PlaceLevel.Country -> countryCode
}

/** Photos taken in one place, with the newest as the cover, as shown on the Places screen. */
data class PlaceGroup(
    val level: PlaceLevel,
    val key: String,
    val title: String,
    val subtitle: String,
    val cover: MediaItem,
    val count: Int,
)

/** Places with the most photos first; [countryName] turns "IN" into "India" in the user's language. */
fun placeGroups(
    items: List<MediaItem>,
    placeOf: Map<Long, Place>,
    level: PlaceLevel,
    countryName: (String) -> String,
): List<PlaceGroup> {
    class Acc(val place: Place, var cover: MediaItem, var count: Int)
    val groups = LinkedHashMap<String, Acc>()
    for (item in items) {
        val place = placeOf[item.id] ?: continue
        val acc = groups.getOrPut(place.key(level)) { Acc(place, item, 0) }
        acc.count++
        if (newestFirst.compare(item, acc.cover) < 0) acc.cover = item
    }
    return groups.map { (key, acc) ->
        val country = countryName(acc.place.countryCode)
        val (title, subtitle) = when (level) {
            PlaceLevel.City -> acc.place.name to listOf(acc.place.region, country).filter { it.isNotEmpty() }.joinToString(", ")
            PlaceLevel.Region -> acc.place.region.ifEmpty { country } to if (acc.place.region.isEmpty()) "" else country
            PlaceLevel.Country -> country to ""
        }
        PlaceGroup(level, key, title, subtitle, acc.cover, acc.count)
    }.sortedWith(compareByDescending<PlaceGroup> { it.count }.thenBy { it.title })
}

/** "Ahmedabad, Gujarat, India" for the photo details. */
fun Place.fullName(countryName: (String) -> String): String =
    listOf(name, region, countryName(countryCode)).filter { it.isNotEmpty() }.distinct().joinToString(", ")

/** One populated place of the offline list. */
data class PlaceRecord(val name: String, val lat: Double, val lon: Double, val population: Int, val countryCode: String, val region: String)

/**
 * Finds the place a photo was taken from its GPS position, without internet: a nearest-neighbour
 * search in a list of world towns (GeoNames, see scripts/places.py), using a grid of half-degree cells.
 */
class PlaceIndex private constructor(
    private val lat: FloatArray,
    private val lon: FloatArray,
    private val population: IntArray,
    private val names: Array<String>,
    private val regionOf: IntArray,
    private val regionCountry: Array<String>,
    private val regionName: Array<String>,
) {
    private val cells: Map<Int, IntArray>

    init {
        val lists = HashMap<Int, MutableList<Int>>()
        for (i in lat.indices) lists.getOrPut(cellKey(cellOf(lat[i]), cellOf(lon[i]))) { ArrayList() }.add(i)
        cells = lists.mapValues { it.value.toIntArray() }
    }

    /**
     * The place for [point], or null far from any town (at sea). Close places are compared by distance,
     * with a small bonus for size, so a photo on a city's edge is filed under the city rather than a tiny
     * neighbouring village, while a village a few km out of town keeps its own name.
     */
    fun nearest(point: GeoPoint): Place? {
        val row = cellOf(point.lat.toFloat())
        val col = cellOf(point.lon.toFloat())
        val kmPerLon = KM_PER_DEGREE * cos(Math.toRadians(point.lat))
        var best = -1
        var bestScore = Double.MAX_VALUE
        for (r in row - 1..row + 1) for (c in col - 1..col + 1) {
            val candidates = cells[cellKey(r, Math.floorMod(c, LON_CELLS))] ?: continue
            for (i in candidates) {
                val dy = (lat[i] - point.lat) * KM_PER_DEGREE
                var dLon = lon[i] - point.lon
                if (dLon > 180) dLon -= 360 else if (dLon < -180) dLon += 360
                val dx = dLon * kmPerLon
                val km = sqrt(dx * dx + dy * dy)
                if (km > MAX_KM) continue
                val score = km - SIZE_BONUS_KM * log10(population[i].coerceAtLeast(1000).toDouble())
                if (score < bestScore) {
                    bestScore = score
                    best = i
                }
            }
        }
        if (best < 0) return null
        val region = regionOf[best]
        return Place(names[best], regionName[region], regionCountry[region])
    }

    companion object {
        private const val CELL_DEGREES = 0.5f
        private const val LON_CELLS = (360 / CELL_DEGREES).toInt()
        private const val KM_PER_DEGREE = 111.2
        private const val MAX_KM = 50.0
        private const val SIZE_BONUS_KM = 3.0

        private fun cellOf(degrees: Float): Int = floor(degrees / CELL_DEGREES).toInt()
        private fun cellKey(row: Int, col: Int): Int = row * 10_000 + Math.floorMod(col, LON_CELLS)

        fun of(records: List<PlaceRecord>): PlaceIndex {
            val regions = LinkedHashMap<Pair<String, String>, Int>()
            val regionOf = IntArray(records.size) { regions.getOrPut(records[it].countryCode to records[it].region) { regions.size } }
            return PlaceIndex(
                lat = FloatArray(records.size) { records[it].lat.toFloat() },
                lon = FloatArray(records.size) { records[it].lon.toFloat() },
                population = IntArray(records.size) { records[it].population },
                names = Array(records.size) { records[it].name },
                regionOf = regionOf,
                regionCountry = regions.keys.map { it.first }.toTypedArray(),
                regionName = regions.keys.map { it.second }.toTypedArray(),
            )
        }

        /** Reads places.bin.gzip as written by scripts/places.py. */
        fun read(input: InputStream): PlaceIndex = DataInputStream(GZIPInputStream(input).buffered()).use { data ->
            val magic = ByteArray(4).also { data.readFully(it) }
            require(String(magic, Charsets.US_ASCII) == "GPLC" && data.readInt() == 1) { "Unknown places file" }
            fun text(): String = ByteArray(data.readUnsignedShort()).also { data.readFully(it) }.toString(Charsets.UTF_8)
            val regionCount = data.readInt()
            val regionCountry = arrayOfNulls<String>(regionCount)
            val regionName = arrayOfNulls<String>(regionCount)
            for (i in 0 until regionCount) {
                regionCountry[i] = text()
                regionName[i] = text()
            }
            val count = data.readInt()
            val lat = FloatArray(count)
            val lon = FloatArray(count)
            val population = IntArray(count)
            val regionOf = IntArray(count)
            val names = arrayOfNulls<String>(count)
            for (i in 0 until count) {
                lat[i] = data.readInt() / 1e5f
                lon[i] = data.readInt() / 1e5f
                population[i] = data.readInt()
                regionOf[i] = data.readUnsignedShort()
                names[i] = text()
            }
            @Suppress("UNCHECKED_CAST")
            PlaceIndex(lat, lon, population, names as Array<String>, regionOf, regionCountry as Array<String>, regionName as Array<String>)
        }
    }
}

/**
 * The position in a video's metadata, in ISO 6709 form like "+23.0225+072.5714/" or
 * "+23.0225+072.5714+053.000/". Null when missing, invalid or exactly 0,0 (a common placeholder).
 */
fun parseIso6709(value: String?): GeoPoint? {
    val match = ISO_6709.find(value ?: return null) ?: return null
    val lat = match.groupValues[1].toDoubleOrNull() ?: return null
    val lon = match.groupValues[2].toDoubleOrNull() ?: return null
    return validPoint(lat, lon)
}

/** Null for impossible positions and for 0,0, which cameras write when they had no GPS fix. */
fun validPoint(lat: Double, lon: Double): GeoPoint? =
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0 || (lat == 0.0 && lon == 0.0) || lat.isNaN() || lon.isNaN()) null
    else GeoPoint(lat, lon)

private val ISO_6709 = Regex("""^([+-]\d+(?:\.\d+)?)([+-]\d+(?:\.\d+)?)""")
