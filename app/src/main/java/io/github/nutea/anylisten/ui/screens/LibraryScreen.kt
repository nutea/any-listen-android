package io.github.nutea.anylisten.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.AppViewModel
import io.github.nutea.anylisten.ui.LibraryUiState
import io.github.nutea.anylisten.ui.confirmHaptic
import io.github.nutea.anylisten.ui.tickHaptic

enum class TrackAction { PLAY, FAVORITE, ADD, REMOVE, DOWNLOAD, PLAY_LATER, MOVE }

@Composable
fun PlaylistScreen(vm: AppViewModel, onBack: () -> Unit, onSearch: () -> Unit, onOpenPlayer: () -> Unit,
    listState: LazyListState = rememberLazyListState(), canInteract: () -> Boolean = { true }) {
    val state by vm.library.collectAsState()
    val player = listPlayback(vm)
    val inventory by vm.inventory.collectAsState()
    val downloadedKeys = inventory?.verifiedKeys.orEmpty()
    val playableKeys = inventory?.playableKeys.orEmpty()
    val playable = remember(state.filtered, state.snapshot.offline, playableKeys) {
        if (state.snapshot.offline) state.filtered.filter { it.cacheKey in playableKeys } else state.filtered
    }
    var tools by remember { mutableStateOf(false) }
    if (tools) PlaylistToolsSheet(vm) { tools = false }
    LibraryContent(state, player.key, vm::artworkUrl, vm::isFavorite, vm::selectPlaylist,
        vm::updateQuery, { if (canInteract()) vm.play(playable, sourceListId = state.selected?.id) }, { if (canInteract()) vm.requestDownload(state.filtered.filterNot { it.cacheKey in downloadedKeys }) },
        { it.cacheKey in playableKeys }, vm::setSort, listState = listState,
        onBack = onBack, onSearch = onSearch, onManageTracks = { vm.clearPlaylistError(); tools = true }, isPlaying = player.isPlaying, downloaded = { it.cacheKey in downloadedKeys },
        onBatch = { tracks, action ->
            if (canInteract()) when (action) {
                TrackAction.ADD -> vm.startAddToPlaylist(tracks)
                TrackAction.MOVE -> vm.startMoveToPlaylist(tracks)
                TrackAction.REMOVE -> vm.removeFromSelected(tracks)
                TrackAction.DOWNLOAD -> vm.requestDownload(tracks)
                TrackAction.PLAY_LATER -> vm.playLater(tracks)
                else -> Unit
            }
        },
    ) { track, action ->
        if (canInteract()) when (action) {
            TrackAction.PLAY -> if (player.key == track.cacheKey) onOpenPlayer() else vm.play(playable, track, sourceListId = state.selected?.id)
            TrackAction.FAVORITE -> vm.toggleFavorite(track)
            TrackAction.ADD -> vm.startAddToPlaylist(track)
            TrackAction.MOVE -> vm.startMoveToPlaylist(listOf(track))
            TrackAction.REMOVE -> vm.removeFromSelected(track)
            TrackAction.DOWNLOAD -> vm.download(listOf(track))
            TrackAction.PLAY_LATER -> vm.playLater(listOf(track))
        }
    }
}

@Composable
fun LibraryDialogs(vm: AppViewModel) {
    val state by vm.library.collectAsState()
    state.pendingAdd?.let { tracks ->
        AddToPlaylistSheet(vm.addTargets(), tracks.size,
            artwork = { playlist -> vm.playlistArtworkUrl(playlist)
                ?: vm.artworkUrl(state.snapshot.tracksByPlaylist[playlist.id]?.firstOrNull()) },
            onSelect = vm::confirmAddToPlaylist, onDismiss = vm::cancelAddToPlaylist,
            moving = state.pendingMoveFrom != null,
            duplicates = { playlist -> tracks.count { track -> state.snapshot.tracksByPlaylist[playlist.id].orEmpty().any { it.identity.remoteTrackId == track.identity.remoteTrackId } } })
    }
    state.pendingDownload?.let { tracks ->
        AlertDialog(onDismissRequest = vm::cancelPendingDownload,
            title = { Text(stringResource(R.string.download_confirm_title)) },
            text = { Text(stringResource(R.string.download_confirm_body, tracks.size)) },
            confirmButton = { TextButton(onClick = vm::confirmPendingDownload) { Text(stringResource(R.string.download_all)) } },
            dismissButton = { TextButton(onClick = vm::cancelPendingDownload) { Text(stringResource(R.string.dialog_cancel)) } })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryContent(
    state: LibraryUiState, currentKey: String?, artwork: (Track?) -> String?, favorite: (Track) -> Boolean,
    onSelect: (Playlist) -> Unit, onQuery: (String) -> Unit,
    onPlayAll: () -> Unit, onDownloadAll: () -> Unit,
    offlineReady: (Track) -> Boolean = { false },
    onSort: (TrackSortField) -> Unit = {},
    onBatch: (List<Track>, TrackAction) -> Unit = { _, _ -> },
    onBack: (() -> Unit)? = null,
    onSearch: () -> Unit = {},
    onManageTracks: () -> Unit = {},
    downloaded: (Track) -> Boolean = { false },
    isPlaying: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    onAction: (Track, TrackAction) -> Unit,
) {
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var removeTrack by remember { mutableStateOf<Track?>(null) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var sortMenu by remember { mutableStateOf(false) }
    var batchRemove by remember { mutableStateOf(false) }
    val hapticView = LocalView.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    val pinned by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    var locatedKey by remember { mutableStateOf<String?>(null) }
    var locateJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val currentIndex = remember(state.filtered, currentKey) { state.filtered.indexOfFirst { it.cacheKey == currentKey } }
    val selectedTracks = remember(state.filtered, selectedKeys) {
        if (selectedKeys.isEmpty()) emptyList() else state.filtered.filter { it.cacheKey in selectedKeys }
    }
    fun exitSelect() {
        selecting = false
        selectedKeys = emptySet()
    }
    BackHandler(enabled = selecting) { exitSelect() }
    LaunchedEffect(state.selected?.id) { exitSelect() }
    LazyColumn(Modifier.fillMaxSize().testTag("song_list"), state = listState,
        contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column {
                val name = state.selected?.let { playlistName(it) }.orEmpty()
                val tools: @Composable RowScope.() -> Unit = {
                    if (state.selected?.canManage == true) IconButton(onClick = onManageTracks,
                        enabled = !state.snapshot.offline && !state.playlistBusy, modifier = Modifier.testTag("playlist_tools_button")) {
                        Icon(Icons.Default.EditNote, stringResource(R.string.playlist_tools))
                    }
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Rounded.Search, stringResource(R.string.show_search))
                    }
                }
                if (onBack == null) PageHeading(name, actions = tools)
                else DetailHeading(name, onBack, actions = tools)
                Column(Modifier.padding(horizontal = 20.dp)) {
                    if (state.snapshot.offline) Notice(stringResource(R.string.offline_banner))
                    state.playlistError?.let { Notice(it, error = true) }
                    state.error?.let { Notice(it, error = true) }
                }
            }
        }
        if (state.snapshot.playlists.isEmpty()) {
            item { EmptyContent(Icons.Default.LibraryMusic, stringResource(R.string.library_empty_title), stringResource(R.string.library_empty)) }
        } else {
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 3.dp, bottom = 4.dp)) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val hasRoomForIcon = maxWidth >= 340.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.2f
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (selecting) {
                                    Column(Modifier.weight(1f)) {
                                        Text(stringResource(R.string.selection_count, selectedTracks.size, state.filtered.size),
                                            style = MaterialTheme.typography.titleSmall)
                                        Text(stringResource(R.string.selection_scope), style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    val playlist = state.selected
                                    val id = playlist?.id
                                    if (hasRoomForIcon && !pinned && id != null && id in listOf("default", "love", "last_played")) {
                                        CollectionArtwork(id, Modifier.size(36.dp))
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        if (pinned && playlist != null) {
                                            Text(playlistName(playlist), style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(stringResource(R.string.track_count, state.filtered.size),
                                            style = if (pinned) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (!selecting) IconButton(onClick = {
                                    if (currentIndex >= 0) {
                                        locateJob?.cancel()
                                        locateJob = scope.launch {
                                            hapticView.tickHaptic()
                                            val offset = -listState.layoutInfo.viewportSize.height / 3
                                            // The title and pinned toolbar precede the track rows.
                                            if (motion) listState.animateScrollToItem(currentIndex + 2, offset)
                                            else listState.scrollToItem(currentIndex + 2, offset)
                                            locatedKey = currentKey
                                            delay(1600)
                                            locatedKey = null
                                        }
                                    }
                                }, enabled = currentIndex >= 0) {
                                    Icon(Icons.Default.MyLocation, stringResource(R.string.locate_current_track))
                                }
                                Box {
                                    IconButton(onClick = { sortMenu = true }) {
                                        Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_tracks))
                                    }
                                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                        Text(stringResource(R.string.sort_local_only), style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                        sortFields(state.selected?.id).forEach { field ->
                                            DropdownMenuItem(
                                                text = { Text(sortLabel(field, state.sort == field, state.sortAscending)) },
                                                onClick = { onSort(field); sortMenu = false },
                                            )
                                        }
                                    }
                                }
                                if (selecting) {
                                    val pending = selectedTracks.filterNot(downloaded)
                                    val allDownloaded = selectedTracks.isNotEmpty() && pending.isEmpty()
                                    IconButton(onClick = { onBatch(pending, TrackAction.DOWNLOAD); exitSelect() }, enabled = pending.isNotEmpty()) {
                                        Icon(if (allDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                            stringResource(if (allDownloaded) R.string.cd_downloaded else R.string.cd_download))
                                    }
                                    IconButton(onClick = { exitSelect() }) {
                                        Icon(Icons.Default.Close, stringResource(R.string.clear_selection))
                                    }
                                } else {
                                    val allDownloaded = state.filtered.isNotEmpty() && state.filtered.all(downloaded)
                                    IconButton(onClick = onDownloadAll, enabled = state.filtered.isNotEmpty() && !allDownloaded) {
                                        Icon(if (allDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                            stringResource(if (allDownloaded) R.string.cd_downloaded else R.string.download_all))
                                    }
                                    val canPlayAll = if (state.snapshot.offline) state.filtered.any(offlineReady) else state.filtered.isNotEmpty()
                                    FilledIconButton(onClick = onPlayAll, enabled = canPlayAll) {
                                        Icon(Icons.Rounded.PlayArrow, stringResource(R.string.play_all), Modifier.size(25.dp))
                                    }
                                }
                            }
                        }
                        if (selecting) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onBatch(selectedTracks, TrackAction.ADD); exitSelect() },
                                    enabled = selectedTracks.isNotEmpty() && !state.snapshot.offline) {
                                    Text(stringResource(R.string.cd_add_to_playlist))
                                }
                                if (state.selected?.canManage == true) TextButton(onClick = { onBatch(selectedTracks, TrackAction.MOVE); exitSelect() },
                                    enabled = selectedTracks.isNotEmpty() && !state.snapshot.offline && !state.playlistBusy) { Text(stringResource(R.string.playlist_move_tracks)) }
                                TextButton(onClick = { batchRemove = true },
                                    enabled = selectedTracks.isNotEmpty() && state.selected?.canMutateOnline == true && !state.snapshot.offline) {
                                    Text(stringResource(R.string.cd_remove))
                                }
                                TextButton(onClick = {
                                    onBatch(selectedTracks, TrackAction.PLAY_LATER)
                                    exitSelect()
                                }, enabled = selectedTracks.isNotEmpty()) {
                                    Text(stringResource(R.string.play_later))
                                }
                            }
                        }
                    }
                }
            }
            if (state.filtered.isEmpty()) item {
                val lastPlayed = state.selected?.id == ProtocolConstants.LIST_LAST_PLAYED && state.query.isBlank()
                EmptyContent(
                    if (lastPlayed) Icons.Default.History else Icons.Default.SearchOff,
                    stringResource(if (lastPlayed) R.string.list_last_played else R.string.no_tracks_title),
                    stringResource(
                        when {
                            state.query.isNotBlank() -> R.string.search_empty_detail
                            lastPlayed -> R.string.last_played_empty_detail
                            else -> R.string.playlist_empty_detail
                        },
                    ),
                )
            }
            itemsIndexed(state.filtered, key = { _, track -> track.cacheKey }, contentType = { _, _ -> "track" }) { index, track ->
                val selected = track.cacheKey == currentKey
                val playable = selected || !state.snapshot.offline || offlineReady(track)
                val checked = track.cacheKey in selectedKeys
                val active = if (selecting) checked else selected
                val highlight by animateColorAsState(when {
                    track.cacheKey == locatedKey -> MaterialTheme.colorScheme.primaryContainer
                    active -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = .46f)
                    else -> Color.Transparent
                }, tween(if (motion) 190 else 0), label = "highlight track")
                Row(Modifier.fillMaxWidth().heightIn(min = 65.dp).testTag("song_${track.cacheKey}")
                    .semantics { this.selected = active }.background(highlight)
                    .combinedClickable(
                        onClick = {
                            if (selecting) {
                                hapticView.tickHaptic()
                                selectedKeys = if (checked) selectedKeys - track.cacheKey else selectedKeys + track.cacheKey
                            } else if (playable) onAction(track, TrackAction.PLAY)
                        },
                        onLongClick = {
                            hapticView.confirmHaptic()
                            selecting = true
                            selectedKeys = selectedKeys + track.cacheKey
                        },
                    )
                    .padding(start = if (selecting) 6.dp else 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (selecting) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selectedKeys = if (it) selectedKeys + track.cacheKey else selectedKeys - track.cacheKey
                        })
                    }
                    Artwork(artwork(track), Modifier.size(48.dp), seed = track.cacheKey, radius = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                playable || selecting -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = .4f)
                            })
                        Text(trackSubtitle(track), Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) PlaybackIndicator(isPlaying)
                    if (!selecting) IconButton(onClick = { menuTrack = track }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.track_options, track.title)) }
                }
                if (index != state.filtered.lastIndex) RowDivider(if (selecting) 126.dp else 80.dp)
            }
        }
    }
    menuTrack?.let { track ->
        TrackActionSheet(track, artwork(track), favorite(track), downloaded(track), state.snapshot.offline,
            dismiss = { menuTrack = null }, onAction = onAction,
            remove = if (state.selected?.canMutateOnline == true) ({ removeTrack = track }) else null)
    }
    removeTrack?.let { track ->
        AlertDialog(onDismissRequest = { removeTrack = null }, title = { Text(stringResource(R.string.cd_remove)) },
            text = { Text(stringResource(R.string.remove_track_confirm, track.title)) },
            confirmButton = { TextButton(onClick = { removeTrack = null; onAction(track, TrackAction.REMOVE) }) { Text(stringResource(R.string.confirm_remove)) } },
            dismissButton = { TextButton(onClick = { removeTrack = null }) { Text(stringResource(R.string.dialog_cancel)) } })
    }
    if (batchRemove) {
        AlertDialog(onDismissRequest = { batchRemove = false }, title = { Text(stringResource(R.string.cd_remove)) },
            text = { Text(stringResource(R.string.batch_remove_confirm, selectedTracks.size, state.selected?.let { playlistName(it) }.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    batchRemove = false
                    onBatch(selectedTracks, TrackAction.REMOVE)
                    exitSelect()
                }) { Text(stringResource(R.string.confirm_remove)) }
            },
            dismissButton = { TextButton(onClick = { batchRemove = false }) { Text(stringResource(R.string.dialog_cancel)) } })
    }
}

private fun sortFields(playlistId: String?): List<TrackSortField> =
    if (playlistId == ProtocolConstants.LIST_LAST_PLAYED) {
        listOf(TrackSortField.PLAY_TIME) + TrackSortField.entries.filter { it != TrackSortField.PLAY_TIME }
    } else {
        TrackSortField.entries.filter { it != TrackSortField.PLAY_TIME }
    }

@Composable
private fun sortLabel(field: TrackSortField, selected: Boolean, ascending: Boolean): String {
    val name = stringResource(when (field) {
        TrackSortField.TITLE -> R.string.sort_title
        TrackSortField.ARTIST -> R.string.sort_artist
        TrackSortField.ALBUM -> R.string.sort_album
        TrackSortField.PLAY_TIME -> R.string.sort_play_time
        TrackSortField.SERVER_ORDER -> R.string.playlist_server_order
    })
    if (!selected) return name
    return name + if (ascending) " ↑" else " ↓"
}
