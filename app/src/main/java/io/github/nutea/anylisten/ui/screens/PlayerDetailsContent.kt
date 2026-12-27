package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.AudioEffectsSettings
import io.github.nutea.anylisten.ui.PlayerUiState
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.tickHaptic

@Composable
internal fun PlayerFavorite(favorite: Boolean, offline: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val view = LocalView.current
    IconButton(onClick = { view.tickHaptic(); onClick() }, enabled = !offline, interactionSource = source,
        modifier = Modifier.pressFeedback(source, .78f)) {
        Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            stringResource(if (favorite) R.string.cd_unfavorite else R.string.cd_favorite),
            Modifier.size(28.dp), tint = if (favorite && !offline) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
internal fun PlayerDetailsContent(state: PlayerUiState, image: Any?, downloaded: Boolean,
    offline: Boolean, effects: AudioEffectsSettings, open: (String) -> Unit,
    addToPlaylist: () -> Unit, artist: () -> Unit, album: () -> Unit) {
    val track = state.track ?: return
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("player_details_sheet")
        .padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ArtworkImage(image, Modifier.size(60.dp), radius = 12.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(when {
                    downloaded -> R.string.player_details_downloaded
                    state.availableOffline -> R.string.player_details_cached
                    else -> R.string.audio_offline_unavailable
                }), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DetailShortcut(Icons.Rounded.Bedtime, stringResource(R.string.sleep_timer), "sleep_timer_button",
                Modifier.weight(1f)) { open("sleep") }
            DetailShortcut(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.cd_add_to_playlist), "player_add_to_playlist",
                Modifier.weight(1f), enabled = !offline, onClick = addToPlaylist)
            DetailShortcut(Icons.Rounded.Palette, stringResource(R.string.player_style), "player_style_button",
                Modifier.weight(1f)) { open("style") }
        }
        Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            Column {
                DetailRow(Icons.Rounded.Album, stringResource(R.string.catalog_album),
                    track.album.ifBlank { stringResource(R.string.player_metadata_missing) }, "player_album",
                    enabled = track.album.isNotBlank(), onClick = album)
                RowDivider(50.dp)
                DetailRow(Icons.Rounded.PersonOutline, stringResource(R.string.catalog_artist),
                    track.artist.ifBlank { stringResource(R.string.artist_unknown) }, "player_details_artist",
                    enabled = track.artist.isNotBlank(), onClick = artist)
            }
        }
        Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            Column {
                DetailRow(Icons.Rounded.GraphicEq, stringResource(R.string.audio_effects_title),
                    stringResource(R.string.player_effects_summary, effects.speed), "audio_effects_button") { open("effects") }
                RowDivider(50.dp)
                DetailRow(Icons.Rounded.Info, stringResource(R.string.audio_info),
                    stringResource(R.string.player_audio_summary), "audio_info_button") { open("audio") }
                RowDivider(50.dp)
                DetailRow(Icons.Rounded.Lyrics, stringResource(R.string.lyric_settings),
                    stringResource(R.string.player_lyrics_summary), "lyrics_settings_button") { open("lyrics") }
            }
        }
    }
}

@Composable
private fun DetailShortcut(icon: ImageVector, label: String, tag: String, modifier: Modifier,
    enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val inactive = colors.onSurface.copy(alpha = .38f)
    Column(modifier.fillMaxHeight().testTag(tag).pressFeedback(source).clip(MaterialTheme.shapes.medium)
        .background(colors.primary.copy(alpha = .08f))
        .clickable(source, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 5.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (enabled) colors.primary else inactive)
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            maxLines = 3, overflow = TextOverflow.Ellipsis, color = if (enabled) colors.onSurface else inactive)
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String, tag: String,
    enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().testTag(tag).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) colors.primary else colors.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (enabled) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}
