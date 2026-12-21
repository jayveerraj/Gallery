package com.jayveerraj.gallery.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayveerraj.gallery.data.Access
import com.jayveerraj.gallery.data.Album
import com.jayveerraj.gallery.data.DaySection
import com.jayveerraj.gallery.data.FavouritesStore
import com.jayveerraj.gallery.data.GeoPoint
import com.jayveerraj.gallery.data.LocationEntry
import com.jayveerraj.gallery.data.LocationReader
import com.jayveerraj.gallery.data.LocationStore
import com.jayveerraj.gallery.data.MediaActions
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.MediaPermissions
import com.jayveerraj.gallery.data.MediaStoreSource
import com.jayveerraj.gallery.data.Place
import com.jayveerraj.gallery.data.PlaceIndex
import com.jayveerraj.gallery.data.PlaceLevel
import com.jayveerraj.gallery.data.albumsOf
import com.jayveerraj.gallery.data.groupByDay
import com.jayveerraj.gallery.data.key
import com.jayveerraj.gallery.data.monthNames
import com.jayveerraj.gallery.data.parseSearch
import com.jayveerraj.gallery.data.searchMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

data class LibraryState(
    val access: Access = Access.None,
    /** False until the first load finishes, so an empty library isn't shown while loading. */
    val loaded: Boolean = false,
    val media: List<MediaItem> = emptyList(),
    val days: List<DaySection> = emptyList(),
    val albums: List<Album> = emptyList(),
    val videos: List<MediaItem> = emptyList(),
    val favourites: Set<Long> = emptySet(),
    /** Where each photo was taken, for the photos that recorded it. */
    val placeOf: Map<Long, Place> = emptyMap(),
    /** False until the user lets the app read photo locations. */
    val locationAllowed: Boolean = false,
    /** Photos read so far and in total while places are being found, else null. */
    val locating: Pair<Int, Int>? = null,
    /** Items in Android's bin, loaded only while the Bin screen is open. */
    val bin: List<MediaItem> = emptyList(),
    /** A file another app asked to open; shown on its own and closed with Back. */
    val external: MediaItem? = null,
)

/** Screens opened on top of the tabs. */
sealed interface Screen {
    data class AlbumScreen(val album: Album) : Screen
    data object Videos : Screen
    data object Favourites : Screen
    data object Places : Screen
    data class PlaceScreen(val level: PlaceLevel, val key: String, val title: String) : Screen
    data object Bin : Screen
    data class Viewer(val source: ViewerSource, val startId: Long) : Screen
}

/** Which photos the viewer swipes through. */
sealed interface ViewerSource {
    data object All : ViewerSource
    data class InAlbum(val albumId: Long) : ViewerSource
    data object Videos : ViewerSource
    data object Favourites : ViewerSource
    data class InPlace(val level: PlaceLevel, val key: String) : ViewerSource
    data object SearchResults : ViewerSource
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val source = MediaStoreSource(application)
    private val favouritesStore = FavouritesStore(application)
    private val locationStore = LocationStore(application)
    private val locationReader = LocationReader(application)
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    /** Screens on top of the tabs; Back closes the last one. */
    val backStack = mutableStateListOf<Screen>()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val months = monthNames(listOf(Locale.getDefault(), Locale.ENGLISH))

    /** Photos matching the search, or null while the search box is empty. */
    val searchResults: StateFlow<List<MediaItem>?> = combine(_query.debounce(150), _state) { query, state -> query to state }
        .mapLatest { (query, state) ->
            if (query.isBlank()) null
            else searchMedia(
                state.media, parseSearch(query, months), state.placeOf, state.favourites, ::countryName, ZoneId.systemDefault(),
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var reloadJob: Job? = null
    private var locateJob: Job? = null
    private var binOpen = false
    private var locations: MutableMap<Long, LocationEntry>? = null
    private var placeIndex: PlaceIndex? = null
    private val placeByPosition = HashMap<Long, Place?>()
    private val countryNames = ConcurrentHashMap<String, String>()

    init {
        viewModelScope.launch {
            val favourites = withContext(Dispatchers.IO) { favouritesStore.load() }
            _state.update { it.copy(favourites = favourites) }
        }
        refreshAccess()
        viewModelScope.launch {
            // Bursts of changes (a camera saving, a bulk delete) cause one reload.
            source.changes().debounce(300).collect {
                if (_state.value.access != Access.None) reload()
            }
        }
    }

    /** Checks the permissions again; the user may have changed them in Settings. */
    fun refreshAccess() {
        val access = MediaPermissions.current(getApplication())
        val locationAllowed = MediaPermissions.canReadLocation(getApplication())
        val before = _state.value
        _state.update { it.copy(access = access, locationAllowed = locationAllowed) }
        if (access == Access.None) {
            locateJob?.cancel()
            _state.update {
                it.copy(loaded = true, media = emptyList(), days = emptyList(), albums = emptyList(), videos = emptyList(), placeOf = emptyMap())
            }
        } else if (access != before.access || !before.loaded || locationAllowed != before.locationAllowed) {
            reload()
        }
    }

    fun reload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val media = source.loadLibrary()
                val bin = if (binOpen) source.loadBin() else emptyList()
                Loaded(media, groupByDay(media, ZoneId.systemDefault()), albumsOf(media), media.filter { it.isVideo }, bin)
            }
            _state.update {
                it.copy(
                    loaded = true,
                    media = loaded.media,
                    days = loaded.days,
                    albums = loaded.albums,
                    videos = loaded.videos,
                    bin = if (binOpen) loaded.bin else emptyList(),
                )
            }
            // An open album that lost all its photos closes.
            backStack.removeAll { screen ->
                screen is Screen.AlbumScreen && loaded.albums.none { it.id == screen.album.id }
            }
            if (_state.value.locationAllowed) locate(loaded.media)
        }
    }

    /**
     * Finds where photos were taken. Each file is read once; later runs only read new and edited
     * files, so this is slow only the first time on a large library.
     */
    private fun locate(media: List<MediaItem>) {
        val previous = locateJob
        locateJob = viewModelScope.launch(Dispatchers.IO) {
            previous?.cancelAndJoin()
            val cache = locations ?: locationStore.load().also { locations = it }
            val index = placeIndex ?: getApplication<Application>().assets.open("places.bin.gzip").use(PlaceIndex::read)
                .also { placeIndex = it }
            val placeOf = HashMap<Long, Place>()
            val todo = ArrayList<MediaItem>()
            for (item in media) {
                val entry = cache[item.id]
                if (entry != null && entry.modifiedSeconds == item.modifiedSeconds) {
                    entry.point?.let { point -> placeAt(index, point)?.let { placeOf[item.id] = it } }
                } else {
                    todo += item
                }
            }
            _state.update { it.copy(placeOf = HashMap(placeOf), locating = if (todo.isEmpty()) null else 0 to todo.size) }

            val readers = Dispatchers.IO.limitedParallelism(4)
            var done = 0
            for (chunk in todo.chunked(CHUNK)) {
                val found = coroutineScope { chunk.map { item -> async(readers) { item to locationReader.read(item) } }.awaitAll() }
                for ((item, point) in found) {
                    cache[item.id] = LocationEntry(item.modifiedSeconds, point)
                    point?.let { placeAt(index, it) }?.let { placeOf[item.id] = it }
                }
                done += chunk.size
                _state.update { it.copy(placeOf = HashMap(placeOf), locating = done to todo.size) }
                if (done % SAVE_EVERY < CHUNK) locationStore.save(cache)
            }
            // Deleted photos are forgotten.
            val ids = media.mapTo(HashSet()) { it.id }
            val sizeBefore = cache.size
            cache.keys.retainAll(ids)
            if (todo.isNotEmpty() || cache.size != sizeBefore) locationStore.save(cache)
            _state.update { it.copy(locating = null) }
        }
    }

    /** Photos taken within about 100 m of each other share one lookup. */
    private fun placeAt(index: PlaceIndex, point: GeoPoint): Place? {
        val key = ((point.lat * 1000).roundToLong() shl 32) xor ((point.lon * 1000).roundToLong() and 0xffffffffL)
        return synchronized(placeByPosition) {
            if (key in placeByPosition) placeByPosition[key] else index.nearest(point).also { placeByPosition[key] = it }
        }
    }

    /** "India" for "IN", in the phone's language. */
    fun countryName(code: String): String = countryNames.getOrPut(code) {
        runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault()) }.getOrNull()
            ?.takeIf { it.isNotEmpty() && it != code } ?: code
    }

    fun setQuery(text: String) {
        _query.value = text
    }

    fun toggleFavourite(item: MediaItem) {
        val favourites = _state.value.favourites.let { if (item.id in it) it - item.id else it + item.id }
        _state.update { it.copy(favourites = favourites) }
        viewModelScope.launch(Dispatchers.IO) { favouritesStore.save(favourites) }
    }

    fun open(screen: Screen) {
        backStack += screen
        if (screen == Screen.Bin) {
            binOpen = true
            reload()
        }
    }

    fun back() {
        val closed = backStack.removeLastOrNull()
        if (closed == Screen.Bin) {
            binOpen = false
            _state.update { it.copy(bin = emptyList()) }
        }
    }

    fun openExternal(uri: Uri, mimeType: String?) {
        viewModelScope.launch {
            val item = withContext(Dispatchers.IO) { source.describeExternal(uri, mimeType) }
            _state.update { it.copy(external = item) }
        }
    }

    /** Android 10, which has no bin: deletes after the app's own confirmation. */
    fun deleteNow(items: List<MediaItem>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { MediaActions.deleteNow(getApplication(), items) }
            reload()
        }
    }

    /** The photos the viewer swipes through for [source]. */
    fun itemsFor(source: ViewerSource, state: LibraryState): List<MediaItem> = when (source) {
        ViewerSource.All -> state.media
        ViewerSource.Videos -> state.videos
        ViewerSource.Favourites -> state.media.filter { it.id in state.favourites }
        ViewerSource.SearchResults -> searchResults.value.orEmpty()
        is ViewerSource.InAlbum -> state.media.filter { it.albumId == source.albumId }
        is ViewerSource.InPlace -> state.media.filter { state.placeOf[it.id]?.key(source.level) == source.key }
    }

    private class Loaded(
        val media: List<MediaItem>,
        val days: List<DaySection>,
        val albums: List<Album>,
        val videos: List<MediaItem>,
        val bin: List<MediaItem>,
    )

    private companion object {
        const val CHUNK = 100
        const val SAVE_EVERY = 1000
    }
}
