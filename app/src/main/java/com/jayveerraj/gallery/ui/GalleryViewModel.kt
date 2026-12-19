package com.jayveerraj.gallery.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jayveerraj.gallery.data.Access
import com.jayveerraj.gallery.data.Album
import com.jayveerraj.gallery.data.DaySection
import com.jayveerraj.gallery.data.MediaActions
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.MediaPermissions
import com.jayveerraj.gallery.data.MediaStoreSource
import com.jayveerraj.gallery.data.albumsOf
import com.jayveerraj.gallery.data.groupByDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

data class LibraryState(
    val access: Access = Access.None,
    /** False until the first load finishes, so an empty library isn't shown while loading. */
    val loaded: Boolean = false,
    val media: List<MediaItem> = emptyList(),
    val days: List<DaySection> = emptyList(),
    val albums: List<Album> = emptyList(),
    val videos: List<MediaItem> = emptyList(),
    /** Items in Android's bin, loaded only while the Bin screen is open. */
    val bin: List<MediaItem> = emptyList(),
    /** A file another app asked to open; shown on its own and closed with Back. */
    val external: MediaItem? = null,
)

/** Screens opened on top of the Photos and Albums tabs. */
sealed interface Screen {
    data class AlbumScreen(val album: Album) : Screen
    data object Videos : Screen
    data object Bin : Screen
    data class Viewer(val source: ViewerSource, val startId: Long) : Screen
}

/** Which photos the viewer swipes through. */
sealed interface ViewerSource {
    data object All : ViewerSource
    data class InAlbum(val albumId: Long) : ViewerSource
    data object Videos : ViewerSource
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val source = MediaStoreSource(application)
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    /** Screens on top of the tabs; Back closes the last one. */
    val backStack = mutableStateListOf<Screen>()

    private var reloadJob: Job? = null
    private var binOpen = false

    init {
        refreshAccess()
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            // Bursts of changes (a camera saving, a bulk delete) cause one reload.
            source.changes().debounce(300).collect {
                if (_state.value.access != Access.None) reload()
            }
        }
    }

    /** Checks the permission again; the user may have changed it in Settings. */
    fun refreshAccess() {
        val access = MediaPermissions.current(getApplication())
        val changed = access != _state.value.access
        _state.update { it.copy(access = access) }
        if (access == Access.None) {
            _state.update { it.copy(loaded = true, media = emptyList(), days = emptyList(), albums = emptyList(), videos = emptyList()) }
        } else if (changed || !_state.value.loaded) {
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
        }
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
        is ViewerSource.InAlbum -> state.media.filter { it.albumId == source.albumId }
    }

    private class Loaded(
        val media: List<MediaItem>,
        val days: List<DaySection>,
        val albums: List<Album>,
        val videos: List<MediaItem>,
        val bin: List<MediaItem>,
    )
}
