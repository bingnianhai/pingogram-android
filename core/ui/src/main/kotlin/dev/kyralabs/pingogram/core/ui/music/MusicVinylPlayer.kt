package dev.kyralabs.pingogram.core.ui.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassSlider
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.theme.isAmoledBlack
import dev.kyralabs.pingogram.core.ui.theme.spacing

/** One row of the player's queue or favourites list (stage 8.9). */
data class MusicPlayerTrack(
    val key: String,
    val title: String,
    val performer: String,
    val durationSeconds: Int,
    val coverFileId: Int?,
    val isCurrent: Boolean = false,
)

/**
 * Stage 8.9: the full-screen music player, QQ-Music style — a vinyl record (deliberately not liquid glass)
 * that turns while [isPlaying], the cover at its centre, title and performer bottom-left with the heart at
 * their right, a seek bar, and mode / previous / play-pause / next / queue along the bottom. The background is
 * the global wallpaper blurred, or a plain surface without one. [progress] is 0–1, read as it changes.
 * The queue button opens a sheet with 正在播放 and 音乐收藏; favourites remove on long press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicVinylPlayer(
    title: String,
    performer: String,
    coverFileId: Int?,
    isPlaying: Boolean,
    isFavourite: Boolean,
    progress: () -> Float,
    durationSeconds: Int,
    mode: MusicPlayMode,
    queue: List<MusicPlayerTrack>,
    favourites: List<MusicPlayerTrack>,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onCycleMode: () -> Unit,
    onToggleFavourite: () -> Unit,
    onPlayQueue: (Int) -> Unit,
    onPlayFavourite: (Int) -> Unit,
    onRemoveFavourite: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetOpen by remember { mutableIntStateOf(0) } // 0 closed, 1 queue, 2 favourites tab first
    Box(modifier.fillMaxSize()) {
        // Same aurora/wallpaper background as every other page (UI-02);
        // the wallpaper blur is baked into the cached blurred bitmap
        // instead of a resident full-screen blur layer (glass L4).
        val hasWallpaper = GlassSettings.backgroundUri != null && !GlassSettings.customBackgroundFailed
        Box(
            Modifier.fillMaxSize().glassAuroraBackground(
                extraBlurDp = if (hasWallpaper) 20f else 0f,
            ),
        )
        if (hasWallpaper) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)))
        } else if (isAmoledBlack()) {
            // UI-33: AMOLED pages are true black, not aurora grey.
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // R26: the disc shrinks with the window instead of pushing the
        // controls off a short or landscape screen. The chrome around it
        // (top row, titles, seek bar, controls) needs about 300dp.
        val discSize = minOf(300.dp, (maxHeight - 300.dp).coerceAtLeast(120.dp), (maxWidth - 48.dp).coerceAtLeast(120.dp))
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = MaterialTheme.spacing.windowMarginMedium),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassRoundButton(R.drawable.ic_keyboard_arrow_down, stringResource(R.string.music_collapse_player), onClose)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.weight(1f))
            VinylDisc(coverFileId, isPlaying, discSize, Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Stage 9.5: both lines always occupy their height, so
                // switching between a track with a performer and one
                // without cannot shove the seek bar and controls.
                Column(Modifier.weight(1f)) {
                    Text(
                        title.ifBlank { stringResource(R.string.music_audio) },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        performer.ifBlank { " " },
                        // R30: the blank placeholder keeps its height
                        // but must not be a screen-reader stop.
                        modifier = if (performer.isBlank()) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassRoundButton(
                    if (isFavourite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                    if (isFavourite) stringResource(R.string.music_unfavourite) else stringResource(R.string.music_favourite),
                    onToggleFavourite,
                    tint = if (isFavourite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            key(title, performer, coverFileId, durationSeconds) {
                SeekBar(progress, durationSeconds, onSeek)
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeButton(mode, onCycleMode)
                GlassRoundButton(R.drawable.ic_skip_previous_filled, stringResource(R.string.music_previous), onPrevious)
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .canonicalGlass(CircleShape, GlassTint.Surface, GlassSampling.Half)
                        .clickable(onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(
                            if (isPlaying) R.drawable.ic_pause_filled else R.drawable.ic_play_arrow_filled,
                        ),
                        contentDescription = if (isPlaying) stringResource(R.string.music_pause) else stringResource(R.string.music_play),
                        modifier = Modifier.size(36.dp),
                    )
                }
                GlassRoundButton(R.drawable.ic_skip_next_filled, stringResource(R.string.music_next), onNext)
                GlassRoundButton(R.drawable.ic_format_list_bulleted, stringResource(R.string.music_playlist), { sheetOpen = 1 })
            }
        }
        }
    }
    if (sheetOpen != 0) {
        // The unified glass sheet (28dp, handle, modal marker) instead
        // of a native flat ModalBottomSheet (glass H3, UI-02).
        PingogramBottomSheet(
            onDismissRequest = { sheetOpen = 0 },
            sheetState = rememberBottomSheetState(SheetValue.PartiallyExpanded),
        ) {
            QueueSheet(
                queue = queue,
                favourites = favourites,
                onPlayQueue = {
                    sheetOpen = 0
                    onPlayQueue(it)
                },
                onPlayFavourite = {
                    sheetOpen = 0
                    onPlayFavourite(it)
                },
                onRemoveFavourite = onRemoveFavourite,
            )
        }
    }
}

@Composable
private fun VinylDisc(
    coverFileId: Int?,
    isPlaying: Boolean,
    discSize: androidx.compose.ui.unit.Dp = 300.dp,
    modifier: Modifier = Modifier,
) {
    // Stage 9.5: the angle accumulates only while playing and holds
    // where it stopped on pause; the old infinite transition snapped
    // back to 0 the moment isPlaying went false, so the disc visibly
    // jumped on every pause. Read in the layer phase only.
    val angle = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                angle.animateTo(
                    angle.value + 360f,
                    tween(18_000, easing = LinearEasing),
                )
                angle.snapTo(angle.value % 360f)
            }
        }
    }
    Box(
        modifier
            .size(discSize)
            .graphicsLayer { rotationZ = angle.value },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(Color(0xFF141414), radius)
            for (ring in 1..7) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = radius * (0.98f - ring * 0.055f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
                )
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = radius * 0.72f,
                center = Offset(size.width * 0.36f, size.height * 0.30f),
            )
        }
        // UI-32: the centre label is canonical glass over the black
        // disc (the disc itself stays black, registered as the vinyl
        // exception), not a flat surfaceContainerHighest block.
        Box(
            Modifier
                .size(discSize / 2)
                .clip(CircleShape)
                .canonicalGlass(CircleShape, GlassTint.Surface, GlassSampling.Fallback),
            contentAlignment = Alignment.Center,
        ) {
            if (coverFileId != null) {
                val context = LocalPlatformContext.current
                val coverPx = with(LocalDensity.current) { (discSize / 2).roundToPx().coerceAtLeast(1) }
                AsyncImage(
                    // Decoded at the label's size, not the cover's own.
                    model =
                        remember(context, coverFileId, coverPx) {
                            ImageRequest.Builder(context)
                                .data(TdlibFileImage(coverFileId))
                                .size(coverPx)
                                .build()
                        },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_music_note),
                    contentDescription = null,
                    modifier = Modifier.size(discSize / 5),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurfaceVariant),
        )
    }
}

@Composable
private fun SeekBar(
    progress: () -> Float,
    durationSeconds: Int,
    onSeek: (Float) -> Unit,
) {
    var dragging by remember { mutableFloatStateOf(-1f) }
    // R25: progress is read only inside this whole-second derived state
    // (the clocks) and the slider's draw/layer phases (its lambda
    // value), never in composition — a playback tick no longer
    // recomposes the seek bar. The caller keys this bar by track, so a
    // drag fraction cannot carry into the next song.
    val shownSeconds by remember(durationSeconds) {
        derivedStateOf {
            val fraction = if (dragging >= 0f) dragging else progress().coerceIn(0f, 1f)
            (fraction * durationSeconds).toInt()
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        GlassSlider(
            value = { if (dragging >= 0f) dragging else progress().coerceIn(0f, 1f) },
            valueRange = 0f..1f,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                if (dragging >= 0f) onSeek(dragging)
                dragging = -1f
            },
            onValueChangeCancelled = { dragging = -1f },
            contentDescription = stringResource(R.string.music_seek),
            stateDescription = { formatClock(shownSeconds) + " / " + formatClock(durationSeconds) },
        )
        // Stage 9.5: minimum-width clocks, so 9:59 -> 10:00 cannot
        // shift the row while playing or scrubbing; a minimum, not a
        // fixed width, so a 100-minute track is not clipped (R26).
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatClock(shownSeconds),
                modifier = Modifier.widthIn(min = 56.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                formatClock(durationSeconds),
                modifier = Modifier.widthIn(min = 56.dp),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun ModeButton(
    mode: MusicPlayMode,
    onClick: () -> Unit,
) {
    val label =
        when (mode) {
            MusicPlayMode.SingleLoop -> stringResource(R.string.music_mode_single_loop)
            MusicPlayMode.ListLoop -> stringResource(R.string.music_mode_list_loop)
            MusicPlayMode.Shuffle -> stringResource(R.string.music_mode_shuffle)
            MusicPlayMode.Reverse -> stringResource(R.string.music_mode_reverse)
        }
    // Stage 9.5: a bounded width — the label changes length per mode
    // (随机 vs 单首循环) and used to shove the whole control row; bounded,
    // not fixed, so large fonts are not clipped inside 88dp (R26).
    Box(
        Modifier
            .widthIn(min = 72.dp, max = 112.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .canonicalGlass(RoundedCornerShape(50), GlassTint.Surface, GlassSampling.Half)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GlassRoundButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.Unspecified,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .canonicalGlass(CircleShape, GlassTint.Surface, GlassSampling.Half)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QueueSheet(
    queue: List<MusicPlayerTrack>,
    favourites: List<MusicPlayerTrack>,
    onPlayQueue: (Int) -> Unit,
    onPlayFavourite: (Int) -> Unit,
    onRemoveFavourite: (Int) -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    // Clicks resolve their index by track key at click time: the queue
    // can change under an open sheet (a song ends, a favourite is
    // removed), and a captured index would then play the wrong track.
    val currentQueue by rememberUpdatedState(queue)
    val currentFavourites by rememberUpdatedState(favourites)
    val currentOnPlayQueue by rememberUpdatedState(onPlayQueue)
    val currentOnPlayFavourite by rememberUpdatedState(onPlayFavourite)
    val currentOnRemoveFavourite by rememberUpdatedState(onRemoveFavourite)
    // Stage 9.5: fixed sheet height — switching 正在播放/音乐收藏 or
    // an empty list used to resize the sheet and jump the content.
    // R27: capped by the window, so a short landscape screen keeps the
    // tabs reachable instead of a 520dp sheet taller than the display.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(minOf(520.dp, maxHeight))
            .padding(horizontal = 20.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            SheetTab(stringResource(R.string.music_now_playing), tab == 0) { tab = 0 }
            SheetTab(stringResource(R.string.music_favourites), tab == 1) { tab = 1 }
        }
        Spacer(Modifier.height(8.dp))
        val tracks = if (tab == 0) queue else favourites
        if (tracks.isEmpty()) {
            // UI-45/R27: a centred empty state filling the sheet, not
            // grey text pinned to the top of a tall blank.
            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_music_note),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(MaterialTheme.spacing.medium))
                Text(
                    if (tab == 0) {
                        stringResource(R.string.music_queue_empty)
                    } else {
                        stringResource(R.string.music_favourites_empty)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(tracks, key = { _, track -> track.key }) { index, track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(GlassRowShape)
                            .canonicalGlass(
                                shape = GlassRowShape,
                                tint = if (track.isCurrent) GlassTint.Selected else GlassTint.Row,
                                sampling = GlassSampling.Fallback,
                            )
                            .combinedClickable(
                                onClick = {
                                    if (tab == 0) {
                                        val at = currentQueue.indexOfFirst { it.key == track.key }
                                        if (at >= 0) currentOnPlayQueue(at)
                                    } else {
                                        val at = currentFavourites.indexOfFirst { it.key == track.key }
                                        if (at >= 0) currentOnPlayFavourite(at)
                                    }
                                },
                                onLongClick = {
                                    if (tab == 1) {
                                        val at = currentFavourites.indexOfFirst { it.key == track.key }
                                        if (at >= 0) currentOnRemoveFavourite(at)
                                    }
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title.ifBlank { stringResource(R.string.music_audio) },
                                color =
                                    if (track.isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                // UI-20: a named style, emphasized for the
                                // current track, not a Bold override whose
                                // width jumps between rows.
                                style =
                                    if (track.isCurrent) {
                                        MaterialTheme.typography.titleMediumEmphasized
                                    } else {
                                        MaterialTheme.typography.titleMedium
                                    },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (track.performer.isNotBlank()) {
                                Text(
                                    track.performer,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(formatClock(track.durationSeconds), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun SheetTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .canonicalGlass(
                shape = RoundedCornerShape(50),
                tint = if (selected) GlassTint.Selected else GlassTint.Transparent,
                sampling = GlassSampling.Fallback,
            )
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            style =
                if (selected) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
            color =
                if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%d:%02d".format(safe / 60, safe % 60)
}

/**
 * Stage 8.9: a song tapped outside the chat feature (shared media) asks the app's music player to open it;
 * the player host collects these. Features share no code, so the request crosses through here.
 */
object MusicPlayerRequests {
    private val mutable =
        kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 4)
    val requests: kotlinx.coroutines.flow.SharedFlow<Pair<Long, Long>> = mutable

    fun play(
        chatId: Long,
        messageId: Long,
    ) {
        mutable.tryEmit(chatId to messageId)
    }
}
