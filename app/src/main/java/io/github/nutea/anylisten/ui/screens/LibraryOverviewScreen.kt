package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*
import io.github.nutea.anylisten.ui.*

@Composable
fun LibraryScreen(vm: AppViewModel, onOpenPlaylist: (Playlist) -> Unit, onSearch: () -> Unit,
    onArtists: () -> Unit = {}, onAlbums: () -> Unit = {}, onSmartLibrary: () -> Unit = onSearch) {
    val state by vm.library.collectAsState()
    LibraryOverviewContent(state, vm::artworkUrl, onOpenPlaylist, onSearch, vm::playlistArtworkUrl, vm::editPlaylist, vm::clearPlaylistError, onArtists, onAlbums, onSmartLibrary)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryOverviewContent(state: LibraryUiState, artwork: (Track?) -> String?,
    onOpenPlaylist: (Playlist) -> Unit, onSearch: () -> Unit,
    playlistArtwork: (Playlist) -> String? = { it.coverUrl },
    onEdit: (PlaylistEdit) -> Unit = {}, onBeginEdit: () -> Unit = {},
    onArtists: () -> Unit = {}, onAlbums: () -> Unit = {}, onSmartLibrary: () -> Unit = onSearch,
) {
    var editing by remember { mutableStateOf<Playlist?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    var menu by remember { mutableStateOf<String?>(null) }
    var createId by remember { mutableStateOf("") }
    val editable = !state.snapshot.offline && !state.playlistBusy
    LaunchedEffect(state.playlistEditSuccess) {
        if (state.playlistEditSuccess > 0) { editing = null; creating = false; deleting = null }
    }

    val compact = isShortLandscape()
    val builtins = listOf("love", "last_played", "default")
    val custom = state.snapshot.playlists.filter { it.id !in builtins }
    LazyColumn(Modifier.fillMaxSize().testTag("library_overview"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            PageHeading(stringResource(R.string.library_title)) {
                IconButton(onClick = {
                    onBeginEdit()
                    createId = java.util.UUID.randomUUID().toString()
                    creating = true
                }, enabled = editable) { Icon(Icons.Rounded.Add, stringResource(R.string.playlist_create), Modifier.size(26.dp)) }
                IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, stringResource(R.string.show_search), Modifier.size(26.dp)) }
            }
            if (state.snapshot.offline) Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Notice(stringResource(R.string.offline_banner)) }
            if (!creating && editing == null && deleting == null) state.playlistError?.let {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Notice(it, error = true) }
            }
            state.error?.let { Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Notice(it, error = true) } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = if (compact) 13.dp else 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                builtins.forEach { id ->
                    val playlist = state.snapshot.playlists.firstOrNull { it.id == id }
                    val label = stringResource(when (id) {
                        "love" -> R.string.list_love
                        "last_played" -> R.string.list_last_played
                        else -> R.string.list_default
                    })
                    val press = remember { MutableInteractionSource() }
                    val item = Modifier.weight(1f).testTag("playlist_$id")
                        .clickable(press, indication = null, enabled = playlist != null) { playlist?.let(onOpenPlaylist) }
                    val caption: @Composable () -> Unit = {
                        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                            textAlign = if (compact) TextAlign.Start else TextAlign.Center, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.track_count, playlist?.trackCount ?: 0),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (compact) {
                        Row(item, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CollectionArtwork(id, Modifier.size(50.dp).pressFeedback(press, .94f))
                            Column(Modifier.weight(1f)) { caption() }
                        }
                    } else {
                        Column(item, horizontalAlignment = Alignment.CenterHorizontally) {
                            CollectionArtwork(id, Modifier.widthIn(max = 142.dp).fillMaxWidth().pressFeedback(press, .94f))
                            Spacer(Modifier.height(10.dp))
                            caption()
                        }
                    }
                }
            }
            LibraryShortcuts(onArtists, onAlbums, onSmartLibrary)
            Row(Modifier.padding(horizontal = 20.dp).padding(top = 23.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(stringResource(R.string.custom_playlists), Modifier.semantics { heading() }.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleLarge)
                Text(custom.size.toString(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        itemsIndexed(custom, key = { _, playlist -> playlist.id }) { index, playlist ->
            Row(Modifier.fillMaxWidth().testTag("playlist_${playlist.id}").clickable { onOpenPlaylist(playlist) }.padding(start = 20.dp, end = 12.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Artwork(playlistArtwork(playlist) ?: artwork(state.snapshot.tracksByPlaylist[playlist.id]?.firstOrNull()), Modifier.size(56.dp), playlist.name, 12.dp, playlist = true)
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.track_count, playlist.trackCount), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (playlist.canManage) Box {
                    IconButton(onClick = { menu = playlist.id }, enabled = editable) {
                        Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.playlist_options, playlist.name))
                    }
                } else Icon(Icons.Rounded.ChevronRight, null, Modifier.padding(end = 12.dp).size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (index < custom.lastIndex) RowDivider(inset = 89.dp)
        }
        if (custom.isEmpty()) item {
            EmptyContent(Icons.Rounded.LibraryMusic, stringResource(R.string.custom_playlists_empty), "")
        }
    }
    custom.firstOrNull { it.id == menu }?.let { playlist ->
        ModalBottomSheet(onDismissRequest = { menu = null }, containerColor = MaterialTheme.colorScheme.surfaceContainer,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Artwork(playlistArtwork(playlist) ?: artwork(state.snapshot.tracksByPlaylist[playlist.id]?.firstOrNull()),
                        Modifier.size(56.dp), playlist.name, 12.dp, playlist = true)
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.track_count, playlist.trackCount), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    IconButton(onClick = { menu = null }) { Icon(Icons.Default.Close, stringResource(R.string.close_panel)) }
                }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                PlaylistActionRow(Icons.Default.Edit, R.string.playlist_rename, editable) { menu = null; onBeginEdit(); editing = playlist }
                PlaylistActionRow(Icons.Default.ArrowUpward, R.string.playlist_move_up, editable && custom.indexOf(playlist) > 0) {
                    menu = null; onEdit(PlaylistEdit.Move(playlist.id, -1))
                }
                PlaylistActionRow(Icons.Default.ArrowDownward, R.string.playlist_move_down, editable && custom.indexOf(playlist) < custom.lastIndex) {
                    menu = null; onEdit(PlaylistEdit.Move(playlist.id, 1))
                }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                PlaylistActionRow(Icons.Default.DeleteOutline, R.string.playlist_delete, editable, destructive = true) {
                    menu = null; onBeginEdit(); deleting = playlist
                }
            }
        }
    }
    if (creating || editing != null) {
        PlaylistNameDialog(editing?.name.orEmpty(), creating, state.playlistError, state.playlistBusy, editable,
            onDismiss = { creating = false; editing = null },
            onSave = { name -> onEdit(editing?.let { PlaylistEdit.Rename(it.id, name) } ?: PlaylistEdit.Create(createId, name)) })
    }
    deleting?.let { playlist ->
        AlertDialog(onDismissRequest = { if (!state.playlistBusy) deleting = null },
            icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(R.string.playlist_delete)) },
            text = { Column {
                Text(stringResource(R.string.playlist_delete_confirm, playlist.name))
                state.playlistError?.let { Notice(it, error = true) }
            } },
            confirmButton = { TextButton(enabled = editable, onClick = { onEdit(PlaylistEdit.Delete(playlist.id)) }) {
                Text(stringResource(R.string.playlist_delete), color = MaterialTheme.colorScheme.error)
            } },
            dismissButton = { TextButton(enabled = !state.playlistBusy, onClick = { deleting = null }) { Text(stringResource(R.string.dialog_cancel)) } })
    }

}


@Composable
private fun PlaylistNameDialog(initial: String, creating: Boolean, error: String?, busy: Boolean, editable: Boolean,
    onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by androidx.compose.runtime.saveable.rememberSaveable(initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = { Icon(if (creating) Icons.Default.LibraryMusic else Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(if (creating) R.string.playlist_create else R.string.playlist_rename)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (creating) Text(stringResource(R.string.playlist_create_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, enabled = !busy,
                label = { Text(stringResource(R.string.playlist_name)) }, modifier = Modifier.fillMaxWidth().testTag("playlist_name"), shape = RoundedCornerShape(14.dp),
                isError = name.trim().length > 100,
                supportingText = { Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.playlist_name_hint), Modifier.weight(1f))
                    Text("${name.trim().length}/100")
                } })
            error?.let { Notice(it, error = true) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { Button(onClick = { onSave(name.trim()) }, enabled = editable && validPlaylistName(name)) {
            Text(stringResource(R.string.playlist_save))
        } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.dialog_cancel)) } })
}

@Composable
private fun PlaylistActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int,
    enabled: Boolean, destructive: Boolean = false, onClick: () -> Unit) {
    val color = (if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        .copy(alpha = if (enabled) 1f else .38f)
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 28.dp, vertical = 17.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = color)
    }
}


@Composable
private fun LibraryShortcuts(onArtists: () -> Unit, onAlbums: () -> Unit, onSearch: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val compact = isShortLandscape()
    val entries = listOf(Triple(R.string.catalog_artists, Icons.Rounded.Mic, onArtists),
        Triple(R.string.catalog_albums, Icons.Rounded.Album, onAlbums))
    val visible = if (compact) entries + Triple(R.string.smart_library_title, Icons.Rounded.AutoAwesome, onSearch) else entries
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(MaterialTheme.shapes.large)
        .background(colors.surfaceContainer)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            visible.forEachIndexed { i, (label, glyph, action) ->
                if (i > 0) VerticalDivider(Modifier.height(23.dp), thickness = .5.dp, color = colors.outlineVariant)
                val tag = if (label == R.string.smart_library_title) Modifier.testTag("smart_library_entry") else Modifier
                Row(Modifier.weight(1f).then(tag).clickable(onClick = action).heightIn(min = 57.dp)
                    .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(glyph, null, Modifier.size(23.dp), colors.primary)
                    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), colors.onSurfaceVariant)
                }
            }
        }
        if (compact) return@Column
        RowDivider(16.dp)
        BoxWithConstraints(Modifier.fillMaxWidth().testTag("smart_library_entry").clickable(onClick = onSearch)) {
            val wide = maxWidth >= 332.dp && LocalDensity.current.fontScale <= 1.1f
            if (wide) Spacer(Modifier.matchParentSize().padding(start = 222.dp, end = 32.dp)
                .soundLines(colors.primary, .48f))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(23.dp), colors.primary)
                Column(Modifier.weight(1f).padding(end = if (wide) 62.dp else 0.dp)) {
                    Text(stringResource(R.string.smart_library_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.smart_library_subtitle), Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading), color = colors.onSurfaceVariant)
                }
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), colors.onSurfaceVariant)
            }
        }
    }
}
