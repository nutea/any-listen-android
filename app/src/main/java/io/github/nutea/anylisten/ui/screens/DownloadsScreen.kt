package io.github.nutea.anylisten.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.AppViewModel
import io.github.nutea.anylisten.ui.ListenEase
import io.github.nutea.anylisten.ui.rememberMotionEnabled
import io.github.nutea.anylisten.ui.tickHaptic

enum class LocalBatchAction { PLAY, LATER, DELETE, RETRY, CANCEL, REMOVE }
private val LocalBatchAction.destructive: Boolean
    get() = this == LocalBatchAction.DELETE || this == LocalBatchAction.CANCEL || this == LocalBatchAction.REMOVE

private val retryable = setOf(DownloadStatus.FAILED, DownloadStatus.CANCELLED, DownloadStatus.PAUSED)
private val cancellable = setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING)

private data class PendingLocalBatch(val tab: Int, val keys: List<String>, val action: LocalBatchAction)

@Composable
fun DownloadsScreen(vm: AppViewModel, onOpenPlayer: () -> Unit) {
    val records by vm.downloads.collectAsState()
    val player = listPlayback(vm)
    val inventory by vm.inventory.collectAsState()
    val storage by vm.storage.collectAsState()
    LaunchedEffect(Unit) {
        vm.resumeDownloads()
        vm.refreshLocal()
    }
    val items = inventory ?: return
    DownloadsContent(
        downloaded = items.downloaded,
        cached = items.cached,
        tasks = remember(records) { LocalInventory.tasks(records) },
        storage = storage,
        artwork = { vm.artworkUrl(it.track) },
        onPlay = { vm.playLocal(it); onOpenPlayer() },
        onDeleteDownload = vm::deleteDownload,
        onDeleteCache = vm::deleteCache,
        onRetry = vm::retryDownload,
        onCancel = vm::cancelDownload,
        currentKey = player.key,
        isPlaying = player.isPlaying,
        onRemoveTask = vm::removeDownloadTask,
        onBatch = { tab, keys, action -> vm.batchLocal(tab, keys, action) },
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DownloadsContent(
    downloaded: List<LocalAssetItem>,
    cached: List<LocalAssetItem>,
    tasks: List<DownloadRecord>,
    storage: StorageSummary,
    artwork: (LocalAssetItem) -> String? = { null },
    onPlay: (LocalAssetItem) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDeleteCache: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    currentKey: String? = null,
    isPlaying: Boolean = false,
    onRemoveTask: (String) -> Unit = {},
    onBatch: (Int, List<String>, LocalBatchAction) -> Unit = { _, _, _ -> },
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf<LocalAssetItem?>(null) }
    var menuItem by remember { mutableStateOf<LocalAssetItem?>(null) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var pendingBatch by remember { mutableStateOf<PendingLocalBatch?>(null) }
    val assets = if (tab == 0) downloaded else cached
    val visibleKeys = if (tab == 2) remember(tasks) { tasks.map { it.cacheKey } }
        else remember(assets) { assets.map { it.cacheKey } }
    val selected = remember(visibleKeys, selectedKeys) {
        if (selectedKeys.isEmpty()) emptyList() else visibleKeys.filter { it in selectedKeys }
    }
    val view = LocalView.current
    val motion = rememberMotionEnabled()
    // Preserve the reader's position independently in each inventory.
    val lists = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState())

    fun exitSelection() { selecting = false; selectedKeys = emptySet() }
    fun toggle(key: String) { selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key }
    fun begin(key: String) { view.tickHaptic(); selecting = true; selectedKeys = setOf(key) }
    BackHandler(enabled = selecting) { exitSelection() }
    fun eligible(action: LocalBatchAction): List<String> = when (action) {
        LocalBatchAction.RETRY, LocalBatchAction.REMOVE ->
            tasks.mapNotNull { if (it.cacheKey in selectedKeys && it.status in retryable) it.cacheKey else null }
        LocalBatchAction.CANCEL ->
            tasks.mapNotNull { if (it.cacheKey in selectedKeys && it.status in cancellable) it.cacheKey else null }
        LocalBatchAction.PLAY, LocalBatchAction.LATER ->
            assets.mapNotNull { if (it.cacheKey in selectedKeys && it.completeness.audioReady) it.cacheKey else null }
        LocalBatchAction.DELETE -> selected
    }
    fun batch(action: LocalBatchAction) {
        val keys = eligible(action)
        if (keys.isEmpty()) return
        if (action.destructive) pendingBatch = PendingLocalBatch(tab, keys, action)
        else { onBatch(tab, keys, action); exitSelection() }
    }
    val compact = isShortLandscape()
    LazyColumn(Modifier.fillMaxSize().testTag("local_inventory"), state = lists[tab], contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            if (!compact || !selecting) {
                val select: @Composable () -> Unit = {
                    if (!selecting) TextButton(onClick = { selecting = true }, enabled = visibleKeys.isNotEmpty()) {
                        Text(stringResource(R.string.local_multiselect))
                    }
                }
                if (compact) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.downloads_title), style = MaterialTheme.typography.titleLarge)
                        Box(Modifier.weight(1f)) { LocalStorageSummary(storage, compact = true) }
                        select()
                    }
                } else {
                    Column {
                        PageHeading(stringResource(R.string.downloads_title)) { select() }
                        LocalStorageSummary(storage)
                    }
                }
            }
        }
        stickyHeader {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth()) {
                    ListenSegmentedControl(
                        labels = listOf(
                            stringResource(R.string.downloaded_tab, downloaded.size),
                            stringResource(R.string.cached_tab, cached.size),
                            stringResource(R.string.tasks_tab, tasks.size),
                        ),
                        selected = tab,
                        onSelect = { if (tab != it) { exitSelection(); tab = it } },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    AnimatedVisibility(
                        visible = selecting,
                        enter = expandVertically(tween(if (motion) 220 else 0, easing = ListenEase), expandFrom = Alignment.Top),
                        exit = shrinkVertically(tween(if (motion) 170 else 0, easing = ListenEase), shrinkTowards = Alignment.Top),
                    ) {
                        SelectionBar(
                            tasks = tab == 2, count = selected.size, total = visibleKeys.size,
                            selectAll = { selectedKeys = if (selected.size == visibleKeys.size) emptySet() else visibleKeys.toSet() },
                            exit = ::exitSelection, enabled = { eligible(it).isNotEmpty() }, onBatch = ::batch,
                        )
                    }
                }
            }
        }
        if (visibleKeys.isEmpty()) item {
            when (tab) {
                0 -> EmptyContent(Icons.Rounded.DownloadDone, stringResource(R.string.downloads_empty), stringResource(R.string.downloads_empty_detail))
                1 -> EmptyContent(Icons.Rounded.Cached, stringResource(R.string.cached_empty), stringResource(R.string.cached_empty_detail))
                else -> EmptyContent(Icons.Rounded.Downloading, stringResource(R.string.tasks_empty), stringResource(R.string.utility_tasks_empty_detail))
            }
        }
        if (tab == 2) {
            itemsIndexed(tasks, key = { _, record -> record.cacheKey }) { index, record ->
                TaskRow(
                    record, selecting = selecting, checked = record.cacheKey in selectedKeys,
                    onToggle = { toggle(record.cacheKey) }, onLongClick = { begin(record.cacheKey) },
                    onRetry = { onRetry(record.cacheKey) }, onCancel = { onCancel(record.cacheKey) },
                    onRemove = { onRemoveTask(record.cacheKey) },
                )
                if (index != tasks.lastIndex) RowDivider(if (selecting) 112.dp else 80.dp)
            }
        } else {
            itemsIndexed(assets, key = { _, item -> item.cacheKey }) { index, item ->
                LocalAssetRow(
                    item, artwork(item), current = item.cacheKey == currentKey, isPlaying = isPlaying,
                    onPlay = { onPlay(item) }, onMore = { menuItem = item },
                    selecting = selecting, checked = item.cacheKey in selectedKeys,
                    onToggle = { toggle(item.cacheKey) }, onLongClick = { begin(item.cacheKey) },
                )
                if (index != assets.lastIndex) RowDivider(if (selecting) 112.dp else 80.dp)
            }
        }
    }
    pendingBatch?.let { pending ->
        val available = pending.keys.filter(eligible(pending.action).toSet()::contains)
        AlertDialog(
            onDismissRequest = { pendingBatch = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(actionLabel(pending.action))) },
            text = { Text(stringResource(if (pending.tab == 2) R.string.local_batch_tasks_confirm else R.string.local_batch_delete_confirm, available.size)) },
            confirmButton = {
                TextButton(
                    onClick = { onBatch(pending.tab, available, pending.action); pendingBatch = null; exitSelection() },
                    enabled = available.isNotEmpty(), colors = destructiveColors(),
                ) { Text(stringResource(R.string.local_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingBatch = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
    menuItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { menuItem = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            LocalDetails(
                item, artwork(item), onDismiss = { menuItem = null },
                onPlay = { menuItem = null; onPlay(item) },
                onDelete = { menuItem = null; deleting = item },
            )
        }
    }
    deleting?.let { item ->
        val download = item.origin == LocalOrigin.DOWNLOAD
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(if (download) R.string.download_delete else R.string.delete_cache)) },
            text = { Text(stringResource(if (download) R.string.delete_download_confirm else R.string.delete_cache_confirm, item.title)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    if (download) onDeleteDownload(item.cacheKey) else onDeleteCache(item.cacheKey)
                }, colors = destructiveColors()) { Text(stringResource(R.string.confirm_remove)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

@Composable
private fun destructiveColors() = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)

@Composable
private fun LocalStorageSummary(storage: StorageSummary, compact: Boolean = false) {
    val stats = listOf(
        stringResource(R.string.storage_downloads) to humanBytes(storage.downloadBytes),
        stringResource(R.string.storage_cache) to humanBytes(storage.cacheBytes),
        stringResource(R.string.storage_available) to humanBytes(storage.usableBytes),
    )
    val title = stringResource(R.string.storage_card_title)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = if (compact) 10.dp else 20.dp).padding(bottom = 4.dp)
            .semantics { contentDescription = title },
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        BoxWithConstraints(Modifier.padding(vertical = if (compact) 7.dp else 16.dp)) {
            // Never ellipsize a byte count or its unit.
            if (maxWidth < (if (compact) 240.dp else 288.dp) * LocalDensity.current.fontScale) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats.forEach { (label, value) -> StorageLine(label, value) }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    stats.forEachIndexed { index, (label, value) ->
                        if (index > 0) VerticalDivider(Modifier.height(30.dp), thickness = .5.dp)
                        Column(
                            Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(value, style = (if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium).copy(fontFeatureSettings = "tnum"))
                            Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun actionLabel(action: LocalBatchAction) = when (action) {
    LocalBatchAction.PLAY -> R.string.cd_play
    LocalBatchAction.LATER -> R.string.play_later
    LocalBatchAction.DELETE -> R.string.local_delete_selected
    LocalBatchAction.RETRY -> R.string.download_retry
    LocalBatchAction.CANCEL -> R.string.download_cancel
    LocalBatchAction.REMOVE -> R.string.remove_download_task
}

@Composable
private fun SelectionBar(
    tasks: Boolean, count: Int, total: Int, selectAll: () -> Unit,
    exit: () -> Unit, enabled: (LocalBatchAction) -> Boolean, onBatch: (LocalBatchAction) -> Unit,
) {
    val compact = isShortLandscape()
    val actions = if (tasks) listOf(LocalBatchAction.RETRY, LocalBatchAction.CANCEL, LocalBatchAction.REMOVE)
        else listOf(LocalBatchAction.PLAY, LocalBatchAction.LATER, LocalBatchAction.DELETE)
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.selection_count, count, total), Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = selectAll) {
                Text(stringResource(if (count > 0 && count == total) R.string.local_unselect_all else R.string.local_select_all))
            }
            if (compact) actions.forEach { action ->
                val icon = when (action) {
                    LocalBatchAction.PLAY -> Icons.Rounded.PlayArrow
                    LocalBatchAction.LATER -> Icons.AutoMirrored.Rounded.PlaylistPlay
                    LocalBatchAction.RETRY -> Icons.Rounded.Refresh
                    LocalBatchAction.CANCEL -> Icons.Rounded.Cancel
                    LocalBatchAction.DELETE, LocalBatchAction.REMOVE -> Icons.Outlined.DeleteOutline
                }
                IconButton(onClick = { onBatch(action) }, enabled = enabled(action),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = if (action.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )) { Icon(icon, stringResource(actionLabel(action))) }
            }
            IconButton(onClick = exit) { Icon(Icons.Rounded.Close, stringResource(R.string.clear_selection)) }
        }
        if (!compact) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            actions.forEach { action ->
                TextButton(
                    onClick = { onBatch(action) }, enabled = enabled(action), modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    colors = if (action.destructive) destructiveColors() else ButtonDefaults.textButtonColors(),
                ) { Text(stringResource(actionLabel(action)), textAlign = TextAlign.Center) }
            }
        }
        RowDivider(20.dp)
    }
}

private val LocalAssetItem.subtitle: String
    get() = listOf(artist, album).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun LocalDetails(
    item: LocalAssetItem, cover: String?, onDismiss: () -> Unit, onPlay: () -> Unit, onDelete: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        TrackSheetHeader(cover, item.title, item.subtitle, onDismiss)
        RowDivider(20.dp)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val ready = item.completeness.audioReady
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    if (ready) Icons.Rounded.OfflinePin else Icons.Rounded.ErrorOutline, null, Modifier.size(19.dp),
                    tint = if (ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                )
                StorageLine(stringResource(if (ready) R.string.asset_playable else R.string.asset_audio_incomplete), humanBytes(item.bytes))
            }
            SidecarNote(item.completeness.lyrics, Icons.Rounded.Lyrics, R.string.asset_lyrics_none, R.string.asset_lyrics_failed)
            SidecarNote(item.completeness.cover, Icons.Rounded.Image, R.string.asset_cover_none, R.string.asset_cover_failed)
            item.error?.let { Notice(it, error = true) }
        }
        RowDivider(20.dp)
        ActionLine(stringResource(R.string.cd_play), Icons.Rounded.PlayArrow, onPlay, enabled = item.completeness.audioReady)
        ActionLine(
            stringResource(if (item.origin == LocalOrigin.DOWNLOAD) R.string.download_delete else R.string.delete_cache),
            Icons.Outlined.DeleteOutline, onDelete, destructive = true,
        )
    }
}

@Composable
private fun SidecarNote(state: SidecarState, icon: ImageVector, none: Int, failed: Int) {
    if (state == SidecarState.UNKNOWN || state == SidecarState.READY) return
    val colors = MaterialTheme.colorScheme
    val isError = state == SidecarState.FAILED
    val ink = if (isError) colors.error else colors.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(19.dp), tint = ink)
        Text(stringResource(if (isError) failed else none), style = MaterialTheme.typography.bodyMedium, color = ink)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InventoryRow(
    tag: String, selecting: Boolean, checked: Boolean,
    onClick: (() -> Unit)?, onLongClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val label = stringResource(R.string.local_multiselect)
    val gestures = if (onClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = label)
    } else {
        val startSelection by rememberUpdatedState(onLongClick)
        Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { startSelection() }) }
            .semantics(mergeDescendants = true) { this.onLongClick(label) { startSelection(); true } }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag(tag)
            .background(if (checked) MaterialTheme.colorScheme.primary.copy(alpha = .07f) else Color.Transparent)
            .semantics {
                if (selecting) {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(checked)
                }
            }
            .then(gestures)
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selecting) Checkbox(checked = checked, onCheckedChange = null)
        content()
    }
}

@Composable
private fun LocalAssetRow(
    item: LocalAssetItem, cover: String?, current: Boolean, isPlaying: Boolean, onPlay: () -> Unit, onMore: () -> Unit,
    selecting: Boolean, checked: Boolean, onToggle: () -> Unit, onLongClick: () -> Unit,
) {
    InventoryRow(
        "local_${item.cacheKey}", selecting, checked,
        onClick = { if (selecting) onToggle() else if (item.completeness.audioReady) onPlay() else onMore() },
        onLongClick = onLongClick,
    ) {
        Artwork(cover, Modifier.size(48.dp), seed = item.cacheKey, radius = 10.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            val subtitle = item.subtitle
            if (subtitle.isNotBlank()) Text(
                subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (current) PlaybackIndicator(isPlaying)
        if (!selecting) IconButton(onClick = onMore) {
            Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.track_options, item.title))
        }
    }
}

@Composable
private fun TaskRow(
    record: DownloadRecord, onRetry: () -> Unit, onCancel: () -> Unit, onRemove: () -> Unit,
    selecting: Boolean, checked: Boolean, onToggle: () -> Unit, onLongClick: () -> Unit,
) {
    Column {
        InventoryRow(
            "task_${record.cacheKey}", selecting, checked,
            onClick = onToggle.takeIf { selecting }, onLongClick = onLongClick,
        ) {
            ArtworkImage(null, Modifier.size(48.dp), radius = 10.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(record.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(statusLabel(record.status), humanBytes(record.bytesDownloaded), record.artist)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selecting) when (record.status) {
                in retryable ->
                    Row {
                        IconButton(onClick = onRetry) { Icon(Icons.Rounded.Refresh, stringResource(R.string.download_retry)) }
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.remove_download_task), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                in cancellable ->
                    IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, stringResource(R.string.download_cancel), tint = MaterialTheme.colorScheme.error) }
                else -> Spacer(Modifier.width(48.dp))
            }
        }
        val inset = if (selecting) 112.dp else 80.dp
        record.error?.let {
            Text(it, Modifier.padding(start = inset, end = 20.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (record.status == DownloadStatus.DOWNLOADING || record.status == DownloadStatus.VERIFYING) {
            val fraction = record.bytesTotal?.takeIf { it > 0 }?.let { (record.bytesDownloaded.toFloat() / it).coerceIn(0f, 1f) }
            val modifier = Modifier.fillMaxWidth().padding(start = inset, end = 20.dp, bottom = 8.dp).height(3.dp)
            if (fraction != null) {
                val progress by animateFloatAsState(fraction, tween(if (rememberMotionEnabled()) 180 else 0), label = "download")
                LinearProgressIndicator(progress = { progress }, modifier = modifier)
            } else LinearProgressIndicator(modifier)
        }
    }
}

internal fun humanBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0).toDouble()
    return when {
        safe >= 1024 * 1024 * 1024 -> String.format(java.util.Locale.getDefault(), "%.1f GB", safe / (1024 * 1024 * 1024))
        safe >= 1024 * 1024 -> String.format(java.util.Locale.getDefault(), "%.1f MB", safe / (1024 * 1024))
        else -> String.format(java.util.Locale.getDefault(), "%.0f KB", safe / 1024)
    }
}

@Composable
private fun statusLabel(status: DownloadStatus): String = stringResource(when (status) {
    DownloadStatus.QUEUED -> R.string.download_status_queued
    DownloadStatus.DOWNLOADING -> R.string.download_status_downloading
    DownloadStatus.PAUSED -> R.string.download_status_paused
    DownloadStatus.VERIFYING -> R.string.download_status_verifying
    DownloadStatus.COMPLETED -> R.string.download_status_completed
    DownloadStatus.FAILED -> R.string.download_status_failed
    DownloadStatus.CANCELLED -> R.string.download_status_cancelled
})
