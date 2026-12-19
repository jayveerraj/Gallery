package com.jayveerraj.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jayveerraj.gallery.R
import com.jayveerraj.gallery.data.PlaceGroup
import com.jayveerraj.gallery.data.PlaceLevel
import com.jayveerraj.gallery.data.groupByDay
import com.jayveerraj.gallery.data.placeGroups
import java.time.Instant
import java.time.ZoneId

/** Every place photos were taken, by town, state or country. */
@Composable
fun PlacesScreen(
    state: LibraryState,
    countryName: (String) -> String,
    onOpenPlace: (PlaceGroup) -> Unit,
    onBack: () -> Unit,
) {
    var level by rememberSaveable { mutableStateOf(PlaceLevel.City) }
    val places = remember(state.media, state.placeOf, level) { placeGroups(state.media, state.placeOf, level, countryName) }
    Scaffold(
        topBar = { TopAppBar(navigationIcon = { BackButton(onBack) }, title = { Text(stringResource(R.string.places)) }) },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaceLevel.entries.forEach { option ->
                            FilterChip(
                                selected = level == option,
                                onClick = { level = option },
                                label = { Text(stringResource(option.label)) },
                            )
                        }
                    }
                    state.locating?.let { LocatingProgress(it) }
                }
            }
            items(places, key = { it.key }) { place ->
                AlbumCard(place.title, place.cover, place.count, onClick = { onOpenPlace(place) }, subtitle = place.subtitle)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.places_credit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp),
                )
            }
        }
    }
}

private val PlaceLevel.label: Int
    get() = when (this) {
        PlaceLevel.City -> R.string.place_city
        PlaceLevel.Region -> R.string.place_region
        PlaceLevel.Country -> R.string.place_country
    }

/**
 * Search by place, year, month, folder, file name, Videos or Favourites. Every word must match, so
 * "goa 2024 videos" finds only the videos taken in Goa in 2024. Suggestions are shown while it's empty.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchTab(
    viewModel: GalleryViewModel,
    state: LibraryState,
    contentPadding: PaddingValues,
    onAllowLocation: () -> Unit,
    delete: Delete,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var selection by remember { mutableStateOf(emptySet<Long>()) }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }
    val addWord = { word: String -> viewModel.setQuery(listOf(query.trim(), word).filter { it.isNotEmpty() }.joinToString(" ")) }

    Column(Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()).statusBarsPadding()) {
        val found = results
        if (selection.isNotEmpty() && found != null) {
            SelectionBar(
                selected = found.filter { it.id in selection },
                onClear = { selection = emptySet() },
                onSelectAll = { selection = found.mapTo(HashSet()) { it.id } },
                delete = delete,
            )
        } else {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    viewModel.setQuery(it)
                    selection = emptySet()
                },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) { Icon(Icons.Filled.Clear, stringResource(R.string.clear_search)) }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }

        when {
            found == null -> Suggestions(viewModel, state, onWord = addWord, onAllowLocation = onAllowLocation)
            found.isEmpty() -> EmptyState(stringResource(R.string.search_no_results), PaddingValues())
            else -> {
                val sections = remember(found) { groupByDay(found, ZoneId.systemDefault()) }
                MediaGrid(
                    sections = sections,
                    selection = selection,
                    onOpen = {
                        focus.clearFocus()
                        viewModel.open(Screen.Viewer(ViewerSource.SearchResults, it.id))
                    },
                    onSelectionChange = { selection = it },
                    modifier = Modifier.fillMaxSize(),
                    header = {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                pluralStringResource(R.plurals.item_count, found.size, found.size),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(viewModel: GalleryViewModel, state: LibraryState, onWord: (String) -> Unit, onAllowLocation: () -> Unit) {
    val places = remember(state.media, state.placeOf) { placeGroups(state.media, state.placeOf, PlaceLevel.City, viewModel::countryName) }
    val years = remember(state.media) {
        state.media.map { Instant.ofEpochMilli(it.dateMillis).atZone(ZoneId.systemDefault()).year }.distinct().sortedDescending()
    }
    val folders = remember(state.albums) { state.albums.sortedByDescending { it.count }.map { it.name }.filter { it.isNotEmpty() }.distinct() }
    val videos = stringResource(R.string.videos)
    val favourites = stringResource(R.string.favourites)

    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Text(stringResource(R.string.search_tip), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        item { ChipSection(stringResource(R.string.search_types), listOfNotNull(videos.takeIf { state.videos.isNotEmpty() }, favourites.takeIf { state.favourites.isNotEmpty() }), onWord) }
        item {
            Column(Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.places), style = MaterialTheme.typography.titleMedium)
                when {
                    !state.locationAllowed -> Column(Modifier.padding(top = 8.dp)) {
                        NoticeCard(stringResource(R.string.places_allow_text), stringResource(R.string.places_allow), onAllowLocation)
                    }
                    else -> {
                        state.locating?.let { LocatingProgress(it) }
                        ChipRow(places.take(MAX_CHIPS).map { it.title }, onWord)
                    }
                }
            }
        }
        item { ChipSection(stringResource(R.string.search_years), years.map { it.toString() }, onWord) }
        item { ChipSection(stringResource(R.string.folders), folders.take(MAX_CHIPS), onWord) }
    }
}

private const val MAX_CHIPS = 12

@Composable
private fun ChipSection(title: String, words: List<String>, onWord: (String) -> Unit) {
    if (words.isEmpty()) return
    Column(Modifier.padding(top = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        ChipRow(words, onWord)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(words: List<String>, onWord: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
        words.forEach { word -> SuggestionChip(onClick = { onWord(word) }, label = { Text(word) }) }
    }
}
