package io.github.nutea.anylisten.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.Track

/** Search and playlist rows share all actions except removal from the source list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackActionSheet(
    track: Track, cover: String?, favorite: Boolean, downloaded: Boolean, offline: Boolean,
    dismiss: () -> Unit, onAction: (Track, TrackAction) -> Unit, remove: (() -> Unit)? = null,
    actionsEnabled: Boolean = true,
) {
    fun action(type: TrackAction) {
        dismiss()
        onAction(track, type)
    }
    ModalBottomSheet(
        onDismissRequest = dismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            TrackSheetHeader(cover, track.title, trackSubtitle(track), dismiss)
            RowDivider(20.dp)
            ActionLine(stringResource(if (favorite) R.string.cd_unfavorite else R.string.cd_favorite),
                if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                { action(TrackAction.FAVORITE) }, enabled = actionsEnabled && !offline)
            ActionLine(stringResource(R.string.play_later), Icons.AutoMirrored.Rounded.QueueMusic,
                { action(TrackAction.PLAY_LATER) }, enabled = actionsEnabled)
            ActionLine(stringResource(if (downloaded) R.string.cd_downloaded else R.string.cd_download),
                if (downloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                { action(TrackAction.DOWNLOAD) }, enabled = actionsEnabled && !downloaded)
            ActionLine(stringResource(R.string.cd_add_to_playlist), Icons.AutoMirrored.Rounded.PlaylistAdd,
                { action(TrackAction.ADD) }, enabled = actionsEnabled && !offline)
            if (offline) Text(stringResource(R.string.error_offline_write), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            if (remove != null) {
                RowDivider(20.dp)
                ActionLine(stringResource(R.string.cd_remove), Icons.Rounded.RemoveCircleOutline,
                    { dismiss(); remove() }, enabled = actionsEnabled && !offline, destructive = true)
            }
        }
    }
}

@Composable
internal fun TrackSheetHeader(cover: String?, title: String, subtitle: String, dismiss: () -> Unit) {
    Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Artwork(cover, Modifier.size(54.dp), seed = title, radius = 12.dp)
        TrackHeading(title, subtitle, Modifier.weight(1f))
        IconButton(onClick = dismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close_panel)) }
    }
}
