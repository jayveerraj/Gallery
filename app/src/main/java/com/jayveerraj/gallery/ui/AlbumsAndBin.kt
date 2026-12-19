package com.jayveerraj.gallery.ui

import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jayveerraj.gallery.R
import com.jayveerraj.gallery.data.Album
import com.jayveerraj.gallery.data.MediaActions
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.PlaceGroup
import com.jayveerraj.gallery.data.PlaceLevel
import com.jayveerraj.gallery.data.Thumbnail
import com.jayveerraj.gallery.data.placeGroups
import kotlin.math.ceil

/**
 * Favourites and Videos first, then the places photos were taken, then every folder with photos
 * (the most recently added-to first), then the bin.
 */
@Composable
fun AlbumsTab(
    state: LibraryState,
    contentPadding: PaddingValues,
    countryName: (String) -> String,
    onOpenAlbum: (Album) -> Unit,
    onOpenVideos: () -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenPlaces: () -> Unit,
    onOpenPlace: (PlaceGroup) -> Unit,
    onAllowLocation: () -> Unit,
    onOpenBin: () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val favourites = remember(state.media, state.favourites) { state.media.filter { it.id in state.favourites } }
    val places = remember(state.media, state.placeOf) { placeGroups(state.media, state.placeOf, PlaceLevel.City, countryName) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(direction) + 12.dp,
            end = contentPadding.calculateEndPadding(direction) + 12.dp,
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        favourites.firstOrNull()?.let { cover ->
            item(key = "favourites") {
                AlbumCard(stringResource(R.string.favourites), cover, favourites.size, onClick = onOpenFavourites)
            }
        }
        state.videos.firstOrNull()?.let { cover ->
            item(key = "videos") {
                AlbumCard(stringResource(R.string.videos), cover, state.videos.size, onClick = onOpenVideos)
            }
        }

        item(key = "places-title", span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(stringResource(R.string.places), action = if (places.isNotEmpty()) stringResource(R.string.see_all) else null, onAction = onOpenPlaces)
        }
        item(key = "places", span = { GridItemSpan(maxLineSpan) }) {
            PlacesRow(state, places, onOpenPlace, onAllowLocation)
        }

        item(key = "folders-title", span = { GridItemSpan(maxLineSpan) }) {
            SectionTitle(stringResource(R.string.folders))
        }
        items(state.albums, key = { it.id }) { album ->
            AlbumCard(album.name.ifEmpty { stringResource(R.string.album_unnamed) }, album.cover, album.count, onClick = { onOpenAlbum(album) })
        }
        // Android 10 has no bin: deleted items are gone at once.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            item(key = "bin", span = { GridItemSpan(maxLineSpan) }) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.bin)) },
                    leadingContent = { Icon(Icons.Filled.Delete, null) },
                    modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onOpenBin),
                )
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** The places with the most photos, or why there are none yet. */
@Composable
private fun PlacesRow(state: LibraryState, places: List<PlaceGroup>, onOpenPlace: (PlaceGroup) -> Unit, onAllowLocation: () -> Unit) {
    when {
        !state.locationAllowed -> NoticeCard(stringResource(R.string.places_allow_text), stringResource(R.string.places_allow), onAllowLocation)
        places.isEmpty() && state.locating == null -> Text(
            stringResource(R.string.places_none),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        else -> Column {
            state.locating?.let { LocatingProgress(it) }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems(places.take(PLACES_IN_ROW), key = { it.key }) { place ->
                    Box(Modifier.width(140.dp)) {
                        AlbumCard(place.title, place.cover, place.count, onClick = { onOpenPlace(place) })
                    }
                }
            }
        }
    }
}

private const val PLACES_IN_ROW = 12

/** "Finding places… 1,200 of 8,000 photos", shown while photos are read for the first time. */
@Composable
fun LocatingProgress(progress: Pair<Int, Int>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(
            pluralStringResource(R.plurals.places_finding, progress.second, progress.first, progress.second),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { if (progress.second == 0) 0f else progress.first.toFloat() / progress.second },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

@Composable
fun NoticeCard(text: String, action: String, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAction, modifier = Modifier.padding(top = 12.dp)) { Text(action) }
        }
    }
}

@Composable
fun AlbumCard(name: String, cover: MediaItem, count: Int, onClick: () -> Unit, subtitle: String? = null) {
    Column(Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick)) {
        AsyncImage(
            model = Thumbnail(cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium),
        )
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
        )
        if (!subtitle.isNullOrEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Text(
            pluralStringResource(R.plurals.item_count, count, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
        )
    }
}

/**
 * Android's bin (Android 11 and newer): tap items to select them, then restore or delete them.
 * Android itself deletes them 30 days after they were put in.
 */
@Composable
fun BinScreen(items: List<MediaItem>, onBack: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    BinContent(items, onBack)
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun BinContent(items: List<MediaItem>, onBack: () -> Unit) {
    val context = LocalContext.current
    var selection by remember { mutableStateOf(emptySet<Long>()) }
    var menu by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) selection = emptySet()
    }
    val selected = items.filter { it.id in selection }
    fun launch(request: () -> android.content.IntentSender) {
        runCatching(request).onSuccess { launcher.launch(IntentSenderRequest.Builder(it).build()) }
    }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (selection.isEmpty()) {
                        BackButton(onBack)
                    } else {
                        IconButton(onClick = { selection = emptySet() }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.clear_selection))
                        }
                    }
                },
                title = {
                    Text(
                        if (selection.isEmpty()) stringResource(R.string.bin)
                        else pluralStringResource(R.plurals.selected_count, selection.size, selection.size),
                    )
                },
                actions = {
                    if (selection.isNotEmpty()) {
                        IconButton(onClick = { launch { MediaActions.binRequest(context, selected, toBin = false) } }) {
                            Icon(AppIcons.RestoreFromBin, stringResource(R.string.restore))
                        }
                        IconButton(onClick = { launch { MediaActions.deleteRequest(context, selected) } }) {
                            Icon(AppIcons.DeleteForever, stringResource(R.string.delete_forever))
                        }
                    } else if (items.isNotEmpty()) {
                        TextButton(onClick = { selection = items.mapTo(HashSet()) { it.id } }) {
                            Text(stringResource(R.string.select_all))
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.empty_bin_action)) },
                                    onClick = {
                                        menu = false
                                        launch { MediaActions.deleteRequest(context, items) }
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(stringResource(R.string.empty_bin), padding)
            return@Scaffold
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.bin_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(items, key = { it.id }) { item ->
                MediaCell(
                    item = item,
                    selecting = true,
                    selected = item.id in selection,
                    badge = daysLeft(item.expiresMillis),
                    modifier = Modifier.clickable {
                        selection = if (item.id in selection) selection - item.id else selection + item.id
                    },
                )
            }
        }
    }
}

/** "12 days" until Android deletes an item in the bin for good. */
@Composable
private fun daysLeft(expiresMillis: Long): String {
    val days = ceil((expiresMillis - System.currentTimeMillis()) / 86_400_000.0).toInt().coerceAtLeast(0)
    return pluralStringResource(R.plurals.days_left, days, days)
}
