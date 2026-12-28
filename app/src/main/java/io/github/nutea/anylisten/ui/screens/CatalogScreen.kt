package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.theme.LocalDarkTheme
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.*

@Composable
fun CatalogIndexContent(index: MusicCatalog.Index, artists: Boolean, artwork: (Track?) -> String?, onBack: () -> Unit,
    onArtist: (MusicCatalog.ArtistKey) -> Unit, onAlbum: (MusicCatalog.AlbumKey) -> Unit) {
    var query by rememberSaveable(artists) { mutableStateOf("") }
    val keyword = query.trim()
    val visibleArtists = remember(index, keyword, artists) { if (!artists || keyword.isEmpty()) index.artists else index.artists.filter { it.name.contains(keyword, ignoreCase = true) } }
    val visibleAlbums = remember(index, keyword, artists) { if (artists || keyword.isEmpty()) index.albums else index.albums.filter { it.name.contains(keyword, ignoreCase = true) || it.artist.contains(keyword, ignoreCase = true) } }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 300.dp
        // A landscape keyboard may leave only a single row of room below the search field.
        val singleRow = maxHeight < 240.dp
        val listState = rememberLazyListState()
        val gridState = rememberLazyGridState()
        val scope: @Composable (Modifier) -> Unit = { modifier ->
            Text(stringResource(R.string.catalog_scope), modifier.padding(vertical = if (compact) 5.dp else 12.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Column {
            if (!compact) DetailHeading(stringResource(if (artists) R.string.catalog_artists else R.string.catalog_albums),
                onBack, stringResource(R.string.catalog_back))
            Row(Modifier.fillMaxWidth().padding(start = if (compact) 6.dp else 20.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (compact) IconButton(onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.catalog_back))
                }
                ListenSearchField(query, {
                    if (query != it) {
                        query = it
                        if (artists) listState.requestScrollToItem(0) else gridState.requestScrollToItem(0)
                    }
                }, stringResource(if (artists) R.string.catalog_search_artists else R.string.catalog_search_albums),
                    Modifier.weight(1f).testTag("catalog_search"))
            }
            if (!compact) scope(Modifier.padding(horizontal = 20.dp))
            if (if (artists) visibleArtists.isEmpty() else visibleAlbums.isEmpty()) {
                EmptyContent(Icons.Rounded.SearchOff, stringResource(R.string.catalog_empty), "")
            } else if (artists) {
                LazyColumn(Modifier.weight(1f).testTag("catalog_index"), state = listState,
                    contentPadding = PaddingValues(bottom = 20.dp)) {
                    if (compact && !singleRow) item("scope") { scope(Modifier.padding(horizontal = 20.dp)) }
                    itemsIndexed(visibleArtists, key = { _, a -> a.key.toString() }) { i, artist ->
                        Row(Modifier.fillMaxWidth().clickable { onArtist(artist.key) }
                            .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ArtistGlyph(artist.name, Modifier.size(50.dp))
                            Column(Modifier.weight(1f)) {
                                Text(artist.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.catalog_artist_count, artist.tracks.size, artist.albums.size),
                                    Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                        }
                        if (i != visibleArtists.lastIndex) RowDivider(84.dp)
                    }
                    if (singleRow) item("scope") { scope(Modifier.padding(horizontal = 20.dp)) }
                }
            } else {
                LazyVerticalGrid(if (singleRow) GridCells.Fixed(1) else GridCells.Adaptive(137.dp), state = gridState, modifier = Modifier.weight(1f).testTag("catalog_index"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 5.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(15.dp), verticalArrangement = Arrangement.spacedBy(if (singleRow) 4.dp else 20.dp)) {
                    if (compact && !singleRow) item("scope", span = { GridItemSpan(maxLineSpan) }) { scope(Modifier) }
                    items(visibleAlbums.size, key = { visibleAlbums[it].key.toString() }) { i ->
                        val album = visibleAlbums[i]
                        val source = remember { MutableInteractionSource() }
                        val open = Modifier.clickable(source, indication = null) { onAlbum(album.key) }
                        if (singleRow) {
                            Row(open.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Artwork(artwork(album.tracks.firstOrNull()), Modifier.size(50.dp).pressFeedback(source),
                                    album.name, 10.dp)
                                val artist = album.artist.ifBlank { stringResource(R.string.artist_unknown) }
                                TrackHeading(album.name, artist + " · " + stringResource(R.string.track_count, album.tracks.size),
                                    Modifier.weight(1f))
                                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), colors.onSurfaceVariant)
                            }
                        } else Column(open) {
                            Artwork(artwork(album.tracks.firstOrNull()), Modifier.fillMaxWidth().aspectRatio(1f)
                                .pressFeedback(source).shadow(4.dp, MaterialTheme.shapes.medium), album.name, 14.dp)
                            Text(album.name, Modifier.padding(top = 9.dp), style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(album.artist.ifBlank { stringResource(R.string.artist_unknown) },
                                style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                            Text(stringResource(R.string.track_count, album.tracks.size), style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant)
                        }
                    }
                    if (singleRow) item("scope", span = { GridItemSpan(maxLineSpan) }) { scope(Modifier) }
                }
            }
        }
    }
}

@Composable
fun CatalogDetailContent(artist: MusicCatalog.Artist? = null, album: MusicCatalog.Album? = null,
    artwork: (Track?) -> String?, currentKey: String?, isPlaying: Boolean, offline: Boolean,
    downloaded: (Track) -> Boolean, availableOffline: (Track) -> Boolean,
    onBack: () -> Unit, onArtist: (MusicCatalog.ArtistKey) -> Unit, onAlbum: (MusicCatalog.AlbumKey) -> Unit,
    onPlay: (List<Track>, Track) -> Unit, onDownload: (List<Track>) -> Unit,
    artistPage: Boolean = artist != null, error: String? = null,
) {
    val tracks = artist?.tracks ?: album?.tracks.orEmpty()
    val title = artist?.name ?: album?.name.orEmpty()
    val pending = tracks.filterNot(downloaded)
    val playable = if (offline) tracks.filter(availableOffline) else tracks
    Column(Modifier.fillMaxSize()) {
        DetailHeading(stringResource(if (artistPage) R.string.catalog_artist else R.string.catalog_album), onBack, stringResource(R.string.catalog_back))
        LazyColumn(Modifier.weight(1f).testTag("catalog_detail"), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                if (artist != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        ArtistGlyph(title, Modifier.size(84.dp), large = true)
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.catalog_artist_count, tracks.size, artist.albums.size),
                                Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    val image = rememberArtwork(artwork(tracks.firstOrNull()))
                    val tone = rememberCoverAccent(image, LocalDarkTheme.current)
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                        MaterialTheme.colorScheme.surface, tone, MaterialTheme.colorScheme.surface)))
                        .padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ArtworkImage(image, Modifier.size(164.dp).shadow(11.dp, MaterialTheme.shapes.large), radius = 20.dp)
                        Text(title.ifBlank { stringResource(R.string.catalog_unavailable) },
                            Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (album != null && album.artist.isNotBlank()) TextButton(onClick = {
                            onArtist(MusicCatalog.ArtistKey(album.key.serverId, album.key.artist))
                        }, modifier = Modifier.testTag("catalog_album_artist")) {
                            Text(album.artist, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
                        }
                        Text(stringResource(R.string.track_count, tracks.size), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(stringResource(R.string.catalog_scope), Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Notice(it, error = true) } }
                if (offline) Text(stringResource(R.string.catalog_offline), Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { playable.firstOrNull()?.let { onPlay(playable, it) } }, enabled = playable.isNotEmpty(), modifier = Modifier.weight(1f).testTag("catalog_play_all"), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                        Text(stringResource(R.string.catalog_play_all), Modifier.padding(start = 4.dp))
                    }
                    FilledTonalButton(onClick = { onDownload(pending) }, enabled = !offline && pending.isNotEmpty(),
                        modifier = Modifier.weight(1f).testTag("catalog_download_all"), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                        Icon(Icons.Default.Download, null, Modifier.size(20.dp))
                        Text(stringResource(R.string.download_all), Modifier.padding(start = 4.dp))
                    }
                }
            }
            if (!artist?.albums.isNullOrEmpty()) item {
                Text(stringResource(R.string.catalog_albums), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(artist!!.albums, key = { _, album -> "album:${album.key}" }) { albumIndex, entry ->
                        Column(Modifier.width(132.dp).testTag("catalog_album_$albumIndex").clickable { onAlbum(entry.key) }) {
                            Artwork(artwork(entry.tracks.firstOrNull()), Modifier.size(132.dp), entry.name, 16.dp)
                            Text(entry.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.track_count, entry.tracks.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.catalog_tracks), Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.titleMedium) }
            itemsIndexed(tracks, key = { _, track -> track.identity.serverProfileId + ":" + track.identity.remoteTrackId }) { number, track ->
                val enabled = !offline || availableOffline(track)
                Row(Modifier.fillMaxWidth().testTag("catalog_track_$number").clickable(enabled = enabled) { onPlay(playable, track) }
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                        if (track.cacheKey == currentKey) PlaybackIndicator(isPlaying)
                        else Text((number + 1).toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .4f))
                        Text(trackSubtitle(track), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    IconButton(onClick = { onDownload(listOf(track)) }, enabled = !offline && !downloaded(track)) {
                        Icon(if (downloaded(track)) Icons.Default.DownloadDone else Icons.Default.Download,
                            stringResource(if (downloaded(track)) R.string.cd_downloaded else R.string.cd_download), Modifier.size(20.dp))
                    }
                }
                if (number != tracks.lastIndex) RowDivider(56.dp)
            }
            if (tracks.isEmpty()) item { Text(stringResource(R.string.catalog_empty), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// An album cover is not an artist portrait. Use a stable monogram when browsing artists.
@Composable
private fun ArtistGlyph(name: String, modifier: Modifier, large: Boolean = false) {
    val hue = Math.floorMod(name.hashCode(), 360).toFloat()
    val dark = LocalDarkTheme.current
    val colors = remember(hue, dark) {
        val start = Color.hsv(hue, if (dark) .4f else .11f, if (dark) .30f else .99f)
        val end = Color.hsv((hue + 22f) % 360f, if (dark) .48f else .24f, if (dark) .38f else .93f)
        val ink = Color.hsv(hue, if (dark) .18f else .57f, if (dark) .99f else .38f)
        Brush.linearGradient(listOf(start, end)) to ink
    }
    val initial = remember(name) {
        val text = name.trim()
        if (text.isEmpty()) "" else text.substring(0, text.offsetByCodePoints(0, 1)).uppercase()
    }
    Box(modifier.background(colors.first, CircleShape), contentAlignment = Alignment.Center) {
        Text(initial, Modifier.clearAndSetSemantics { }, color = colors.second,
            style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge)
    }
}
