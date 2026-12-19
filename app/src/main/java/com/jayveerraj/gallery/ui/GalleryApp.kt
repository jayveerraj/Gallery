package com.jayveerraj.gallery.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.gallery.R
import com.jayveerraj.gallery.data.Access
import com.jayveerraj.gallery.data.MediaActions
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.MediaPermissions
import com.jayveerraj.gallery.data.fullName
import com.jayveerraj.gallery.data.groupByDay
import java.time.ZoneId

private enum class Tab { Photos, Albums, Search }

@Composable
fun GalleryApp(viewModel: GalleryViewModel, onFinish: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshAccess() }

    // A file another app asked to open is shown on its own; Back returns to that app.
    state.external?.let { external ->
        ViewerScreen(items = listOf(external), startId = external.id, onBack = onFinish, onDelete = null)
        return
    }

    val activity = LocalActivity.current
    var deniedForever by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.refreshAccess()
        // Android stops showing the dialog after repeated refusals; then only Settings can grant it.
        deniedForever = viewModel.state.value.access == Access.None && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, MediaPermissions.toRequest.first())
    }
    val requestAccess = { permissionLauncher.launch(MediaPermissions.toRequest) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refreshAccess()
    }
    val requestLocation = { locationLauncher.launch(MediaPermissions.LOCATION) }

    if (state.access == Access.None) {
        PermissionScreen(deniedForever = deniedForever, onAllow = requestAccess)
        return
    }

    val delete = rememberDelete(viewModel)
    Box(Modifier.fillMaxSize()) {
        MainTabs(viewModel, state, onRequestAccess = requestAccess, onRequestLocation = requestLocation, delete = delete)

        BackHandler(enabled = viewModel.backStack.isNotEmpty()) { viewModel.back() }
        // Every open screen stays composed under the top one, so going back keeps its scroll position.
        viewModel.backStack.forEach { screen ->
            key(screen) {
                val appear = remember { MutableTransitionState(false).apply { targetState = true } }
                AnimatedVisibility(appear, enter = fadeIn() + scaleIn(initialScale = 0.96f)) {
                    // Surface blocks taps from reaching the screen underneath.
                    Surface(Modifier.fillMaxSize()) {
                        ScreenContent(screen, viewModel, state, delete)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenContent(screen: Screen, viewModel: GalleryViewModel, state: LibraryState, delete: Delete) {
    when (screen) {
        is Screen.AlbumScreen -> {
            val album = state.albums.firstOrNull { it.id == screen.album.id } ?: screen.album
            val items = remember(state.media, album.id) { state.media.filter { it.albumId == album.id } }
            LibraryGridScreen(
                title = album.name.ifEmpty { stringResource(R.string.album_unnamed) },
                items = items,
                onOpen = { viewModel.open(Screen.Viewer(ViewerSource.InAlbum(album.id), it.id)) },
                onBack = viewModel::back,
                delete = delete,
            )
        }
        Screen.Videos -> LibraryGridScreen(
            title = stringResource(R.string.videos),
            items = state.videos,
            onOpen = { viewModel.open(Screen.Viewer(ViewerSource.Videos, it.id)) },
            onBack = viewModel::back,
            delete = delete,
        )
        Screen.Favourites -> {
            val items = remember(state.media, state.favourites) { viewModel.itemsFor(ViewerSource.Favourites, state) }
            LibraryGridScreen(
                title = stringResource(R.string.favourites),
                items = items,
                onOpen = { viewModel.open(Screen.Viewer(ViewerSource.Favourites, it.id)) },
                onBack = viewModel::back,
                delete = delete,
            )
        }
        Screen.Places -> PlacesScreen(
            state = state,
            countryName = viewModel::countryName,
            onOpenPlace = { viewModel.open(Screen.PlaceScreen(it.level, it.key, it.title)) },
            onBack = viewModel::back,
        )
        is Screen.PlaceScreen -> {
            val source = ViewerSource.InPlace(screen.level, screen.key)
            val items = remember(state.media, state.placeOf, source) { viewModel.itemsFor(source, state) }
            LibraryGridScreen(
                title = screen.title,
                items = items,
                onOpen = { viewModel.open(Screen.Viewer(source, it.id)) },
                onBack = viewModel::back,
                delete = delete,
            )
        }
        Screen.Bin -> BinScreen(state.bin, onBack = viewModel::back)
        is Screen.Viewer -> {
            val items = remember(state.media, state.videos, screen.source) { viewModel.itemsFor(screen.source, state) }
            ViewerScreen(
                items = items,
                startId = screen.startId,
                onBack = viewModel::back,
                onDelete = { delete(listOf(it)) {} },
                favourites = state.favourites,
                onToggleFavourite = viewModel::toggleFavourite,
                placeName = { item -> state.placeOf[item.id]?.fullName(viewModel::countryName) },
            )
        }
    }
}

@Composable
private fun MainTabs(
    viewModel: GalleryViewModel,
    state: LibraryState,
    onRequestAccess: () -> Unit,
    onRequestLocation: () -> Unit,
    delete: Delete,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Photos) }
    var selection by remember { mutableStateOf(emptySet<Long>()) }
    val selecting = selection.isNotEmpty() && tab == Tab.Photos
    BackHandler(enabled = selecting) { selection = emptySet() }
    BackHandler(enabled = tab != Tab.Photos && viewModel.backStack.isEmpty()) { tab = Tab.Photos }

    Scaffold(
        topBar = {
            when {
                selecting -> SelectionBar(
                    selected = state.media.filter { it.id in selection },
                    onClear = { selection = emptySet() },
                    onSelectAll = { selection = state.media.mapTo(HashSet()) { it.id } },
                    delete = delete,
                )
                // The search tab has its own search box at the top.
                tab == Tab.Search -> {}
                else -> TopAppBar(title = { Text(stringResource(if (tab == Tab.Photos) R.string.tab_photos else R.string.tab_albums)) })
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == Tab.Photos,
                    onClick = { tab = Tab.Photos },
                    icon = { Icon(AppIcons.Photo, null) },
                    label = { Text(stringResource(R.string.tab_photos)) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Albums,
                    onClick = {
                        tab = Tab.Albums
                        selection = emptySet()
                    },
                    icon = { Icon(AppIcons.PhotoLibrary, null) },
                    label = { Text(stringResource(R.string.tab_albums)) },
                )
                NavigationBarItem(
                    selected = tab == Tab.Search,
                    onClick = {
                        tab = Tab.Search
                        selection = emptySet()
                    },
                    icon = { Icon(Icons.Filled.Search, null) },
                    label = { Text(stringResource(R.string.tab_search)) },
                )
            }
        },
    ) { padding ->
        when {
            !state.loaded -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            tab == Tab.Albums -> AlbumsTab(
                state = state,
                contentPadding = padding,
                countryName = viewModel::countryName,
                onOpenAlbum = { viewModel.open(Screen.AlbumScreen(it)) },
                onOpenVideos = { viewModel.open(Screen.Videos) },
                onOpenFavourites = { viewModel.open(Screen.Favourites) },
                onOpenPlaces = { viewModel.open(Screen.Places) },
                onOpenPlace = { viewModel.open(Screen.PlaceScreen(it.level, it.key, it.title)) },
                onAllowLocation = onRequestLocation,
                onOpenBin = { viewModel.open(Screen.Bin) },
            )
            tab == Tab.Search -> SearchTab(viewModel, state, contentPadding = padding, onAllowLocation = onRequestLocation, delete = delete)
            state.media.isEmpty() && state.access == Access.Full -> EmptyState(stringResource(R.string.empty_library), padding)
            else -> MediaGrid(
                sections = state.days,
                selection = selection,
                onOpen = { viewModel.open(Screen.Viewer(ViewerSource.All, it.id)) },
                onSelectionChange = { selection = it },
                contentPadding = padding,
                modifier = Modifier.fillMaxSize(),
                header = {
                    if (state.access == Access.Partial) {
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            PartialAccessNotice(onChange = onRequestAccess)
                        }
                    }
                },
            )
        }
    }
}

/** An album or the Videos list: the same grid, with Back and the album's name. */
@Composable
private fun LibraryGridScreen(
    title: String,
    items: List<MediaItem>,
    onOpen: (MediaItem) -> Unit,
    onBack: () -> Unit,
    delete: Delete,
) {
    var selection by remember { mutableStateOf(emptySet<Long>()) }
    val sections = remember(items) { groupByDay(items, ZoneId.systemDefault()) }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    Scaffold(
        topBar = {
            if (selection.isNotEmpty()) {
                SelectionBar(
                    selected = items.filter { it.id in selection },
                    onClear = { selection = emptySet() },
                    onSelectAll = { selection = items.mapTo(HashSet()) { it.id } },
                    delete = delete,
                )
            } else {
                TopAppBar(
                    navigationIcon = { BackButton(onBack) },
                    title = {
                        Column {
                            Text(title)
                            Text(
                                pluralStringResource(R.plurals.item_count, items.size, items.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        MediaGrid(
            sections = sections,
            selection = selection,
            onOpen = onOpen,
            onSelectionChange = { selection = it },
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
    }
}

/** Top bar while photos are selected: share or delete them all at once. */
@Composable
fun SelectionBar(selected: List<MediaItem>, onClear: () -> Unit, onSelectAll: () -> Unit, delete: Delete) {
    val context = LocalContext.current
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, stringResource(R.string.clear_selection)) }
        },
        title = { Text(pluralStringResource(R.plurals.selected_count, selected.size, selected.size)) },
        actions = {
            TextButton(onClick = onSelectAll) { Text(stringResource(R.string.select_all)) }
            IconButton(onClick = { MediaActions.share(context, selected) }) {
                Icon(Icons.Filled.Share, stringResource(R.string.share))
            }
            IconButton(onClick = { delete(selected, onClear) }) {
                Icon(Icons.Filled.Delete, stringResource(R.string.delete))
            }
        },
    )
}

/** Deletes items, then runs the callback (for example to clear the selection). */
typealias Delete = (items: List<MediaItem>, onDone: () -> Unit) -> Unit

/**
 * Android 11 and newer: moves items to Android's bin, after Android's own confirmation.
 * Android 10 has no bin, so the app asks first and then deletes for good.
 */
@Composable
private fun rememberDelete(viewModel: GalleryViewModel): Delete {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Pair<List<MediaItem>, () -> Unit>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) pending?.second?.invoke()
        pending = null
    }

    pending?.let { (items, onDone) ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            AlertDialog(
                onDismissRequest = { pending = null },
                title = { Text(pluralStringResource(R.plurals.delete_now_title, items.size, items.size)) },
                text = { Text(stringResource(R.string.delete_now_text)) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteNow(items)
                        onDone()
                        pending = null
                    }) { Text(stringResource(R.string.delete)) }
                },
                dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }

    val current by rememberUpdatedState(context)
    return remember(launcher) {
        { items, onDone ->
            if (items.isNotEmpty()) {
                pending = items to onDone
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { MediaActions.binRequest(current, items, toBin = true) }
                        .onSuccess { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                        .onFailure { pending = null }
                }
            }
        }
    }
}

@Composable
private fun PermissionScreen(deniedForever: Boolean, onAllow: () -> Unit) {
    val context = LocalContext.current
    Scaffold { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
        ) {
            Icon(AppIcons.PhotoLibrary, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
            Text(
                stringResource(R.string.permission_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
            )
            Text(
                stringResource(if (deniedForever) R.string.permission_denied else R.string.permission_text),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { if (deniedForever) openAppSettings(context) else onAllow() },
                modifier = Modifier.padding(top = 32.dp),
            ) {
                Text(stringResource(if (deniedForever) R.string.permission_settings else R.string.permission_allow))
            }
        }
    }
}

private fun openAppSettings(context: android.content.Context) {
    context.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", context.packageName, null)),
    )
}

@Composable
private fun PartialAccessNotice(onChange: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.partial_access), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onChange) { Text(stringResource(R.string.partial_access_change)) }
        }
    }
}

@Composable
fun EmptyState(text: String, padding: PaddingValues) {
    Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}
