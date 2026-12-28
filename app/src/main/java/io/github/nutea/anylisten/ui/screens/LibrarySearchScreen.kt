package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.nutea.anylisten.ui.tickHaptic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.first
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.AppViewModel

@Composable
fun LibrarySearchScreen(vm: AppViewModel, onBack: () -> Unit, onOpenPlayer: () -> Unit, playlistId: String? = null, focusInput: Boolean = false) {
    val state by vm.library.collectAsState()
    val player = listPlayback(vm)
    val inventory by vm.inventory.collectAsState()
    val downloadedKeys = inventory?.verifiedKeys
    val history by vm.searchHistory.collectAsState()
    val stats by vm.listeningStats.collectAsState()
    LibrarySearchContent(state.snapshot, player.key, vm::artworkUrl, vm::isFavorite,
        { it.cacheKey in inventory?.playableKeys.orEmpty() }, onBack,
        { tracks, track -> if (track.cacheKey == player.key) onOpenPlayer() else vm.play(tracks, track) }, downloaded = { it.cacheKey in downloadedKeys.orEmpty() }, isPlaying = player.isPlaying,
        history = history, stats = stats, downloadedKeys = downloadedKeys, rememberSearch = vm::rememberSearch,
        clearHistory = vm::clearSearchHistory, playlistId = playlistId, focusInput = focusInput) { track, action ->
        when(action) {
            TrackAction.FAVORITE -> vm.toggleFavorite(track)
            TrackAction.ADD -> vm.startAddToPlaylist(track)
            TrackAction.DOWNLOAD -> vm.download(listOf(track))
            TrackAction.PLAY_LATER -> vm.playLater(listOf(track))
            else -> Unit
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibrarySearchContent(snapshot: LibrarySnapshot, currentKey: String?, artwork: (Track?) -> String?,
    favorite: (Track) -> Boolean, offlineReady: (Track) -> Boolean, onBack: () -> Unit,
    onPlay: (List<Track>, Track) -> Unit, downloaded: (Track) -> Boolean = { false }, isPlaying: Boolean = false,
    history: List<String> = emptyList(), stats: List<ListeningStat>? = emptyList(), downloadedKeys: Set<String>? = emptySet(),
    rememberSearch: (String) -> Unit = {}, clearHistory: () -> Unit = {}, playlistId: String? = null,
    focusInput: Boolean = false, onAction: (Track, TrackAction) -> Unit) {
    val scopePlaylist = snapshot.playlists.firstOrNull { it.id == playlistId }
    val scopeUnavailable = playlistId != null && scopePlaylist == null
    var query by rememberSaveable(playlistId) { mutableStateOf("") }
    var menuKey by remember(playlistId) { mutableStateOf<String?>(null) }
    var onlyDownloaded by rememberSaveable(playlistId) { mutableStateOf(false) }
    var smart by rememberSaveable(playlistId) { mutableStateOf(SmartLibrary.ALL) }
    var randomSeed by rememberSaveable(playlistId) { mutableIntStateOf(0) }
    val scroll = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var requestFocus by rememberSaveable(playlistId) { mutableStateOf(focusInput) }
    val browsing by remember(playlistId) {
        derivedStateOf { query.isBlank() && smart == SmartLibrary.ALL && !onlyDownloaded }
    }
    val filters by remember(playlistId) { derivedStateOf { SearchFilters(query, smart, randomSeed, onlyDownloaded) } }
    // The index follows the ordered songs in this scope. Connection changes,
    // timestamps and edits to other playlists leave it intact.
    val source = remember(playlistId, snapshot) {
        snapshot.playlists.filter { playlistId == null || it.id == playlistId }
            .map { it.id to snapshot.tracksByPlaylist[it.id].orEmpty() }
    }
    val page = viewModel<SearchPage>(key = playlistId?.let { "search:playlist:$it" } ?: "search:all") { SearchPage() }
    val index = remember(source, page.index) { page.index?.takeIf { it.source == source }?.index }
    LaunchedEffect(page, source) {
        if (scopeUnavailable) {
            page.index = null
            page.batch = null
            page.listening = null
            menuKey = null
        } else if (index == null) {
            val previous = page.index?.index
            page.index = withContext(Dispatchers.Default) {
                IndexedSongs(source, LibrarySearch.index(snapshot, playlistId, previous))
            }
        }
    }
    val downloadsFilter = if (onlyDownloaded) downloadedKeys else null
    val ranking = if (smart == SmartLibrary.FREQUENT || smart == SmartLibrary.REDISCOVER) stats else emptyList()
    // On process restoration an unfinished disk scan is different from an
    // empty download library. Wait before committing a filtered result.
    val request = if (browsing || index == null || scopeUnavailable || ranking == null ||
        (onlyDownloaded && downloadsFilter == null)) null
        else SearchRequest(index, filters, downloadsFilter, ranking)
    // Keep the previous rows measured during a same-filter refresh. A new query
    // or scope never inherits them, and only a finished batch can start playback.
    val batch = page.batch?.takeIf { !scopeUnavailable && it.request.filters == filters }
    val matches = batch?.songs
    val ready = batch != null && batch.request == request
    LaunchedEffect(page, request) {
        if (request != null && !ready) {
            page.batch = withContext(Dispatchers.Default) { request.evaluate() }
        }
    }
    val listening = page.listening
    LaunchedEffect(page, index, stats) {
        if (index != null && stats != null) page.listening = withContext(Dispatchers.Default) { listeningOverview(index, stats) }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    var guide by remember { mutableStateOf(false) }
    val summary = listening?.let { stringResource(R.string.listening_summary, it.plays, it.minutes) }
        ?: stringResource(R.string.smart_summary_loading)
    fun selectMode(mode: SmartLibrary) {
        keyboard?.hide()
        smart = mode
        if (mode == SmartLibrary.RANDOM) randomSeed++
        if (scroll.canScrollBackward) scroll.requestScrollToItem(0)
    }
    fun changeQuery(text: String) {
        if (query == text) return
        query = text
        if (scroll.canScrollBackward) scroll.requestScrollToItem(0)
    }
    val title = stringResource(if (playlistId == null) R.string.smart_library_title else R.string.playlist_search)
    val scopeText = when {
        scopeUnavailable -> stringResource(R.string.library_search_playlist_missing)
        scopePlaylist != null -> stringResource(R.string.library_search_playlist_scope, playlistName(scopePlaylist))
        else -> stringResource(R.string.library_search_scope)
    }
    // A saved position may be past the placeholder rows while the local index is rebuilt.
    val initialPosition = remember(playlistId) { scroll.firstVisibleItemIndex to scroll.firstVisibleItemScrollOffset }
    val restoredFilters = remember(playlistId) { filters }
    val resultsReady by rememberUpdatedState(matches != null)
    LaunchedEffect(playlistId) {
        if (!browsing && !scopeUnavailable && initialPosition.first > 0) {
            snapshotFlow { resultsReady || filters != restoredFilters }.first { it }
            if (filters == restoredFilters) scroll.requestScrollToItem(initialPosition.first, initialPosition.second)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("library_search")) {
        val compactHeight = maxHeight < 310.dp
        val compactWidth = maxWidth < 370.dp || LocalDensity.current.fontScale > 1.15f
        val modes: @Composable () -> Unit = {
            ListenSegmentedControl(
                SmartLibrary.entries.map { stringResource(it.label()) }, smart.ordinal,
                { selectMode(SmartLibrary.entries[it]) }, Modifier.padding(horizontal = 20.dp),
                tags = SmartLibrary.entries.map { "smart_${it.name}" },
            )
        }
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = 24.dp)) {
            stickyHeader(key = "search") {
                Column(Modifier.fillMaxWidth().background(colors.surface).padding(bottom = 3.dp)) {
                    val downloads: @Composable () -> Unit = {
                        DownloadSwitch(onlyDownloaded, enabled = !scopeUnavailable, compact = compactHeight || compactWidth) {
                            onlyDownloaded = it
                            if (scroll.canScrollBackward) scroll.requestScrollToItem(0)
                        }
                    }
                    if (!compactHeight) DetailHeading(title, { keyboard?.hide(); onBack() }) { downloads() }
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (compactHeight) 6.dp else 20.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (compactHeight) IconButton(onClick = { keyboard?.hide(); onBack() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back_to_library))
                        }
                        ListenSearchField(query, ::changeQuery,
                            stringResource(if (playlistId == null) R.string.library_search_hint else R.string.library_search_playlist_hint),
                            modifier = Modifier.weight(1f).focusRequester(focus).testTag("library_search_input"),
                            enabled = !scopeUnavailable, onSubmit = { rememberSearch(query) })
                        if (compactHeight) downloads()
                    }
                    if (!compactHeight && !browsing && !scopeUnavailable) {
                        Spacer(Modifier.height(7.dp))
                        modes()
                    }
                    if (requestFocus && !scopeUnavailable) LaunchedEffect(lifecycle) {
                        lifecycle.withResumed { focus.requestFocus() }
                        requestFocus = false
                    }
                }
            }
            item("scope") {
                Text(scopeText, Modifier.padding(horizontal = 21.dp, vertical = 10.dp).testTag("library_search_scope"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (scopeUnavailable) colors.error else colors.onSurfaceVariant)
                if (snapshot.offline) Box(Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
                    Notice(stringResource(R.string.library_search_offline))
                }
            }
            if (scopeUnavailable) return@LazyColumn
            if (browsing) {
                item("listening") { ListeningCard(summary, listening?.covers.orEmpty(), artwork) { guide = true } }
                item("collections") {
                    SmartCollections { mode ->
                        view.tickHaptic()
                        selectMode(mode)
                    }
                }
                item("history") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp)
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.search_history), Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                        if (history.isNotEmpty()) TextButton(clearHistory, modifier = Modifier.testTag("search_history_clear")) {
                            Text(stringResource(R.string.smart_clear_history))
                        }
                    }
                    if (history.isEmpty()) {
                        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(MaterialTheme.shapes.large)
                            .background(colors.surfaceContainer).clickable { focus.requestFocus(); keyboard?.show() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ManageSearch, null, Modifier.size(27.dp), colors.onSurfaceVariant)
                            Column {
                                Text(stringResource(if (playlistId == null) R.string.library_search_start else R.string.playlist_search),
                                    style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(R.string.smart_history_empty), Modifier.padding(top = 3.dp),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                itemsIndexed(history, key = { _, previous -> "history:$previous" }) { i, previous ->
                    Row(Modifier.fillMaxWidth().clickable { changeQuery(previous); rememberSearch(previous) }
                        .testTag("search_history_$previous").heightIn(min = 52.dp)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        Icon(Icons.Rounded.History, null, Modifier.size(21.dp), colors.onSurfaceVariant)
                        Text(previous, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.NorthWest, null, Modifier.size(17.dp), colors.onSurfaceVariant)
                    }
                    if (i != history.lastIndex) RowDivider(54.dp)
                }
            } else {
                val results = matches.orEmpty()
                item("filters") {
                    if (compactHeight) modes()
                    if (matches == null) {
                        Text(stringResource(R.string.playback_loading), Modifier.padding(20.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        return@item
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 4.dp)
                        .heightIn(min = 51.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.library_search_results, results.size),
                                style = MaterialTheme.typography.titleMedium)
                            Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (smart == SmartLibrary.RANDOM) TextButton(onClick = {
                            view.tickHaptic()
                            selectMode(SmartLibrary.RANDOM)
                        }, modifier = Modifier.testTag("smart_shuffle_again")) {
                            Icon(Icons.Rounded.Refresh, null, Modifier.size(19.dp))
                            Text(stringResource(R.string.smart_refresh), Modifier.padding(start = 5.dp))
                        }
                    }
                }
                if (matches != null && results.isEmpty()) item("empty") {
                    val detail = when {
                        query.isNotBlank() -> R.string.search_empty_detail
                        onlyDownloaded -> R.string.smart_empty_download
                        smart == SmartLibrary.FREQUENT -> R.string.smart_empty_frequent
                        smart == SmartLibrary.REDISCOVER -> R.string.smart_empty_rediscover
                        else -> R.string.search_empty_detail
                    }
                    EmptyContent(Icons.Rounded.SearchOff, stringResource(R.string.no_tracks_title), stringResource(detail))
                }
                itemsIndexed(results, key = { _, hit -> hit.track.cacheKey }, contentType = { _, _ -> "search-hit" }) { i, hit ->
                    val track = hit.track
                    val current = currentKey == track.cacheKey
                    val playable = current || !snapshot.offline || offlineReady(track)
                    val origins = hit.playlistIds.mapNotNull { id -> snapshot.playlists.firstOrNull { it.id == id } }
                        .map { playlistName(it) }.joinToString(" · ")
                    Row(Modifier.fillMaxWidth().clickable(enabled = ready && playable) {
                        rememberSearch(query)
                        keyboard?.hide()
                        val queue = results.map { it.track }
                        onPlay(if (snapshot.offline) queue.filter(offlineReady) else queue, track)
                    }.padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Artwork(artwork(track), Modifier.size(52.dp), track.cacheKey, 10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = when {
                                    current -> colors.primary
                                    playable -> colors.onSurface
                                    else -> colors.onSurface.copy(alpha = .4f)
                                })
                            Text(trackSubtitle(track), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                            Text(stringResource(R.string.library_search_origins, origins), Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.labelMedium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, color = colors.primary)
                        }
                        if (current) PlaybackIndicator(isPlaying)
                        IconButton(enabled = ready, onClick = { keyboard?.hide(); menuKey = track.cacheKey },
                            colors = IconButtonDefaults.iconButtonColors(disabledContentColor = LocalContentColor.current)) {
                            Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.track_options, track.title))
                        }
                    }
                    if (i != results.lastIndex) RowDivider(84.dp)
                }
            }
        }
    }
    if (guide) SmartLibraryGuide { guide = false }
    menuKey?.let { key ->
        val track = matches?.firstOrNull { it.track.cacheKey == key }?.track
        if (track == null) LaunchedEffect(key) { menuKey = null }
        else TrackActionSheet(track, artwork(track), favorite(track), downloaded(track), snapshot.offline,
            dismiss = { menuKey = null }, onAction = onAction, actionsEnabled = ready)
    }
}

private data class SearchFilters(val query: String, val mode: SmartLibrary, val seed: Int, val onlyDownloaded: Boolean)

// Owned by the navigation entry. Returning from the player can render the
// current batch on frame one without saving thousands of songs to the Bundle.
private class SearchPage : ViewModel() {
    var index by mutableStateOf<IndexedSongs?>(null)
    var batch by mutableStateOf<SearchBatch?>(null)
    var listening by mutableStateOf<ListeningOverview?>(null)
}

private class IndexedSongs(val source: List<Pair<String, List<Track>>>, val index: LibrarySearch.Index)

private data class SearchRequest(
    val index: LibrarySearch.Index,
    val filters: SearchFilters,
    val downloads: Set<String>?,
    val ranking: List<ListeningStat>,
) {
    fun evaluate(): SearchBatch {
        val base = if (filters.query.isBlank()) index.all else index.find(filters.query)
        val eligible = if (downloads == null) base else base.filter { it.track.cacheKey in downloads }
        if (filters.mode == SmartLibrary.ALL) return SearchBatch(this, eligible)
        val selected = SmartTracks.select(eligible.map { it.track }, ranking, filters.mode,
            System.currentTimeMillis(), filters.seed)
        val hits = eligible.associateBy { it.track.cacheKey }
        return SearchBatch(this, selected.mapNotNull { hits[it.cacheKey] })
    }
}

private data class SearchBatch(val request: SearchRequest, val songs: List<LibrarySearchHit>)

private data class ListeningOverview(val plays: Long = 0L, val minutes: Long = 0L, val covers: List<Track> = emptyList())

private fun listeningOverview(index: LibrarySearch.Index, stats: List<ListeningStat>): ListeningOverview {
    val scope = index.all.associateBy { it.track.cacheKey }
    val local = stats.filter { it.trackKey in scope }
    val covers = local.sortedByDescending { it.lastPlayedAt }.asSequence()
        .mapNotNull { scope[it.trackKey]?.track }
        .distinctBy { it.album.ifBlank { it.cacheKey } }.take(2).toList()
    return ListeningOverview(local.sumOf { it.plays }, local.sumOf { it.listenedMs } / 60_000, covers)
}

@Composable
private fun DownloadSwitch(checked: Boolean, enabled: Boolean, compact: Boolean, onToggle: (Boolean) -> Unit) {
    val view = LocalView.current
    val label = stringResource(R.string.search_downloaded)
    val colors = MaterialTheme.colorScheme
    val ink = when {
        !enabled -> colors.onSurface.copy(.38f)
        checked -> colors.primary
        else -> colors.onSurfaceVariant
    }
    Row(Modifier.testTag("search_downloaded").sizeIn(minHeight = 48.dp, minWidth = 48.dp)
        .clip(MaterialTheme.shapes.medium)
        .toggleable(checked, enabled = enabled, role = Role.Checkbox) { view.tickHaptic(); onToggle(it) }
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        Icon(if (checked) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
            if (compact) label else null, Modifier.size(if (compact) 23.dp else 18.dp), ink)
        if (!compact) Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}
