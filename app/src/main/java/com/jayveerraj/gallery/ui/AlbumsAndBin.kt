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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.jayveerraj.gallery.data.Thumbnail
import kotlin.math.ceil

/** Videos first, then every folder with photos, the most recently added-to first, then the bin. */
@Composable
fun AlbumsTab(
    state: LibraryState,
    contentPadding: PaddingValues,
    onOpenAlbum: (Album) -> Unit,
    onOpenVideos: () -> Unit,
    onOpenBin: () -> Unit,
) {
    val direction = LocalLayoutDirection.current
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
        state.videos.firstOrNull()?.let { cover ->
            item(key = "videos") {
                AlbumCard(stringResource(R.string.videos), cover, state.videos.size, onClick = onOpenVideos)
            }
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
private fun AlbumCard(name: String, cover: MediaItem, count: Int, onClick: () -> Unit) {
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
