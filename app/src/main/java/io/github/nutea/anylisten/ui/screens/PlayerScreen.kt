package io.github.nutea.anylisten.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.AppViewModel
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import kotlinx.coroutines.launch

data class PlayerActions(
    val back: () -> Unit, val toggle: () -> Unit, val previous: () -> Unit, val next: () -> Unit,
    val favorite: () -> Unit, val seek: (Long) -> Unit, val mode: (PlaybackMode) -> Unit,
    val queuePlay: (Track) -> Unit, val queueRemove: (Track) -> Unit,
    val download: () -> Unit = {}, val more: () -> Unit = {},
    val translation: (Boolean) -> Unit = {}, val lyricOffset: (Long) -> Unit = {},
    val romanization: (Boolean) -> Unit = {}, val karaoke: (Boolean) -> Unit = {},
    val comments: () -> Unit = {},
    val repairLyrics: () -> Unit = {},
    val effects: (io.github.nutea.anylisten.core.model.AudioEffectsSettings) -> Unit = {},
    val artist: () -> Unit = {}, val album: () -> Unit = {},
    val style: (PlayerStyle) -> Unit = {},
    val queueMove: (String, String) -> Unit = { _, _ -> },
    val sleepStart: (Long) -> Unit = {}, val sleepAfterTrack: () -> Unit = {}, val sleepCancel: () -> Unit = {},
)

@Composable
fun PlayerScreen(vm: AppViewModel, onBack: () -> Unit, onArtist: (Track) -> Unit = {}, onAlbum: (Track) -> Unit = {}) {
    val state by vm.player.collectAsState()
    val style by vm.playerStyle.collectAsState()
    val effects by vm.effects.collectAsState()
    val effectsState by vm.effectsState.collectAsState()
    var repairTrack by remember { mutableStateOf<Track?>(null) }
    var showComments by remember { mutableStateOf(false) }
    if (showComments) state.track?.let { CommentsSheet(it, vm.musicComments) { showComments = false } }
    val library by vm.library.collectAsState()
    val requested by vm.playerSheet.collectAsState()
    repairTrack?.let { track -> key(track.cacheKey) { LyricRepairSheet(track, LyricRepairActions(vm.lyricRepair, { vm.hasLocalLyrics(track) },
        { lyrics, server -> vm.applyLyrics(track, lyrics, server) }, { server -> vm.resetLyrics(track, server) }), library.snapshot.offline) { repairTrack = null } } }
    val downloadedKeys = downloadedTrackKeys(vm)
    PlayerContent(state, vm::artworkUrl, state.track?.let { vm.isFavorite(it) } == true, library.snapshot.offline,
        PlayerActions({ vm.cancelAddToPlaylist(); onBack() }, vm::togglePlayPause, vm::skipPrevious, vm::skipNext,
            { state.track?.let(vm::toggleFavorite) }, vm::seekTo, vm::setPlayMode, vm::playQueueItem, vm::removeQueueItem,
            download = { state.track?.let { vm.download(listOf(it)) } },
            more = { state.track?.let(vm::startAddToPlaylist) },
            translation = vm::setShowTranslation, lyricOffset = vm::setLyricOffset,
            romanization = vm::setShowRomanization, karaoke = vm::setKaraokeEnabled, comments = { showComments = true },
            artist = { state.track?.let(onArtist) }, album = { state.track?.let(onAlbum) }, style = vm::setPlayerStyle,
            queueMove = vm::moveQueueItem, sleepStart = vm::startSleepTimer, sleepAfterTrack = vm::stopAfterCurrentTrack,
            sleepCancel = vm::cancelSleepTimer, repairLyrics = { repairTrack = state.track }, effects = vm::setAudioEffects),
        source = library.selected?.let { playlistName(it) }, startSheet = requested,
        onSheetConsumed = vm::consumePlayerSheet, downloaded = state.track?.cacheKey in downloadedKeys, style = style, effects = effects, effectsState = effectsState,
        overlayVisible = showComments || repairTrack != null || library.pendingAdd != null || library.pendingDownload != null)

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerContent(
    state: PlayerUiState, artwork: (Track?) -> String?, favorite: Boolean, offline: Boolean, actions: PlayerActions,
    source: String? = null, startSheet: String? = null, onSheetConsumed: () -> Unit = {},
    downloaded: Boolean = false,
    style: PlayerStyle = PlayerStyle.CLASSIC,
    effects: io.github.nutea.anylisten.core.model.AudioEffectsSettings = io.github.nutea.anylisten.core.model.AudioEffectsSettings(),
    effectsState: io.github.nutea.anylisten.core.model.AudioEffectsState = io.github.nutea.anylisten.core.model.AudioEffectsState(),
    overlayVisible: Boolean = false,
) {
    var sheet by remember { mutableStateOf<String?>(null) }
    val pager = rememberPagerState(pageCount = { 2 })
    val pageScope = rememberCoroutineScope()

    val motion = rememberMotionEnabled()
    fun showPage(index: Int) {
        pageScope.launch { if (motion) pager.animateScrollToPage(index) else pager.scrollToPage(index) }
    }
    LaunchedEffect(startSheet) {
        if (startSheet != null) {
            sheet = startSheet
            onSheetConsumed()
        }
    }
    BackHandler(enabled = pager.currentPage == 1 || sheet != null) {
        if (sheet != null) sheet = null else showPage(0)
    }
    val track = state.track
    // The resolved content identity (not a URL) owns image and palette continuity.
    val cover = artwork(track)
    val image = rememberArtwork(cover, owner = track?.cacheKey)
    var artworkFailed by remember(image) { mutableStateOf(false) }
    val dark = style.isDarkPlayer
    val palette = if (dark) rememberPlayerPalette(image) else PlayerPalette.Fallback
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFFFBF9FF), onPrimary = palette.bottom,
        onSurface = Color(0xFFFBF9FF), onSurfaceVariant = Color(0xFFDBD9E4),
        surface = palette.bottom, surfaceContainer = palette.top, surfaceContainerHigh = palette.top,
    ) else MaterialTheme.colorScheme
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Decide once before consuming the display cutout. The art and the controls
                // must share the same layout even when the notch costs the stage 36 dp.
                val wide = maxWidth >= 480.dp && maxWidth > maxHeight
                PlayerBackdrop(image, palette, style, pager, wide) { artworkFailed = it }
                PlayerStage(state, image, style, palette, artworkFailed, wide, pager, ::showPage,
                    favorite, offline, downloaded, source, actions, unobscured = sheet == null && !overlayVisible) { sheet = it }
            }
        }
    }
    sheet?.let { showing ->
        ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            when (showing) {
                "details" -> track?.let { PlayerDetailsContent(state, image, downloaded, offline, effects,
                    open = { sheet = it }, addToPlaylist = { sheet = null; actions.more() },
                    artist = { sheet = null; actions.artist() }, album = { sheet = null; actions.album() }) }
                "style" -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    PlayerStylePicker(style, image = image) { option -> actions.style(option); sheet = null }
                }
                "mode" -> Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    val mode = PlaybackMode.from(state.repeat, state.shuffled)
                    Text(stringResource(R.string.choose_play_mode), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    PlaybackMode.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().selectable(option == mode, role = Role.RadioButton) { actions.mode(option); sheet = null }.padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Icon(modeIcon(option), null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(modeLabel(option)), Modifier.weight(1f))
                            if (option == mode) Icon(Icons.Default.Check, stringResource(R.string.selected), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "lyrics" -> LyricSettingsContent(state, actions.copy(repairLyrics = { sheet = null; actions.repairLyrics() }))
                "queue" -> QueueSheetContent(state, artwork, actions.queuePlay, actions.queueRemove, actions.queueMove)
                "sleep" -> SleepTimerContent(state, actions) { sheet = null }
                "audio" -> AudioInfoContent(state, downloaded)
                "effects" -> AudioEffectsContent(effects, effectsState, actions.effects)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(state: PlayerUiState, artwork: (Track?) -> String?, onPlay: (Track) -> Unit,
    onRemove: (Track) -> Unit, onDismiss: () -> Unit, onMove: (String, String) -> Unit = { _, _ -> }) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        QueueSheetContent(state, artwork, onPlay, onRemove, onMove)
    }
}

@Composable
internal fun QueueSheetContent(state: PlayerUiState, artwork: (Track?) -> String?, onPlay: (Track) -> Unit,
    onRemove: (Track) -> Unit, onMove: (String, String) -> Unit) {
    val sections = remember(state.queue, state.playbackOrder, state.shuffled, state.track?.cacheKey, state.laterKeys) {
        val displayed = if (state.shuffled && state.playbackOrder.isNotEmpty()) {
            val tracksByKey = state.queue.associateBy { it.cacheKey }
            state.playbackOrder.mapNotNull(tracksByKey::get)
        } else state.queue
        QueueSections.from(displayed, state.track?.cacheKey, state.laterKeys)
    }
    val listState = rememberLazyListState()
    val drag = rememberQueueDrag(listState, sections, onMove)
    val motion = rememberMotionEnabled()
    val laterLabel = stringResource(R.string.queue_later)
    val nextLabel = stringResource(R.string.queue_next)
    Column(Modifier.fillMaxWidth().heightIn(max = 700.dp)) {
        Text(stringResource(R.string.queue_count, state.queue.size), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp))
        if (sections.later.size > 1 || sections.rest.size > 1) {
            Text(stringResource(R.string.queue_drag_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 6.dp))
        }
        LazyColumn(Modifier.weight(1f, fill = false).testTag("reorder_queue"), state = listState,
            contentPadding = PaddingValues(bottom = 20.dp)) {
            if (state.queue.isEmpty()) item {
                EmptyContent(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.player_empty), stringResource(R.string.player_empty_detail))
            }
            sections.nowPlaying?.let { item ->
                item { QueueSectionLabel(stringResource(R.string.queue_now_playing)) }
                item { QueueTrackRow(item, artwork(item), true, state.isPlaying, onPlay, onRemove) }
            }
            fun queued(label: String, tracks: List<Track>) {
                if (tracks.isEmpty()) return
                item { QueueSectionLabel(label) }
                items(tracks, key = { it.cacheKey }) { track ->
                    val placement = if (motion && drag.key != track.cacheKey)
                        Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(205, easing = ListenEase))
                    else Modifier
                    QueueTrackRow(track, artwork(track), false, state.isPlaying, onPlay, onRemove,
                        modifier = with(drag) { placement.rowModifier(track.cacheKey) },
                        dragHandle = { QueueDragHandle(drag, track, tracks) })
                }
            }
            queued(laterLabel, sections.later)
            queued(nextLabel, sections.rest)
        }
    }
}

@Composable
private fun QueueSectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 6.dp))
}

@Composable
private fun QueueTrackRow(item: Track, cover: String?, current: Boolean, isPlaying: Boolean,
    onPlay: (Track) -> Unit, onRemove: (Track) -> Unit, modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(MaterialTheme.shapes.medium)
        .background(if (current) colors.primary.copy(alpha = .09f) else Color.Transparent)
        .clickable { onPlay(item) }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(cover, Modifier.size(44.dp), seed = item.cacheKey, radius = 9.dp)
        TrackHeading(item.title, item.artist, Modifier.weight(1f).padding(start = 12.dp, end = 4.dp))
        if (current) PlaybackIndicator(isPlaying)
        IconButton(onClick = { onRemove(item) }) {
            Icon(Icons.Default.Close, stringResource(R.string.remove_queue_track, item.title),
                Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
        dragHandle?.invoke()
    }
}

internal fun modeIcon(mode: PlaybackMode) = when (mode) {
    PlaybackMode.LIST_LOOP -> Icons.Default.Repeat
    PlaybackMode.RANDOM -> Icons.Default.Shuffle
    PlaybackMode.SEQUENCE -> Icons.AutoMirrored.Filled.PlaylistPlay
    PlaybackMode.SINGLE -> Icons.Default.RepeatOne
}
internal fun modeLabel(mode: PlaybackMode) = when (mode) {
    PlaybackMode.LIST_LOOP -> R.string.cd_play_mode_list_loop
    PlaybackMode.RANDOM -> R.string.cd_play_mode_random
    PlaybackMode.SEQUENCE -> R.string.cd_play_mode_sequence
    PlaybackMode.SINGLE -> R.string.cd_play_mode_single
}
internal fun formatMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}


@Composable
private fun LyricSettingsContent(state: PlayerUiState, actions: PlayerActions) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        PlayerSheetTitle(stringResource(R.string.lyric_settings), stringResource(R.string.lyric_settings_subtitle))
        Spacer(Modifier.height(10.dp))
        FilledTonalButton(actions.repairLyrics, enabled = state.track != null, shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().testTag("lyric_repair_button")) {
            Icon(Icons.AutoMirrored.Filled.ManageSearch, null, Modifier.size(21.dp))
            Text(stringResource(R.string.lyric_repair), Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                LyricOptionRow(Icons.Default.Translate, R.string.lyric_translation,
                    if (state.lyrics?.translationRaw.isNullOrBlank()) R.string.lyric_no_translation else R.string.lyric_translation_hint,
                    state.showTranslation, actions.translation, "lyric_translation_toggle")
                RowDivider(50.dp)
                LyricOptionRow(Icons.Default.Abc, R.string.lyric_romanization,
                    if (state.lyrics?.romanizationRaw.isNullOrBlank()) R.string.lyric_no_romanization else R.string.lyric_romanization_hint,
                    state.showRomanization, actions.romanization, "lyric_romanization_toggle")
                RowDivider(50.dp)
                LyricOptionRow(Icons.Default.GraphicEq, R.string.lyric_karaoke,
                    if (state.lyrics?.karaokeLines.isNullOrEmpty()) R.string.lyric_no_karaoke else R.string.lyric_karaoke_hint,
                    state.karaokeEnabled, actions.karaoke, "lyric_karaoke_toggle")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.lyric_sync), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { actions.lyricOffset(0) }, enabled = state.lyricOffsetMs != 0L) { Text(stringResource(R.string.lyric_offset_reset)) }
        }
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.lyric_offset, state.lyricOffsetMs), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("lyric_offset_value").padding(bottom = 14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { actions.lyricOffset(LyricTiming.clamp(state.lyricOffsetMs - 100)) },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        enabled = state.lyricOffsetMs > -LyricTiming.LIMIT_MS) { Text(stringResource(R.string.lyric_earlier)) }
                    FilledTonalButton(onClick = { actions.lyricOffset(LyricTiming.clamp(state.lyricOffsetMs + 100)) },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        enabled = state.lyricOffsetMs < LyricTiming.LIMIT_MS) { Text(stringResource(R.string.lyric_later)) }
                }
            }
        }
        Text(stringResource(R.string.lyric_offset_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
    }
}

@Composable
private fun LyricOptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, subtitle: Int,
    checked: Boolean, onChecked: (Boolean) -> Unit, tag: String) {
    Row(Modifier.fillMaxWidth().testTag(tag).toggleable(value = checked, role = Role.Switch, onValueChange = onChecked)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp))
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
