package com.jayveerraj.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import coil3.compose.AsyncImage
import com.jayveerraj.gallery.R
import com.jayveerraj.gallery.data.MediaActions
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.Thumbnail
import kotlinx.coroutines.delay
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import androidx.media3.common.MediaItem as PlayerItem

/**
 * Full-screen photos and videos, swiped left and right. Tap shows or hides the bars.
 * [onDelete] is null for files another app opened, which can't be deleted from here.
 */
@Composable
fun ViewerScreen(
    items: List<MediaItem>,
    startId: Long,
    onBack: () -> Unit,
    onDelete: ((MediaItem) -> Unit)?,
    favourites: Set<Long> = emptySet(),
    onToggleFavourite: ((MediaItem) -> Unit)? = null,
    placeName: (MediaItem) -> String? = { null },
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }
    val current = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    val settled = items.getOrNull(pager.settledPage)

    val player = rememberVideoPlayer()
    val playback = rememberPlayback(player)
    LaunchedEffect(settled?.uri, settled?.isVideo) {
        if (settled?.isVideo == true) {
            player.setMediaItem(PlayerItem.fromUri(settled.uri))
            player.prepare()
            player.playWhenReady = true
        } else {
            player.stop()
            player.clearMediaItems()
        }
    }

    BackHandler(onBack = onBack)
    DarkSystemBars(chromeVisible = chrome)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            key = { items[it].id.takeIf { id -> id >= 0 } ?: items[it].uri.toString() },
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPage(item, active = page == pager.settledPage, player = player, onTap = { chrome = !chrome })
            } else {
                ImagePage(item, isCurrent = page == pager.currentPage, onTap = { chrome = !chrome })
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            ViewerTopBar(current, onBack = onBack)
        }
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, ScrimColor)))
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
            ) {
                if (current.isVideo && current == settled) VideoControls(player, playback)
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    ChromeButton(Icons.Filled.Share, R.string.share) { MediaActions.share(context, listOf(current)) }
                    if (onToggleFavourite != null && current.isInLibrary) {
                        val favourite = current.id in favourites
                        ChromeButton(
                            if (favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            if (favourite) R.string.unfavourite else R.string.favourite,
                        ) { onToggleFavourite(current) }
                    }
                    if (current.isInLibrary && !current.isVideo) {
                        ChromeButton(Icons.Filled.Edit, R.string.edit) { MediaActions.edit(context, current) }
                    }
                    ChromeButton(Icons.Filled.Info, R.string.info) { showInfo = true }
                    if (onDelete != null && current.isInLibrary) {
                        ChromeButton(Icons.Filled.Delete, R.string.delete) { onDelete(current) }
                    }
                }
            }
        }
    }

    if (showInfo) {
        ModalBottomSheet(onDismissRequest = { showInfo = false }) { InfoSheet(current, placeName(current)) }
    }
}

private val ScrimColor = Color.Black.copy(alpha = 0.55f)

@Composable
private fun ViewerTopBar(item: MediaItem, onBack: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(ScrimColor, Color.Transparent)))
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            if (item.dateMillis > 0) {
                Text(fullDate(item.dateMillis), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(timeOfDay(item.dateMillis), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(item.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!item.isVideo) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.more), tint = Color.White)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.set_as)) },
                        onClick = {
                            menu = false
                            MediaActions.setAs(context, item)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChromeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 64.dp)) {
        IconButton(onClick = onClick) { Icon(icon, contentDescription = null, tint = Color.White) }
        Text(stringResource(label), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ImagePage(item: MediaItem, isCurrent: Boolean, onTap: () -> Unit) {
    val zoom = rememberZoomableImageState(rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 8f)))
    // Swiping away and back shows the photo un-zoomed again.
    LaunchedEffect(isCurrent) {
        if (!isCurrent) zoom.zoomableState.resetZoom()
    }
    Box(Modifier.fillMaxSize()) {
        // The grid's thumbnail shows at once, until the full photo has loaded on top of it.
        if (!zoom.isImageDisplayed && item.isInLibrary) {
            AsyncImage(Thumbnail(item), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        ZoomableAsyncImage(
            model = item.uri,
            contentDescription = item.name,
            state = zoom,
            onClick = { onTap() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun rememberVideoPlayer(): ExoPlayer {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    return player
}

/** What the video controls show, updated from the player. */
private class Playback {
    var isPlaying by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
}

@Composable
private fun rememberPlayback(player: ExoPlayer): Playback {
    val playback = remember { Playback() }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playback.isPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                playback.ended = state == Player.STATE_ENDED
                if (state == Player.STATE_READY) playback.duration = player.duration.coerceAtLeast(0)
                if (state == Player.STATE_IDLE) playback.position = 0
                if (state != Player.STATE_IDLE) playback.failed = false
            }

            override fun onPlayerError(error: PlaybackException) {
                playback.failed = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(playback.isPlaying) {
        do {
            playback.position = player.currentPosition
            delay(200)
        } while (playback.isPlaying)
    }
    // The screen stays on while a video plays.
    val view = LocalView.current
    DisposableEffect(playback.isPlaying) {
        view.keepScreenOn = playback.isPlaying
        onDispose { view.keepScreenOn = false }
    }
    return playback
}

// PlayerSurface and its sizing helpers are still marked unstable in Media3.
@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(item: MediaItem, active: Boolean, player: ExoPlayer, onTap: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
    ) {
        val presentation = rememberPresentationState(player)
        if (active) {
            PlayerSurface(
                player = player,
                surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                modifier = Modifier.resizeWithContentScale(ContentScale.Fit, presentation.videoSizeDp),
            )
        }
        if (!active || presentation.coverSurface) {
            AsyncImage(Thumbnail(item), contentDescription = item.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (!active) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(64.dp).background(ScrimColor, CircleShape).padding(8.dp),
            )
        }
    }
}

@Composable
private fun VideoControls(player: ExoPlayer, playback: Playback) {
    var seeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    val duration = playback.duration
    val fraction = if (seeking) seekFraction else if (duration > 0) playback.position.toFloat() / duration else 0f

    if (playback.failed) {
        Text(
            stringResource(R.string.video_failed),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        IconButton(onClick = {
            when {
                playback.isPlaying -> player.pause()
                playback.ended -> {
                    player.seekTo(0)
                    player.play()
                }
                else -> player.play()
            }
        }) {
            Icon(
                if (playback.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(if (playback.isPlaying) R.string.pause else R.string.play),
                tint = Color.White,
            )
        }
        Text(formatDuration((fraction * duration).toLong()), color = Color.White, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = {
                seeking = true
                seekFraction = it
            },
            onValueChangeFinished = {
                player.seekTo((seekFraction * duration).toLong())
                seeking = false
            },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(formatDuration(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

/** Light-on-dark system bars over the black viewer; hidden with the viewer's own bars. */
@Composable
private fun DarkSystemBars(chromeVisible: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(controller) {
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(chromeVisible) {
        if (chromeVisible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun InfoSheet(item: MediaItem, place: String?) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
        InfoRow(R.string.info_name, item.name)
        if (item.dateMillis > 0) InfoRow(R.string.info_date, "${fullDate(item.dateMillis)}, ${timeOfDay(item.dateMillis)}")
        if (place != null) InfoRow(R.string.info_place, place)
        if (item.sizeBytes > 0) InfoRow(R.string.info_size, fileSize(item.sizeBytes))
        if (item.width > 0 && item.height > 0) {
            InfoRow(
                R.string.info_resolution,
                stringResource(R.string.megapixels, item.width, item.height, item.width.toLong() * item.height / 1_000_000.0),
            )
        }
        if (item.isVideo && item.durationMillis > 0) InfoRow(R.string.info_duration, formatDuration(item.durationMillis))
        if (item.relativePath.isNotEmpty()) InfoRow(R.string.info_folder, item.relativePath.trimEnd('/'))
        if (item.mimeType.isNotEmpty()) InfoRow(R.string.info_type, item.mimeType)
    }
}

@Composable
private fun InfoRow(label: Int, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
